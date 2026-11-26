package com.stanislav.pb_test.funding.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.stanislav.pb_test.IntegrationTest;
import com.stanislav.pb_test.funding.entity.FundingRequestStatus;
import com.stanislav.pb_test.funding.entity.PaymentOrigin;
import com.stanislav.pb_test.funding.entity.ScheduleItem;
import com.stanislav.pb_test.funding.exception.FundingRequestFullyPaidException;
import com.stanislav.pb_test.funding.exception.FundingRequestSuspendedException;
import com.stanislav.pb_test.funding.exception.PaymentAlreadyExistsException;
import com.stanislav.pb_test.funding.scheduler.AutoPaymentJob;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.entity.PaymentStatus;
import com.stanislav.pb_test.payment.service.PaymentService;
import com.stanislav.pb_test.wallet.exception.InsufficientFundsException;

class FundingRequestServiceTest extends IntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);

    @Autowired
    FundingRequestService fundingRequests;
    @Autowired
    PaymentService payments;
    @Autowired
    AutoPaymentJob autoPaymentJob;

    long source;
    long target;
    long request;

    @BeforeEach
    void setUp() {
        source = wallet("1000.00");
        target = wallet("0.00");
        request = fundingRequest(source, target);
    }

    @Test
    void autoModeCreatesPaymentsForDueAndOverdueItemsOnly() {
        long overdue = scheduleItem(request, TODAY.minusDays(3), "100.00");
        long dueToday = scheduleItem(request, TODAY, "100.00");
        long future = scheduleItem(request, TODAY.plusDays(1), "100.00");

        int created = autoPaymentJob.createDuePayments(TODAY);

        assertThat(created).isEqualTo(2);
        assertThat(item(overdue).getPaymentOrigin()).isEqualTo(PaymentOrigin.AUTO);
        assertThat(item(dueToday).getPaymentOrigin()).isEqualTo(PaymentOrigin.AUTO);
        assertThat(item(future).hasPayment()).isFalse();
        assertThat(balance(target)).as("auto mode only creates payments").isEqualByComparingTo("0.00");
    }

    @Test
    void autoModeCreatesEachPaymentOnce() {
        scheduleItem(request, TODAY, "100.00");

        autoPaymentJob.createDuePayments(TODAY);
        int secondRun = autoPaymentJob.createDuePayments(TODAY.plusDays(1));

        assertThat(secondRun).isZero();
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void manualPaymentIsAllowedBeforeDueDateAndAutoModeSkipsIt() {
        long item = scheduleItem(request, TODAY.plusDays(30), "100.00");

        Payment payment = fundingRequests.createManualPayment(request, item);
        int created = autoPaymentJob.createDuePayments(TODAY.plusDays(30));

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(payment.getSourceWalletId()).isEqualTo(source);
        assertThat(payment.getTargetWalletId()).isEqualTo(target);
        assertThat(item(item).getPaymentOrigin()).isEqualTo(PaymentOrigin.MANUAL);
        assertThat(created).isZero();
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void manualPaymentIsRejectedWhenAutoModeAlreadyCreatedOne() {
        long item = scheduleItem(request, TODAY, "100.00");
        autoPaymentJob.createDuePayments(TODAY);

        assertThatThrownBy(() -> fundingRequests.createManualPayment(request, item))
                .isInstanceOf(PaymentAlreadyExistsException.class);
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void repeatedManualPaymentReturnsTheSamePayment() {
        long item = scheduleItem(request, TODAY, "100.00");
        Payment first = fundingRequests.createManualPayment(request, item);

        Payment repeated = fundingRequests.createManualPayment(request, item);

        assertThat(repeated.getId()).isEqualTo(first.getId());
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void concurrentManualAndAutoCreationProduceOnePayment() throws Exception {
        long item = scheduleItem(request, TODAY, "100.00");
        List<Callable<Object>> tasks = List.of(
                () -> fundingRequests.createManualPayment(request, item),
                () -> fundingRequests.createManualPayment(request, item),
                () -> autoPaymentJob.createDuePayments(TODAY),
                () -> autoPaymentJob.createDuePayments(TODAY));

        for (Future<Object> result : runConcurrently(tasks)) {
            try {
                result.get();
            } catch (ExecutionException e) {
                assertThat(e.getCause()).isInstanceOf(PaymentAlreadyExistsException.class);
            }
        }
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    void statusFollowsPostedPayments() {
        long first = scheduleItem(request, TODAY, "100.00");
        long second = scheduleItem(request, TODAY.plusDays(30), "200.00");
        Payment firstPayment = fundingRequests.createManualPayment(request, first);
        Payment secondPayment = fundingRequests.createManualPayment(request, second);

        assertThat(status()).as("created payments do not pay items").isEqualTo(FundingRequestStatus.APPROVED);

        payments.confirm(firstPayment.getId());
        assertThat(status()).isEqualTo(FundingRequestStatus.PARTIALLY_PAID);
        assertThat(item(first).isPaid()).isTrue();

        payments.confirm(secondPayment.getId());
        assertThat(status()).isEqualTo(FundingRequestStatus.FULLY_PAID);
        assertThat(balance(source)).isEqualByComparingTo("700.00");
        assertThat(balance(target)).isEqualByComparingTo("300.00");
    }

    @Test
    void failedConfirmationLeavesItemUnpaid() {
        long item = scheduleItem(request, TODAY, "5000.00"); // more than the source wallet has
        Payment payment = fundingRequests.createManualPayment(request, item);

        assertThatThrownBy(() -> payments.confirm(payment.getId())).isInstanceOf(InsufficientFundsException.class);

        assertThat(item(item).isPaid()).isFalse();
        assertThat(status()).isEqualTo(FundingRequestStatus.APPROVED);
    }

    @Test
    void suspendedRequestGetsNoNewPayments() {
        long item = scheduleItem(request, TODAY, "100.00");
        fundingRequests.suspend(request);

        assertThatThrownBy(() -> fundingRequests.createManualPayment(request, item))
                .isInstanceOf(FundingRequestSuspendedException.class);
        assertThat(autoPaymentJob.createDuePayments(TODAY)).isZero();
        assertThat(paymentCount()).isZero();
    }

    @Test
    void paymentOfSuspendedRequestCannotBeConfirmedUntilResumed() {
        long item = scheduleItem(request, TODAY, "100.00");
        Payment payment = fundingRequests.createManualPayment(request, item);
        fundingRequests.suspend(request);

        assertThatThrownBy(() -> payments.confirm(payment.getId())).isInstanceOf(FundingRequestSuspendedException.class);
        assertThat(balance(target)).isEqualByComparingTo("0.00");

        fundingRequests.resume(request);
        payments.confirm(payment.getId());
        assertThat(status()).isEqualTo(FundingRequestStatus.FULLY_PAID);
    }

    @Test
    void resumeRestoresStatusFromPaidItems() {
        long first = scheduleItem(request, TODAY, "100.00");
        scheduleItem(request, TODAY.plusDays(30), "100.00");
        payments.confirm(fundingRequests.createManualPayment(request, first).getId());

        fundingRequests.suspend(request);
        assertThat(status()).isEqualTo(FundingRequestStatus.SUSPENDED);

        fundingRequests.resume(request);
        assertThat(status()).isEqualTo(FundingRequestStatus.PARTIALLY_PAID);
    }

    @Test
    void fullyPaidRequestCannotBeSuspended() {
        long item = scheduleItem(request, TODAY, "100.00");
        payments.confirm(fundingRequests.createManualPayment(request, item).getId());

        assertThatThrownBy(() -> fundingRequests.suspend(request)).isInstanceOf(FundingRequestFullyPaidException.class);
    }

    @Test
    void autoModeSkipsItemWhenRequestWasSuspendedAfterSelection() {
        long item = scheduleItem(request, TODAY, "100.00");
        fundingRequests.suspend(request);

        Optional<Payment> payment = fundingRequests.createScheduledPayment(request, item);

        assertThat(payment).isEmpty();
    }

    private ScheduleItem item(long itemId) {
        return fundingRequests.get(request).item(itemId);
    }

    private FundingRequestStatus status() {
        return fundingRequests.get(request).getStatus();
    }
}

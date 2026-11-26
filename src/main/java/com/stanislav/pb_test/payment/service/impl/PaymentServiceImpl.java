package com.stanislav.pb_test.payment.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.stanislav.pb_test.common.exception.ApiException;
import com.stanislav.pb_test.payment.dto.PaymentDraft;
import com.stanislav.pb_test.payment.entity.Payment;
import com.stanislav.pb_test.payment.exception.IdempotencyKeyReusedException;
import com.stanislav.pb_test.payment.exception.PaymentNotFoundException;
import com.stanislav.pb_test.payment.exception.SameWalletTransferException;
import com.stanislav.pb_test.payment.repository.PaymentRepository;
import com.stanislav.pb_test.payment.service.PaymentConfirmationListener;
import com.stanislav.pb_test.payment.service.PaymentService;
import com.stanislav.pb_test.wallet.service.WalletService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);

    private final PaymentRepository repository;
    private final WalletService walletService;
    private final List<PaymentConfirmationListener> listeners;
    private final TransactionTemplate transaction;
    private final RetryTemplate transientFailureRetry;
    private final PaymentMetrics metrics;
    private final Clock clock;

    /**
     * Deliberately not {@code @Transactional}: when two requests with the same key race, the loser's
     * insert fails on the unique index, its transaction is rolled back, and only then can it read
     * the winner's payment.
     */
    @Override
    public Payment create(PaymentDraft draft, String idempotencyKey) {
        var existing = repository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return sameOrConflict(existing.get(), draft);
        }
        try {
            return transaction.execute(status -> insert(draft, idempotencyKey));
        } catch (DataIntegrityViolationException e) {
            return repository.findByIdempotencyKey(idempotencyKey)
                    .map(winner -> sameOrConflict(winner, draft))
                    .orElseThrow(() -> e);
        }
    }

    @Override
    @Transactional
    public Payment create(PaymentDraft draft) {
        return insert(draft, null);
    }

    @Override
    @Transactional(readOnly = true)
    public Payment get(long id) {
        return repository.findById(id).orElseThrow(() -> new PaymentNotFoundException(id));
    }

    /**
     * Each attempt is a separate transaction: a lock timeout or deadlock aborts the transaction in PostgreSQL,
     * so the retry must start a new one. That is why this method is not {@code @Transactional}.
     */
    @Override
    public Payment confirm(long id) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("confirm() starts its own transactions and must not join a running one");
        }
        try {
            return transientFailureRetry.invoke(() -> transaction.execute(status -> confirmInTransaction(id)));
        } catch (ApiException e) {
            metrics.confirmationRejected(e.code());
            throw e;
        }
    }

    @Override
    public int expireIdempotencyKeys(Instant createdBefore, int batchSize) {
        int total = 0;
        int cleared;
        do {
            // short transactions: the job never holds many row locks at once
            cleared = transaction.execute(status -> repository.clearIdempotencyKeys(createdBefore, batchSize));
            total += cleared;
        } while (cleared == batchSize);
        metrics.idempotencyKeysExpired(total);
        return total;
    }

    /** Lock order: payment, then whatever listeners lock, then wallets (in id order). */
    private Payment confirmInTransaction(long id) {
        Payment payment = repository.lockById(id).orElseThrow(() -> new PaymentNotFoundException(id));
        if (payment.isPosted()) {
            return payment;
        }
        listeners.forEach(listener -> listener.beforeConfirm(payment));
        walletService.moveFunds(payment.getId(), payment.getSourceWalletId(), payment.getTargetWalletId(),
                payment.getAmount());
        payment.markPosted(clock.instant());
        listeners.forEach(listener -> listener.afterPosted(payment));
        metrics.posted(payment.getType());
        log.info("Payment {} posted: {} {} from wallet {} to wallet {}", payment.getId(), payment.getType(),
                payment.getAmount(), payment.getSourceWalletId(), payment.getTargetWalletId());
        return payment;
    }

    private Payment insert(PaymentDraft draft, String idempotencyKey) {
        if (draft.sourceWalletId() != null && draft.sourceWalletId().equals(draft.targetWalletId())) {
            throw new SameWalletTransferException();
        }
        if (draft.sourceWalletId() != null) {
            walletService.requireExists(draft.sourceWalletId());
        }
        if (draft.targetWalletId() != null) {
            walletService.requireExists(draft.targetWalletId());
        }
        // flush so that a duplicate idempotency key fails here, inside the transaction
        Payment payment = repository.saveAndFlush(draft.toPayment(idempotencyKey, clock.instant()));
        metrics.created(payment.getType());
        return payment;
    }

    private static Payment sameOrConflict(Payment existing, PaymentDraft draft) {
        if (!draft.matches(existing)) {
            throw new IdempotencyKeyReusedException();
        }
        return existing;
    }
}

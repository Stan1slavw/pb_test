package com.stanislav.pb_test.funding.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.stanislav.pb_test.funding.entity.PaymentOrigin;
import com.stanislav.pb_test.funding.entity.ScheduleItem;

public record ScheduleItemResponse(long id, LocalDate dueDate, BigDecimal amount, Long paymentId,
                                   PaymentOrigin paymentOrigin, boolean paid, Instant paidAt) {

    public static ScheduleItemResponse from(ScheduleItem item) {
        return new ScheduleItemResponse(item.getId(), item.getDueDate(), item.getAmount(), item.getPaymentId(),
                item.getPaymentOrigin(), item.isPaid(), item.getPaidAt());
    }
}

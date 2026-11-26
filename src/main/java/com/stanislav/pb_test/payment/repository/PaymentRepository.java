package com.stanislav.pb_test.payment.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.stanislav.pb_test.payment.entity.Payment;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    /** SELECT ... FOR UPDATE: concurrent confirmations of one payment are serialized. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> lockById(long id);

    /**
     * Forgets the idempotency keys of up to {@code limit} payments created before {@code createdBefore}.
     * SKIP LOCKED: payments that are being confirmed right now are left for the next batch instead of waiting.
     *
     * @return number of cleared keys
     */
    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE payment SET idempotency_key = NULL
            WHERE id IN (
                SELECT id FROM payment
                WHERE idempotency_key IS NOT NULL AND created_at < :createdBefore
                ORDER BY created_at
                LIMIT :limit
                FOR UPDATE SKIP LOCKED)
            """)
    int clearIdempotencyKeys(Instant createdBefore, int limit);
}

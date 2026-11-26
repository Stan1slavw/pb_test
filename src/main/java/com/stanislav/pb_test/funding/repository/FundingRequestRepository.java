package com.stanislav.pb_test.funding.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.stanislav.pb_test.funding.dto.DueItem;
import com.stanislav.pb_test.funding.entity.FundingRequest;

import jakarta.persistence.LockModeType;

public interface FundingRequestRepository extends JpaRepository<FundingRequest, Long> {

    /**
     * SELECT ... FOR UPDATE on the request row. Every change to a request or its items
     * (payment creation, confirmation, suspension) takes this lock, so they are serialized per request.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from FundingRequest r where r.id = :id")
    Optional<FundingRequest> lockById(long id);

    @EntityGraph(attributePaths = "items")
    @Query("select r from FundingRequest r where r.id = :id")
    Optional<FundingRequest> findWithItemsById(long id);

    /** Id of the request whose schedule item is paid by the given payment, if any. */
    @Query("select i.fundingRequest.id from ScheduleItem i where i.paymentId = :paymentId")
    Optional<Long> findRequestIdByPaymentId(long paymentId);

    /** Items that are due and still have no payment, in id order for keyset pagination. */
    @Query("""
            select new com.stanislav.pb_test.funding.dto.DueItem(i.fundingRequest.id, i.id)
            from ScheduleItem i
            where i.paymentId is null
              and i.dueDate <= :today
              and i.id > :afterItemId
              and i.fundingRequest.status in (
                  com.stanislav.pb_test.funding.entity.FundingRequestStatus.APPROVED,
                  com.stanislav.pb_test.funding.entity.FundingRequestStatus.PARTIALLY_PAID)
            order by i.id
            """)
    List<DueItem> findDueItems(LocalDate today, long afterItemId, Limit limit);
}

package com.stanislav.pb_test.wallet.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import com.stanislav.pb_test.wallet.entity.Wallet;

import jakarta.persistence.LockModeType;

public interface WalletRepository extends JpaRepository<Wallet, Long> {

    /**
     * SELECT ... FOR UPDATE in ascending id order. A stable lock order means two opposite
     * transfers (A->B and B->A) can never deadlock each other.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id in :ids order by w.id")
    List<Wallet> lockAllByIdOrdered(Collection<Long> ids);
}

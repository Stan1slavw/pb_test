package com.stanislav.pb_test.wallet.repository;

import java.util.List;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import com.stanislav.pb_test.wallet.entity.LedgerEntry;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    /** One statement page, newest entry first; served by the (wallet_id, id) index without counting or offset. */
    List<LedgerEntry> findByWalletIdAndIdLessThanOrderByIdDesc(long walletId, long beforeId, Limit limit);
}

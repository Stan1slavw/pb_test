package com.stanislav.pb_test.wallet.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.stanislav.pb_test.wallet.entity.LedgerEntry;
import com.stanislav.pb_test.wallet.entity.Wallet;
import com.stanislav.pb_test.wallet.exception.WalletNotFoundException;
import com.stanislav.pb_test.wallet.repository.LedgerEntryRepository;
import com.stanislav.pb_test.wallet.repository.WalletRepository;
import com.stanislav.pb_test.wallet.service.WalletService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {

    private final WalletRepository walletRepository;
    private final LedgerEntryRepository ledgerRepository;
    private final Clock clock;

    @Override
    @Transactional
    public Wallet create(String ownerName) {
        return walletRepository.save(new Wallet(ownerName, clock.instant()));
    }

    @Override
    @Transactional(readOnly = true)
    public Wallet get(long id) {
        return walletRepository.findById(id).orElseThrow(() -> new WalletNotFoundException(id));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Wallet> list(Pageable pageable) {
        return walletRepository.findAll(pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerEntry> entries(long walletId, Long beforeId, int limit) {
        requireExists(walletId);
        long before = beforeId != null ? beforeId : Long.MAX_VALUE;
        return ledgerRepository.findByWalletIdAndIdLessThanOrderByIdDesc(walletId, before, Limit.of(limit));
    }

    @Override
    @Transactional(readOnly = true)
    public void requireExists(long id) {
        if (!walletRepository.existsById(id)) {
            throw new WalletNotFoundException(id);
        }
    }

    /** Both wallets are locked in id order, so opposite transfers cannot deadlock. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void moveFunds(long paymentId, Long sourceId, Long targetId, BigDecimal amount) {
        List<Long> ids = Stream.of(sourceId, targetId)
                .filter(Objects::nonNull)
                .toList();
        Map<Long, Wallet> locked = walletRepository.lockAllByIdOrdered(ids).stream()
                .collect(Collectors.toMap(Wallet::getId, Function.identity()));

        Instant now = clock.instant();
        if (sourceId != null) {
            Wallet source = wallet(locked, sourceId);
            source.debit(amount, now);
            ledgerRepository.save(LedgerEntry.debit(source, paymentId, amount, now));
        }
        if (targetId != null) {
            Wallet target = wallet(locked, targetId);
            target.credit(amount, now);
            ledgerRepository.save(LedgerEntry.credit(target, paymentId, amount, now));
        }
    }

    private static Wallet wallet(Map<Long, Wallet> locked, long id) {
        Wallet wallet = locked.get(id);
        if (wallet == null) {
            throw new WalletNotFoundException(id);
        }
        return wallet;
    }
}

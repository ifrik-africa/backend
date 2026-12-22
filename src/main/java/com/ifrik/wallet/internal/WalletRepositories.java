package com.ifrik.wallet.internal;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface WalletRepository extends JpaRepository<Wallet, UUID> {

    Optional<Wallet> findByUserId(UUID userId);

    List<Wallet> findByUserIdIn(Collection<UUID> userIds);

    /** Verrou : les opérations d'un même portefeuille passent une par une (code PIN, plafonds). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.userId = :userId")
    Optional<Wallet> lockByUserId(UUID userId);
}

interface WithdrawalRepository extends JpaRepository<Withdrawal, UUID> {

    Page<Withdrawal> findByUserId(UUID userId, Pageable pageable);

    Page<Withdrawal> findByAgencyId(UUID agencyId, Pageable pageable);
}

interface MerchantRepository extends JpaRepository<Merchant, UUID> {

    Optional<Merchant> findByCode(String code);

    @Query(value = "select nextval('merchant_code_seq')", nativeQuery = true)
    long nextCode();
}

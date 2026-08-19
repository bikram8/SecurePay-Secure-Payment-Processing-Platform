package com.securepay.repository;

import com.securepay.domain.Account;
import com.securepay.domain.Transaction;
import com.securepay.domain.enums.TransactionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface TransactionRepository extends JpaRepository<Transaction, UUID> {

    Optional<Transaction> findByReference(String reference);

    boolean existsByReference(String reference);

    Page<Transaction> findByStatus(TransactionStatus status, Pageable pageable);

    /** Velocity signal: how many transactions has this account sent recently? */
    @Query("select count(t) from Transaction t where t.sourceAccount = :account and t.occurredAt >= :since")
    long countRecentBySource(@Param("account") Account account, @Param("since") Instant since);

    /** Cumulative outflow, used for daily limit enforcement. */
    @Query("select coalesce(sum(t.amount), 0) from Transaction t " +
           "where t.sourceAccount = :account and t.occurredAt >= :since " +
           "and t.status in (com.securepay.domain.enums.TransactionStatus.APPROVED, " +
           "com.securepay.domain.enums.TransactionStatus.UNDER_REVIEW)")
    BigDecimal sumRecentBySource(@Param("account") Account account, @Param("since") Instant since);

    /** Fan-out signal: how many distinct beneficiaries in the window? */
    @Query("select count(distinct t.destAccount.id) from Transaction t " +
           "where t.sourceAccount = :account and t.occurredAt >= :since")
    long countDistinctBeneficiaries(@Param("account") Account account, @Param("since") Instant since);

    /** Baseline for deviation scoring. */
    @Query("select avg(t.amount) from Transaction t where t.sourceAccount = :account")
    Double averageAmountBySource(@Param("account") Account account);

    @Query("select count(t) from Transaction t where t.sourceAccount = :source and t.destAccount = :dest")
    long countBetween(@Param("source") Account source, @Param("dest") Account dest);
}

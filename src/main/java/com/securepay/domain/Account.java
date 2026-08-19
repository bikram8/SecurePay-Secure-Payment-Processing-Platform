package com.securepay.domain;

import com.securepay.domain.enums.AccountStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "accounts", indexes = @Index(name = "idx_accounts_number", columnList = "account_number"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Account {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_number", nullable = false, unique = true, length = 32)
    private String accountNumber;

    @Column(name = "holder_name", nullable = false, length = 128)
    private String holderName;

    @Column(nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private BigDecimal balance = BigDecimal.ZERO;

    @Column(name = "opened_at", nullable = false)
    private LocalDate openedAt;

    /** KYC tier 1-3. Lower tiers carry tighter limits and higher risk. */
    @Column(name = "kyc_level", nullable = false)
    @Builder.Default
    private int kycLevel = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    @Builder.Default
    private AccountStatus status = AccountStatus.ACTIVE;

    @Column(name = "daily_limit", nullable = false, precision = 18, scale = 2)
    @Builder.Default
    private BigDecimal dailyLimit = new BigDecimal("200000.00");

    /**
     * Optimistic locking guard. Two concurrent debits on the same account
     * would otherwise interleave and lose an update.
     */
    @Version
    private Long version;

    public long getAgeInDays() {
        return ChronoUnit.DAYS.between(openedAt, LocalDate.now());
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }
}

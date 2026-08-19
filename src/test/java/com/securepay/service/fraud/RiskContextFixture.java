package com.securepay.service.fraud;

import com.securepay.domain.Account;
import com.securepay.domain.enums.Channel;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Builders for common risk profiles, keeping the tests readable. */
public final class RiskContextFixture {

    public static Account account(String number, int ageDays, int kyc, String balance) {
        return Account.builder()
                .id(java.util.UUID.randomUUID())
                .accountNumber(number)
                .holderName("Test " + number)
                .openedAt(LocalDate.now().minusDays(ageDays))
                .kycLevel(kyc)
                .balance(new BigDecimal(balance))
                .dailyLimit(new BigDecimal("200000"))
                .build();
    }

    /** Established account, daytime, trusted device, ordinary amount. */
    public static RiskContext.RiskContextBuilder benign() {
        return RiskContext.builder()
                .sourceAccount(account("AC000001", 900, 3, "500000"))
                .destAccount(account("AC000002", 800, 3, "500000"))
                .amount(new BigDecimal("2500"))
                .channel(Channel.UPI)
                .occurredAt(daytime())
                .deviceTrustScore(92.0)
                .geoDistanceKm(5.0)
                .txnCount24h(2)
                .distinctBeneficiaries7d(2)
                .dailyOutflow(new BigDecimal("4000"))
                .averageAmount(new BigDecimal("2600"))
                .newBeneficiary(false);
    }

    /** Fresh low-KYC account, 3am, untrusted device, far away, large amount. */
    public static RiskContext.RiskContextBuilder suspicious() {
        return RiskContext.builder()
                .sourceAccount(account("MU900001", 6, 1, "500000"))
                .destAccount(account("MU900002", 9, 1, "500000"))
                .amount(new BigDecimal("95000"))
                .channel(Channel.IMPS)
                .occurredAt(night())
                .deviceTrustScore(6.0)
                .geoDistanceKm(1500.0)
                .txnCount24h(22)
                .distinctBeneficiaries7d(18)
                .dailyOutflow(new BigDecimal("150000"))
                .averageAmount(new BigDecimal("3000"))
                .newBeneficiary(true);
    }

    public static Instant night() {
        return LocalDate.now().atTime(3, 12).toInstant(ZoneOffset.UTC);
    }

    public static Instant daytime() {
        return LocalDate.now().atTime(14, 30).toInstant(ZoneOffset.UTC);
    }

    private RiskContextFixture() {}
}

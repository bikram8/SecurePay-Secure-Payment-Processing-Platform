package com.securepay.service.fraud;

import com.securepay.domain.Account;
import com.securepay.domain.enums.Channel;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;

/**
 * Immutable snapshot of everything the fraud engine needs to score one
 * transaction. Assembled once by the RiskEngine so that each rule evaluates
 * against identical data and no rule can trigger extra database queries.
 */
@Getter
@Builder
public class RiskContext {

    private final Account sourceAccount;
    private final Account destAccount;
    private final BigDecimal amount;
    private final Channel channel;
    private final Instant occurredAt;

    private final double deviceTrustScore;
    private final double geoDistanceKm;

    // Behavioural aggregates
    private final long txnCount24h;
    private final long distinctBeneficiaries7d;
    private final BigDecimal dailyOutflow;
    private final BigDecimal averageAmount;
    private final boolean newBeneficiary;

    public long getSourceAccountAgeDays() {
        return sourceAccount.getAgeInDays();
    }

    public long getDestAccountAgeDays() {
        return destAccount.getAgeInDays();
    }

    public int getSourceKycLevel() {
        return sourceAccount.getKycLevel();
    }

    public int getHourOfDay() {
        return occurredAt.atZone(ZoneOffset.UTC).getHour();
    }

    public boolean isNightTime() {
        int h = getHourOfDay();
        return h >= 0 && h < 5;
    }

    /** Ratio of this amount to the account's historical average. */
    public double getAmountDeviationRatio() {
        if (averageAmount == null || averageAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return 1.0;
        }
        return amount.divide(averageAmount, 4, java.math.RoundingMode.HALF_UP).doubleValue();
    }

    public double getAmountAsDouble() {
        return amount.doubleValue();
    }
}

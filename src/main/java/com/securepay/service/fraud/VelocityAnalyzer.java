package com.securepay.service.fraud;

import org.springframework.stereotype.Component;

/**
 * Behavioural velocity component.
 *
 * Captures burst patterns that a single-transaction view cannot see:
 * rapid-fire transactions, beneficiary fan-out, and daily limit exhaustion.
 * These are the signatures of account takeover and mule layering.
 */
@Component
public class VelocityAnalyzer {

    private static final double NORMAL_TXN_24H = 20.0;
    private static final double NORMAL_BENEFICIARIES_7D = 15.0;

    public double score(RiskContext ctx) {
        double txnVelocity = Math.min(ctx.getTxnCount24h() / NORMAL_TXN_24H, 1.0);
        double fanOut = Math.min(ctx.getDistinctBeneficiaries7d() / NORMAL_BENEFICIARIES_7D, 1.0);

        double limitUsage = 0.0;
        double dailyLimit = ctx.getSourceAccount().getDailyLimit().doubleValue();
        if (dailyLimit > 0) {
            double projected = ctx.getDailyOutflow().add(ctx.getAmount()).doubleValue();
            limitUsage = Math.min(projected / dailyLimit, 1.0);
        }

        double newAccountFactor = ctx.getSourceAccountAgeDays() < 30
                ? 1.0 - (ctx.getSourceAccountAgeDays() / 30.0)
                : 0.0;

        double weighted =
                txnVelocity      * 0.35
              + fanOut           * 0.30
              + limitUsage       * 0.20
              + newAccountFactor * 0.15;

        return Math.round(Math.max(0, Math.min(100, weighted * 100.0)) * 100.0) / 100.0;
    }
}

package com.securepay.service.fraud;

import com.securepay.domain.FraudRule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Factory pattern. Translates a persisted FraudRule row into an executable
 * RuleEvaluator strategy.
 *
 * Keeping construction here means the risk engine never switches on rule
 * type, and an unrecognised type degrades to "skip this rule" rather than
 * aborting the whole assessment.
 */
@Component
public class RuleFactory {

    private static final Logger log = LoggerFactory.getLogger(RuleFactory.class);

    public Optional<RuleEvaluator> create(FraudRule rule) {
        final RuleType type;
        try {
            type = RuleType.valueOf(rule.getRuleType());
        } catch (IllegalArgumentException ex) {
            log.warn("Unknown rule type '{}' on rule {} — skipping",
                     rule.getRuleType(), rule.getCode());
            return Optional.empty();
        }

        final String code = rule.getCode();
        final String desc = rule.getDescription();
        final double weight = rule.getWeight();
        final double t1 = rule.getThreshold();
        final double t2 = rule.getSecondaryThreshold() == null ? 0.0 : rule.getSecondaryThreshold();

        RuleEvaluator evaluator = switch (type) {

            case AMOUNT_THRESHOLD -> build(code, desc, weight,
                ctx -> ctx.getAmountAsDouble() > t1);

            case NEW_ACCOUNT_HIGH_VALUE -> build(code, desc, weight,
                ctx -> ctx.getSourceAccountAgeDays() < t1 && ctx.getAmountAsDouble() > t2);

            case VELOCITY_COUNT -> build(code, desc, weight,
                ctx -> ctx.getTxnCount24h() > t1);

            case DEVICE_TRUST -> build(code, desc, weight,
                ctx -> ctx.getDeviceTrustScore() < t1);

            case GEO_DISTANCE -> build(code, desc, weight,
                ctx -> ctx.getGeoDistanceKm() > t1);

            case NIGHT_HIGH_VALUE -> build(code, desc, weight,
                ctx -> ctx.isNightTime() && ctx.getAmountAsDouble() > t1);

            case BENEFICIARY_FANOUT -> build(code, desc, weight,
                ctx -> ctx.getDistinctBeneficiaries7d() > t1);

            case LOW_KYC_HIGH_VALUE -> build(code, desc, weight,
                ctx -> ctx.getSourceKycLevel() <= t1 && ctx.getAmountAsDouble() > t2);

            case AMOUNT_DEVIATION -> build(code, desc, weight,
                ctx -> ctx.getAmountDeviationRatio() > t1);

            case NEW_BENEFICIARY_HIGH_VALUE -> build(code, desc, weight,
                ctx -> ctx.isNewBeneficiary() && ctx.getAmountAsDouble() > t1);

            case DEST_ACCOUNT_AGE -> build(code, desc, weight,
                ctx -> ctx.getDestAccountAgeDays() < t1 && ctx.getAmountAsDouble() > t2);

            case DAILY_LIMIT_APPROACH -> build(code, desc, weight,
                ctx -> ctx.getDailyOutflow()
                          .add(ctx.getAmount())
                          .doubleValue()
                       > ctx.getSourceAccount().getDailyLimit().doubleValue() * t1);
        };

        return Optional.of(evaluator);
    }

    /** Adapts a lambda condition into a full RuleEvaluator. */
    private RuleEvaluator build(String code, String description, double weight,
                                java.util.function.Predicate<RiskContext> condition) {
        return new RuleEvaluator() {
            @Override public boolean evaluate(RiskContext ctx) { return condition.test(ctx); }
            @Override public String getCode() { return code; }
            @Override public double getWeight() { return weight; }
            @Override public String getDescription() { return description; }
        };
    }
}

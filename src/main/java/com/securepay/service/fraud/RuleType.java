package com.securepay.service.fraud;

/**
 * Discriminator stored on FraudRule.ruleType. RuleFactory maps each value
 * to a concrete evaluator, so adding a rule to the database requires no
 * code change unless a genuinely new heuristic is needed.
 */
public enum RuleType {
    AMOUNT_THRESHOLD,
    NEW_ACCOUNT_HIGH_VALUE,
    VELOCITY_COUNT,
    DEVICE_TRUST,
    GEO_DISTANCE,
    NIGHT_HIGH_VALUE,
    BENEFICIARY_FANOUT,
    LOW_KYC_HIGH_VALUE,
    AMOUNT_DEVIATION,
    NEW_BENEFICIARY_HIGH_VALUE,
    DEST_ACCOUNT_AGE,
    DAILY_LIMIT_APPROACH
}

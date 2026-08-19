package com.securepay.service.fraud;

/**
 * Strategy interface. Each concrete evaluator encapsulates one fraud
 * heuristic and is constructed by RuleFactory from a database row.
 */
public interface RuleEvaluator {

    /** @return true when this rule's condition is met. */
    boolean evaluate(RiskContext context);

    /** Stable identifier, mirrors FraudRule.code. */
    String getCode();

    /** Points added to the rule score when the rule fires. */
    double getWeight();

    /** Human-readable reason, surfaced to investigators. */
    String getDescription();
}

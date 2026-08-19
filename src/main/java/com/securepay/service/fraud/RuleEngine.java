package com.securepay.service.fraud;

import com.securepay.domain.FraudRule;
import com.securepay.repository.FraudRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic rule component. Loads active rules from the database,
 * builds evaluators via the factory, and accumulates weights for every
 * rule that fires.
 *
 * A rule that throws is logged and skipped: one malformed configuration
 * row must never prevent a transaction from being scored.
 */
@Component
public class RuleEngine {

    private static final Logger log = LoggerFactory.getLogger(RuleEngine.class);

    private final FraudRuleRepository ruleRepository;
    private final RuleFactory ruleFactory;

    public RuleEngine(FraudRuleRepository ruleRepository, RuleFactory ruleFactory) {
        this.ruleRepository = ruleRepository;
        this.ruleFactory = ruleFactory;
    }

    @Transactional(readOnly = true)
    public RuleOutcome evaluate(RiskContext ctx) {
        List<FraudRule> active = ruleRepository.findByActiveTrue();

        double total = 0.0;
        List<String> fired = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        for (FraudRule rule : active) {
            var evaluatorOpt = ruleFactory.create(rule);
            if (evaluatorOpt.isEmpty()) continue;

            RuleEvaluator evaluator = evaluatorOpt.get();
            try {
                if (evaluator.evaluate(ctx)) {
                    total += evaluator.getWeight();
                    fired.add(evaluator.getCode());
                    reasons.add(evaluator.getDescription());
                }
            } catch (RuntimeException ex) {
                log.warn("Rule {} failed to evaluate: {}", rule.getCode(), ex.getMessage());
            }
        }

        return new RuleOutcome(Math.min(total, 100.0), fired, reasons);
    }

    public record RuleOutcome(double score, List<String> firedCodes, List<String> reasons) {}
}

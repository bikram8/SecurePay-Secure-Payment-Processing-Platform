package com.securepay.service.fraud;

import com.securepay.config.RiskProperties;
import com.securepay.domain.enums.Decision;
import com.securepay.domain.enums.RiskLevel;
import org.springframework.stereotype.Component;

/**
 * Decision Engine. Converts a numeric risk score into one of three terminal
 * outcomes: ALLOW, REVIEW, BLOCK.
 *
 * Includes a mandatory escalation floor. Weighted fusion can otherwise
 * dilute strong deterministic evidence: a transaction firing six independent
 * rules may still average into the middle band because rules carry only part
 * of the total weight. When the rule score alone crosses the escalation
 * threshold the decision is forced upward regardless of the fused score.
 */
@Component
public class DecisionEngine {

    private final RiskProperties props;

    public DecisionEngine(RiskProperties props) {
        this.props = props;
    }

    public Outcome decide(double finalScore, double ruleScore) {
        if (finalScore >= props.getThresholdHigh() || ruleScore >= props.getRuleEscalateHigh()) {
            return new Outcome(RiskLevel.HIGH, Decision.BLOCK);
        }
        if (finalScore >= props.getThresholdMedium() || ruleScore >= props.getRuleEscalateMedium()) {
            return new Outcome(RiskLevel.MEDIUM, Decision.REVIEW);
        }
        return new Outcome(RiskLevel.LOW, Decision.ALLOW);
    }

    public record Outcome(RiskLevel riskLevel, Decision decision) {}
}

package com.securepay.service.fraud;

import com.securepay.config.RiskProperties;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Fraud/Risk Engine facade.
 *
 * Fuses three independent signals into one score:
 *   rules    — deterministic policy, explainable, tuned by risk officers
 *   anomaly  — statistical deviation from the account's own baseline
 *   velocity — burst and fan-out behaviour across a time window
 *
 * Weights are externalised to configuration so they can be retuned without
 * recompiling.
 */
@Service
public class RiskEngine {

    private final RuleEngine ruleEngine;
    private final AnomalyDetector anomalyDetector;
    private final VelocityAnalyzer velocityAnalyzer;
    private final RiskProperties props;

    public RiskEngine(RuleEngine ruleEngine,
                      AnomalyDetector anomalyDetector,
                      VelocityAnalyzer velocityAnalyzer,
                      RiskProperties props) {
        this.ruleEngine = ruleEngine;
        this.anomalyDetector = anomalyDetector;
        this.velocityAnalyzer = velocityAnalyzer;
        this.props = props;
    }

    public ScoringResult score(RiskContext ctx) {
        RuleEngine.RuleOutcome rules = ruleEngine.evaluate(ctx);
        double anomaly = anomalyDetector.score(ctx);
        double velocity = velocityAnalyzer.score(ctx);

        double fused =
                rules.score() * props.getWeightRules()
              + anomaly       * props.getWeightAnomaly()
              + velocity      * props.getWeightVelocity();

        fused = Math.round(Math.max(0, Math.min(100, fused)) * 100.0) / 100.0;

        return ScoringResult.builder()
                .ruleScore(rules.score())
                .anomalyScore(anomaly)
                .velocityScore(velocity)
                .finalScore(fused)
                .triggeredRules(rules.firedCodes())
                .explanation(buildExplanation(ctx, rules.reasons(), fused))
                .build();
    }

    /**
     * Investigators read sentences, not score vectors. This renders the
     * decision into something a human can act on directly.
     */
    private String buildExplanation(RiskContext ctx, List<String> reasons, double score) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("A %d-day-old account transferred %.2f %s via %s",
                ctx.getSourceAccountAgeDays(),
                ctx.getAmountAsDouble(),
                "INR",
                ctx.getChannel()));

        if (ctx.isNightTime()) {
            sb.append(String.format(" at %02d:00 (overnight)", ctx.getHourOfDay()));
        }
        if (ctx.isNewBeneficiary()) {
            sb.append(" to a previously unseen beneficiary");
        }
        if (ctx.getGeoDistanceKm() > 200) {
            sb.append(String.format(" from %.0fkm away", ctx.getGeoDistanceKm()));
        }
        sb.append(". ");

        if (!reasons.isEmpty()) {
            sb.append("Concerns: ");
            sb.append(String.join("; ", reasons.subList(0, Math.min(4, reasons.size()))));
            sb.append(". ");
        }
        sb.append(String.format("Composite risk score %.2f.", score));
        return sb.length() > 990 ? sb.substring(0, 990) : sb.toString();
    }
}

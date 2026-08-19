package com.securepay.service.fraud;

import com.securepay.config.RiskProperties;
import com.securepay.domain.enums.Decision;
import com.securepay.domain.enums.RiskLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("DecisionEngine — threshold boundaries and escalation floors")
class DecisionEngineTest {

    private DecisionEngine engine;
    private RiskProperties props;

    @BeforeEach
    void setUp() {
        props = new RiskProperties();   // defaults: high 60, medium 30, escalate 75/45
        engine = new DecisionEngine(props);
    }

    @Test
    @DisplayName("score exactly at the HIGH threshold blocks")
    void exactlyHighThreshold() {
        var outcome = engine.decide(60.0, 0.0);
        assertThat(outcome.riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(outcome.decision()).isEqualTo(Decision.BLOCK);
    }

    @Test
    @DisplayName("one hundredth below HIGH falls back to MEDIUM")
    void justBelowHigh() {
        assertThat(engine.decide(59.99, 0.0).riskLevel()).isEqualTo(RiskLevel.MEDIUM);
    }

    @Test
    @DisplayName("score exactly at the MEDIUM threshold routes to review")
    void exactlyMediumThreshold() {
        var outcome = engine.decide(30.0, 0.0);
        assertThat(outcome.riskLevel()).isEqualTo(RiskLevel.MEDIUM);
        assertThat(outcome.decision()).isEqualTo(Decision.REVIEW);
    }

    @Test
    @DisplayName("one hundredth below MEDIUM is allowed")
    void justBelowMedium() {
        var outcome = engine.decide(29.99, 0.0);
        assertThat(outcome.riskLevel()).isEqualTo(RiskLevel.LOW);
        assertThat(outcome.decision()).isEqualTo(Decision.ALLOW);
    }

    @Test
    @DisplayName("zero and maximum scores classify correctly")
    void extremes() {
        assertThat(engine.decide(0.0, 0.0).riskLevel()).isEqualTo(RiskLevel.LOW);
        assertThat(engine.decide(100.0, 0.0).riskLevel()).isEqualTo(RiskLevel.HIGH);
    }

    // --- Escalation floors: strong rule evidence must not be averaged away ---

    @Test
    @DisplayName("high rule score forces BLOCK even when the fused score is low")
    void ruleEscalationForcesBlock() {
        var outcome = engine.decide(20.0, 80.0);
        assertThat(outcome.riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(outcome.decision()).isEqualTo(Decision.BLOCK);
    }

    @Test
    @DisplayName("moderate rule score forces REVIEW even when the fused score is low")
    void ruleEscalationForcesReview() {
        var outcome = engine.decide(5.0, 50.0);
        assertThat(outcome.decision()).isEqualTo(Decision.REVIEW);
    }

    @Test
    @DisplayName("rule score below the floor does not escalate")
    void noEscalationBelowFloor() {
        assertThat(engine.decide(5.0, 20.0).riskLevel()).isEqualTo(RiskLevel.LOW);
    }

    @Test
    @DisplayName("escalation boundary is inclusive")
    void escalationBoundaryInclusive() {
        assertThat(engine.decide(0.0, 75.0).riskLevel()).isEqualTo(RiskLevel.HIGH);
        assertThat(engine.decide(0.0, 74.99).riskLevel()).isEqualTo(RiskLevel.MEDIUM);
    }
}

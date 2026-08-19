package com.securepay.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("RiskProperties — configuration invariants")
class RiskPropertiesTest {

    @Test
    @DisplayName("default weights sum to exactly 1.0")
    void defaultWeightsValid() {
        RiskProperties p = new RiskProperties();
        assertThat(p.getWeightRules() + p.getWeightAnomaly() + p.getWeightVelocity())
                .isEqualTo(1.0);
    }

    @Test
    @DisplayName("startup fails fast when weights do not sum to 1.0")
    void invalidWeightsRejected() {
        RiskProperties p = new RiskProperties();
        p.setWeightRules(0.9);
        p.setWeightAnomaly(0.9);
        p.setWeightVelocity(0.9);

        assertThatThrownBy(p::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must sum to 1.0");
    }

    @Test
    @DisplayName("startup fails when the medium threshold is not below high")
    void invertedThresholdsRejected() {
        RiskProperties p = new RiskProperties();
        p.setThresholdMedium(80.0);
        p.setThresholdHigh(60.0);

        assertThatThrownBy(p::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("thresholdMedium");
    }
}

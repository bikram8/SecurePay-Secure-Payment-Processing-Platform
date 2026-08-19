package com.securepay.config;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Externalised risk tuning. Every threshold and weight is configurable via
 * application.yml or environment variables, so risk policy can change
 * without a rebuild.
 */
@Component
@ConfigurationProperties(prefix = "securepay.risk")
@Getter @Setter
public class RiskProperties {

    private double thresholdHigh = 60.0;
    private double thresholdMedium = 30.0;

    /** Rule score at or above which the decision escalates regardless of fusion. */
    private double ruleEscalateHigh = 75.0;
    private double ruleEscalateMedium = 45.0;

    private double weightRules = 0.50;
    private double weightAnomaly = 0.25;
    private double weightVelocity = 0.25;

    @PostConstruct
    void validate() {
        double sum = weightRules + weightAnomaly + weightVelocity;
        if (Math.abs(sum - 1.0) > 1e-6) {
            throw new IllegalStateException(
                "securepay.risk weights must sum to 1.0 but were " + sum);
        }
        if (thresholdMedium >= thresholdHigh) {
            throw new IllegalStateException(
                "thresholdMedium must be below thresholdHigh");
        }
    }
}

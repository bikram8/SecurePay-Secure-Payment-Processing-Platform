package com.securepay.service.fraud;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ScoringResult {
    private final double ruleScore;
    private final double anomalyScore;
    private final double velocityScore;
    private final double finalScore;
    private final List<String> triggeredRules;
    private final String explanation;
}

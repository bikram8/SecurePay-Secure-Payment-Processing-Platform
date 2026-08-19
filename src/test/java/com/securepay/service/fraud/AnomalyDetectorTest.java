package com.securepay.service.fraud;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("AnomalyDetector — statistical deviation scoring")
class AnomalyDetectorTest {

    private final AnomalyDetector detector = new AnomalyDetector();

    @Test
    @DisplayName("normal behaviour scores low")
    void benignScoresLow() {
        double score = detector.score(RiskContextFixture.benign().build());
        assertThat(score).isLessThan(25.0);
    }

    @Test
    @DisplayName("deviant behaviour scores substantially higher than normal")
    void suspiciousScoresHigher() {
        double benign = detector.score(RiskContextFixture.benign().build());
        double suspicious = detector.score(RiskContextFixture.suspicious().build());
        assertThat(suspicious).isGreaterThan(benign + 25.0);
    }

    @Test
    @DisplayName("score is always bounded to 0-100")
    void scoreBounded() {
        var extreme = RiskContextFixture.suspicious()
                .amount(new BigDecimal("99999999"))
                .geoDistanceKm(999999)
                .deviceTrustScore(0)
                .averageAmount(new BigDecimal("1"))
                .build();
        assertThat(detector.score(extreme)).isBetween(0.0, 100.0);
    }

    @Test
    @DisplayName("a null historical average does not blow up the calculation")
    void handlesMissingAverage() {
        var ctx = RiskContextFixture.benign().averageAmount(null).build();
        assertThat(detector.score(ctx)).isBetween(0.0, 100.0);
    }

    @Test
    @DisplayName("amount deviation grows logarithmically, not linearly")
    void deviationIsLogarithmic() {
        var tenX = RiskContextFixture.benign()
                .amount(new BigDecimal("26000")).averageAmount(new BigDecimal("2600")).build();
        var twentyX = RiskContextFixture.benign()
                .amount(new BigDecimal("52000")).averageAmount(new BigDecimal("2600")).build();

        // 20x must not score double 10x — the curve flattens
        assertThat(detector.score(twentyX))
                .isLessThan(detector.score(tenX) * 2);
    }

    @Test
    @DisplayName("overnight activity raises the score relative to daytime")
    void nightRaisesScore() {
        double day = detector.score(
                RiskContextFixture.benign().occurredAt(RiskContextFixture.daytime()).build());
        double night = detector.score(
                RiskContextFixture.benign().occurredAt(RiskContextFixture.night()).build());
        assertThat(night).isGreaterThan(day);
    }
}

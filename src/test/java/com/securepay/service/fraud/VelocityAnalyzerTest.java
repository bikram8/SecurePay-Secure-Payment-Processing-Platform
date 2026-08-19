package com.securepay.service.fraud;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("VelocityAnalyzer — burst and fan-out behaviour")
class VelocityAnalyzerTest {

    private final VelocityAnalyzer analyzer = new VelocityAnalyzer();

    @Test
    @DisplayName("ordinary transaction cadence scores low")
    void benignScoresLow() {
        assertThat(analyzer.score(RiskContextFixture.benign().build())).isLessThan(30.0);
    }

    @Test
    @DisplayName("rapid-fire transactions raise the score")
    void burstRaisesScore() {
        var quiet = RiskContextFixture.benign().txnCount24h(1).build();
        var burst = RiskContextFixture.benign().txnCount24h(30).build();
        assertThat(analyzer.score(burst)).isGreaterThan(analyzer.score(quiet));
    }

    @Test
    @DisplayName("beneficiary fan-out raises the score")
    void fanOutRaisesScore() {
        var few = RiskContextFixture.benign().distinctBeneficiaries7d(1).build();
        var many = RiskContextFixture.benign().distinctBeneficiaries7d(25).build();
        assertThat(analyzer.score(many)).isGreaterThan(analyzer.score(few));
    }

    @Test
    @DisplayName("a brand new account carries inherent velocity risk")
    void newAccountRaisesScore() {
        var old = RiskContextFixture.benign()
                .sourceAccount(RiskContextFixture.account("AC1", 900, 3, "500000")).build();
        var fresh = RiskContextFixture.benign()
                .sourceAccount(RiskContextFixture.account("AC2", 2, 3, "500000")).build();
        assertThat(analyzer.score(fresh)).isGreaterThan(analyzer.score(old));
    }

    @Test
    @DisplayName("approaching the daily limit raises the score")
    void limitUsageRaisesScore() {
        var low = RiskContextFixture.benign().dailyOutflow(new BigDecimal("1000")).build();
        var high = RiskContextFixture.benign().dailyOutflow(new BigDecimal("195000")).build();
        assertThat(analyzer.score(high)).isGreaterThan(analyzer.score(low));
    }

    @Test
    @DisplayName("score stays within 0-100 under extreme inputs")
    void scoreBounded() {
        var extreme = RiskContextFixture.suspicious()
                .txnCount24h(100000)
                .distinctBeneficiaries7d(100000)
                .dailyOutflow(new BigDecimal("99999999"))
                .build();
        assertThat(analyzer.score(extreme)).isBetween(0.0, 100.0);
    }
}

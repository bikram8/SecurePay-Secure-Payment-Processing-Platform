package com.securepay.service.fraud;

import com.securepay.domain.FraudRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RuleFactory — building evaluators from persisted configuration")
class RuleFactoryTest {

    private final RuleFactory factory = new RuleFactory();

    private FraudRule rule(String type, double t1, Double t2) {
        return FraudRule.builder()
                .code("TEST_" + type).description("test rule").ruleType(type)
                .threshold(t1).secondaryThreshold(t2).weight(10.0).active(true).build();
    }

    @Test
    @DisplayName("an unknown rule type is skipped rather than throwing")
    void unknownTypeIsSkipped() {
        assertThat(factory.create(rule("NOT_A_REAL_TYPE", 1, null))).isEmpty();
    }

    @Test
    @DisplayName("AMOUNT_THRESHOLD fires only above the threshold")
    void amountThreshold() {
        var evaluator = factory.create(rule("AMOUNT_THRESHOLD", 100000, null)).orElseThrow();

        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .amount(new BigDecimal("150000")).build())).isTrue();
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .amount(new BigDecimal("50000")).build())).isFalse();
    }

    @Test
    @DisplayName("AMOUNT_THRESHOLD is strictly greater-than at the boundary")
    void amountThresholdBoundary() {
        var evaluator = factory.create(rule("AMOUNT_THRESHOLD", 100000, null)).orElseThrow();
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .amount(new BigDecimal("100000")).build())).isFalse();
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .amount(new BigDecimal("100000.01")).build())).isTrue();
    }

    @Test
    @DisplayName("NEW_ACCOUNT_HIGH_VALUE requires both conditions")
    void compoundRuleNeedsBoth() {
        var evaluator = factory.create(rule("NEW_ACCOUNT_HIGH_VALUE", 30, 50000.0)).orElseThrow();

        // new account + large amount -> fires
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .sourceAccount(RiskContextFixture.account("A", 5, 1, "500000"))
                .amount(new BigDecimal("60000")).build())).isTrue();

        // new account but small amount -> does not fire
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .sourceAccount(RiskContextFixture.account("A", 5, 1, "500000"))
                .amount(new BigDecimal("1000")).build())).isFalse();

        // old account with large amount -> does not fire
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .sourceAccount(RiskContextFixture.account("A", 900, 3, "500000"))
                .amount(new BigDecimal("60000")).build())).isFalse();
    }

    @Test
    @DisplayName("DEVICE_TRUST fires below the trust floor")
    void deviceTrust() {
        var evaluator = factory.create(rule("DEVICE_TRUST", 25, null)).orElseThrow();
        assertThat(evaluator.evaluate(
                RiskContextFixture.benign().deviceTrustScore(10).build())).isTrue();
        assertThat(evaluator.evaluate(
                RiskContextFixture.benign().deviceTrustScore(90).build())).isFalse();
    }

    @Test
    @DisplayName("NIGHT_HIGH_VALUE requires both the hour and the amount")
    void nightHighValue() {
        var evaluator = factory.create(rule("NIGHT_HIGH_VALUE", 20000, null)).orElseThrow();

        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .occurredAt(RiskContextFixture.night())
                .amount(new BigDecimal("50000")).build())).isTrue();

        // same amount during the day -> no fire
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .occurredAt(RiskContextFixture.daytime())
                .amount(new BigDecimal("50000")).build())).isFalse();
    }

    @Test
    @DisplayName("BENEFICIARY_FANOUT tracks distinct counterparties")
    void beneficiaryFanout() {
        var evaluator = factory.create(rule("BENEFICIARY_FANOUT", 10, null)).orElseThrow();
        assertThat(evaluator.evaluate(
                RiskContextFixture.benign().distinctBeneficiaries7d(15).build())).isTrue();
        assertThat(evaluator.evaluate(
                RiskContextFixture.benign().distinctBeneficiaries7d(3).build())).isFalse();
    }

    @Test
    @DisplayName("DAILY_LIMIT_APPROACH accounts for the pending amount")
    void dailyLimitApproach() {
        var evaluator = factory.create(rule("DAILY_LIMIT_APPROACH", 0.8, null)).orElseThrow();

        // limit is 200000; 150000 already out + 30000 pending = 90% -> fires
        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .dailyOutflow(new BigDecimal("150000"))
                .amount(new BigDecimal("30000")).build())).isTrue();

        assertThat(evaluator.evaluate(RiskContextFixture.benign()
                .dailyOutflow(new BigDecimal("1000"))
                .amount(new BigDecimal("1000")).build())).isFalse();
    }

    @Test
    @DisplayName("the evaluator carries the code, weight and description through")
    void metadataPreserved() {
        var evaluator = factory.create(rule("AMOUNT_THRESHOLD", 1000, null)).orElseThrow();
        assertThat(evaluator.getCode()).isEqualTo("TEST_AMOUNT_THRESHOLD");
        assertThat(evaluator.getWeight()).isEqualTo(10.0);
        assertThat(evaluator.getDescription()).isEqualTo("test rule");
    }
}

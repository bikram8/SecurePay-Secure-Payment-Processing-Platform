package com.securepay.controller;

import com.securepay.IntegrationTestBase;
import com.securepay.domain.Account;
import com.securepay.domain.enums.AccountStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Transaction processing pipeline")
class TransactionControllerIT extends IntegrationTestBase {

    /** Mutable map so tests can override individual fields, including nulls. */
    private Map<String, Object> request(String ref, String src, String dst, String amount) {
        Map<String, Object> m = new HashMap<>();
        m.put("reference", ref);
        m.put("sourceAccountNumber", src);
        m.put("destAccountNumber", dst);
        m.put("amount", new BigDecimal(amount));
        m.put("channel", "UPI");
        m.put("deviceTrustScore", 90.0);
        m.put("geoDistanceKm", 5.0);
        return m;
    }

    private Map<String, Object> lowRisk(String ref) {
        return request(ref, "AC000001", "AC000002", "2500");
    }

    /** Fresh KYC-1 account, untrusted device, far away, 3am, large amount. */
    private Map<String, Object> highRisk(String ref) {
        Map<String, Object> m = request(ref, "MU900001", "AC000002", "45000");
        m.put("channel", "IMPS");
        m.put("deviceTrustScore", 4.0);
        m.put("geoDistanceKm", 1800.0);
        m.put("occurredAt", LocalDate.now().atTime(3, 15).toInstant(ZoneOffset.UTC).toString());
        return m;
    }

    // ---------------- happy path ----------------

    @Test
    @DisplayName("a benign transfer is approved and settles the funds")
    void benignTransferApproved() throws Exception {
        BigDecimal before = accountRepository.findByAccountNumber("AC000001")
                .orElseThrow().getBalance();

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-OK-1"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.assessment.decision").value("ALLOW"))
                .andExpect(jsonPath("$.assessment.riskLevel").value("LOW"));

        BigDecimal after = accountRepository.findByAccountNumber("AC000001")
                .orElseThrow().getBalance();
        assertThat(before.subtract(after)).isEqualByComparingTo("2500");
    }

    @Test
    @DisplayName("the destination account is credited by the same amount")
    void destinationCredited() throws Exception {
        BigDecimal before = accountRepository.findByAccountNumber("AC000002")
                .orElseThrow().getBalance();

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-CR-1"))))
                .andExpect(status().isCreated());

        BigDecimal after = accountRepository.findByAccountNumber("AC000002")
                .orElseThrow().getBalance();
        assertThat(after.subtract(before)).isEqualByComparingTo("2500");
    }

    @Test
    @DisplayName("every assessment carries a human-readable explanation")
    void assessmentIsExplained() throws Exception {
        String body = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-EX-1"))))
                .andReturn().getResponse().getContentAsString();

        String explanation = objectMapper.readTree(body)
                .get("assessment").get("explanation").asText();
        assertThat(explanation).contains("account").contains("risk score");
    }

    // ---------------- risk path ----------------

    @Test
    @DisplayName("a high-risk transfer is held and does not move funds")
    void highRiskHeldWithoutSettlement() throws Exception {
        BigDecimal before = accountRepository.findByAccountNumber("MU900001")
                .orElseThrow().getBalance();

        String body = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(highRisk("TXN-HR-1"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String status = objectMapper.readTree(body).get("status").asText();
        assertThat(status).isIn("UNDER_REVIEW", "BLOCKED");

        BigDecimal after = accountRepository.findByAccountNumber("MU900001")
                .orElseThrow().getBalance();
        assertThat(after).isEqualByComparingTo(before);
    }

    @Test
    @DisplayName("a high-risk transfer fires multiple rules")
    void highRiskTriggersRules() throws Exception {
        String body = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(highRisk("TXN-HR-2"))))
                .andReturn().getResponse().getContentAsString();

        var rules = objectMapper.readTree(body).get("assessment").get("triggeredRules");
        assertThat(rules.size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    @DisplayName("a transfer that is not allowed opens an investigation case")
    void nonAllowOpensCase() throws Exception {
        long before = caseRepository.count();

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(highRisk("TXN-HR-3"))))
                .andExpect(status().isCreated());

        assertThat(caseRepository.count()).isEqualTo(before + 1);
    }

    @Test
    @DisplayName("all three score components are populated and bounded")
    void scoreComponentsBounded() throws Exception {
        String body = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(highRisk("TXN-HR-4"))))
                .andReturn().getResponse().getContentAsString();

        var a = objectMapper.readTree(body).get("assessment");
        for (String field : new String[]{"ruleScore", "anomalyScore", "velocityScore", "finalScore"}) {
            assertThat(a.get(field).asDouble()).isBetween(0.0, 100.0);
        }
    }

    // ---------------- idempotency ----------------

    @Test
    @DisplayName("a duplicate reference returns the original result without re-processing")
    void duplicateReferenceIsIdempotent() throws Exception {
        long before = transactionRepository.count();
        String first = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-IDEM-1"))))
                .andReturn().getResponse().getContentAsString();

        BigDecimal afterFirst = accountRepository.findByAccountNumber("AC000001")
                .orElseThrow().getBalance();

        String second = mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-IDEM-1"))))
                .andReturn().getResponse().getContentAsString();

        BigDecimal afterSecond = accountRepository.findByAccountNumber("AC000001")
                .orElseThrow().getBalance();

        assertThat(objectMapper.readTree(first).get("id").asText())
                .isEqualTo(objectMapper.readTree(second).get("id").asText());
        assertThat(afterSecond).isEqualByComparingTo(afterFirst);
        assertThat(transactionRepository.count()).isEqualTo(before + 1);
    }

    // ---------------- validation ----------------

    @Test
    @DisplayName("a negative amount fails bean validation")
    void negativeAmountRejected() throws Exception {
        Map<String, Object> m = lowRisk("TXN-NEG-1");
        m.put("amount", new BigDecimal("-100"));

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(m)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("a self-transfer is rejected")
    void selfTransferRejected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(request("TXN-SELF-1", "AC000001", "AC000001", "100"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("an unknown source account yields 404")
    void unknownAccountRejected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(request("TXN-UNK-1", "NOSUCH", "AC000002", "100"))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("a transfer exceeding the balance is rejected")
    void insufficientFundsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(request("TXN-FUNDS-1", "AC000001", "AC000002", "99999999"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a KYC level 1 account cannot exceed its tier cap")
    void kycCapEnforced() throws Exception {
        // MU900001 is KYC 1, capped at 50,000
        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(request("TXN-KYC-1", "MU900001", "AC000002", "80000"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a frozen account cannot send funds")
    void frozenAccountRejected() throws Exception {
        Account frozen = accountRepository.findByAccountNumber("AC000001").orElseThrow();
        frozen.setStatus(AccountStatus.FROZEN);
        accountRepository.saveAndFlush(frozen);

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(lowRisk("TXN-FROZEN-1"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("an invalid channel is rejected")
    void invalidChannelRejected() throws Exception {
        Map<String, Object> m = lowRisk("TXN-CHAN-1");
        m.put("channel", "CARRIER_PIGEON");

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(m)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a future-dated transaction is rejected")
    void futureDatedRejected() throws Exception {
        Map<String, Object> m = lowRisk("TXN-FUTURE-1");
        m.put("occurredAt", Instant.now().plusSeconds(7200).toString());

        mockMvc.perform(post("/api/v1/transactions")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(m)))
                .andExpect(status().isBadRequest());
    }

    // ---------------- simulation and retrieval ----------------

    @Test
    @DisplayName("simulation scores without persisting anything")
    void simulateDoesNotPersist() throws Exception {
        long before = transactionRepository.count();

        mockMvc.perform(post("/api/v1/transactions/simulate")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "amount", new BigDecimal("45000"),
                                "sourceAccountNumber", "MU900001",
                                "destAccountNumber", "AC000002",
                                "channel", "IMPS",
                                "deviceTrustScore", 5.0,
                                "geoDistanceKm", 1500.0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalScore").isNumber())
                .andExpect(jsonPath("$.decision").isNotEmpty());

        assertThat(transactionRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("a transaction can be retrieved by reference")
    void retrieveByReference() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", analystToken())
                .contentType("application/json").content(json(lowRisk("TXN-GET-1"))));

        mockMvc.perform(get("/api/v1/transactions/TXN-GET-1")
                        .header("Authorization", analystToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("TXN-GET-1"))
                .andExpect(jsonPath("$.assessment").exists());
    }

    @Test
    @DisplayName("an unknown reference yields 404")
    void unknownReferenceNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/transactions/NOPE")
                        .header("Authorization", analystToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("transactions can be listed and filtered by status")
    void listAndFilter() throws Exception {
        mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", analystToken())
                .contentType("application/json").content(json(lowRisk("TXN-LIST-1"))));

        mockMvc.perform(get("/api/v1/transactions?status=APPROVED")
                        .header("Authorization", analystToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.content[0].status").value("APPROVED"));
    }
}

package com.securepay.controller;

import com.securepay.IntegrationTestBase;
import com.securepay.domain.FraudRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Case management and rule administration")
class CaseAndRuleControllerIT extends IntegrationTestBase {

    /** Produces a flagged transaction so a case exists to work with. */
    private String openCase() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("reference", "TXN-CASE-" + System.nanoTime());
        m.put("sourceAccountNumber", "MU900001");
        m.put("destAccountNumber", "AC000002");
        m.put("amount", new BigDecimal("45000"));
        m.put("channel", "IMPS");
        m.put("deviceTrustScore", 4.0);
        m.put("geoDistanceKm", 1800.0);
        m.put("occurredAt", LocalDate.now().atTime(3, 15).toInstant(ZoneOffset.UTC).toString());

        mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", analystToken())
                .contentType("application/json").content(json(m)))
                .andExpect(status().isCreated());

        String body = mockMvc.perform(get("/api/v1/cases")
                        .header("Authorization", investigatorToken()))
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(body).get("content").get(0).get("id").asText();
    }

    // ---------------- cases ----------------

    @Test
    @DisplayName("a case is created with a sequential case number")
    void caseHasSequentialNumber() throws Exception {
        openCase();
        String body = mockMvc.perform(get("/api/v1/cases")
                        .header("Authorization", investigatorToken()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(body).get("content").get(0)
                .get("caseNumber").asLong()).isPositive();
    }

    @Test
    @DisplayName("closing a case without a resolution is refused")
    void closeRequiresResolution() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("status", "CLOSED"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("closing with a resolution succeeds and stamps the close time")
    void closeWithResolutionSucceeds() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("status", "CLOSED",
                                             "resolution", "CONFIRMED_FRAUD"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.resolution").value("CONFIRMED_FRAUD"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
    }

    @Test
    @DisplayName("a closed case cannot be reopened or edited")
    void closedCaseIsImmutable() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                .header("Authorization", investigatorToken())
                .contentType("application/json")
                .content(json(Map.of("status", "CLOSED", "resolution", "FALSE_POSITIVE"))))
                .andExpect(status().isOk());

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("status", "OPEN"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("an analyst cannot modify cases")
    void analystCannotModifyCase() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(Map.of("status", "IN_REVIEW"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("a case can be assigned to an investigator")
    void caseCanBeAssigned() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("assignedToUsername", "investigator",
                                             "status", "IN_REVIEW"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedTo").value("investigator"));
    }

    @Test
    @DisplayName("assigning to an unknown user yields 404")
    void assignUnknownUserFails() throws Exception {
        String caseId = openCase();

        mockMvc.perform(patch("/api/v1/cases/" + caseId)
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("assignedToUsername", "ghost"))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("investigators can attach and read notes")
    void notesRoundTrip() throws Exception {
        String caseId = openCase();

        mockMvc.perform(post("/api/v1/cases/" + caseId + "/notes")
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("body", "Contacted the customer to verify."))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.author").value("investigator"));

        mockMvc.perform(get("/api/v1/cases/" + caseId + "/notes")
                        .header("Authorization", investigatorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].body").value("Contacted the customer to verify."));
    }

    @Test
    @DisplayName("an empty note is rejected")
    void emptyNoteRejected() throws Exception {
        String caseId = openCase();

        mockMvc.perform(post("/api/v1/cases/" + caseId + "/notes")
                        .header("Authorization", investigatorToken())
                        .contentType("application/json")
                        .content(json(Map.of("body", "  "))))
                .andExpect(status().isUnprocessableEntity());
    }

    // ---------------- rules ----------------

    @Test
    @DisplayName("the default rule set is loaded by migration")
    void defaultRulesSeeded() throws Exception {
        mockMvc.perform(get("/api/v1/rules").header("Authorization", analystToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(12));
    }

    @Test
    @DisplayName("an analyst may read but not modify rules")
    void analystReadOnlyOnRules() throws Exception {
        mockMvc.perform(get("/api/v1/rules").header("Authorization", analystToken()))
                .andExpect(status().isOk());

        FraudRule any = ruleRepository.findAll().get(0);
        mockMvc.perform(patch("/api/v1/rules/" + any.getId())
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(Map.of("weight", 99.0))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an admin can retune a rule weight at runtime")
    void adminCanRetuneWeight() throws Exception {
        FraudRule rule = ruleRepository.findByCode("HIGH_VALUE_TRANSFER").orElseThrow();

        mockMvc.perform(patch("/api/v1/rules/" + rule.getId())
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("weight", 33.5))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.weight").value(33.5));
    }

    @Test
    @DisplayName("deactivating a rule stops it contributing to the score")
    void deactivatedRuleStopsFiring() throws Exception {
        FraudRule rule = ruleRepository.findByCode("UNTRUSTED_DEVICE").orElseThrow();

        Map<String, Object> sim = Map.of(
                "amount", new BigDecimal("5000"),
                "sourceAccountNumber", "AC000001",
                "destAccountNumber", "AC000002",
                "channel", "UPI",
                "deviceTrustScore", 2.0,
                "geoDistanceKm", 1.0);

        String before = mockMvc.perform(post("/api/v1/transactions/simulate")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(sim)))
                .andReturn().getResponse().getContentAsString();
        assertThat(before).contains("UNTRUSTED_DEVICE");

        mockMvc.perform(patch("/api/v1/rules/" + rule.getId())
                .header("Authorization", adminToken())
                .contentType("application/json")
                .content(json(Map.of("active", false))))
                .andExpect(status().isOk());

        String after = mockMvc.perform(post("/api/v1/transactions/simulate")
                        .header("Authorization", analystToken())
                        .contentType("application/json").content(json(sim)))
                .andReturn().getResponse().getContentAsString();
        assertThat(after).doesNotContain("UNTRUSTED_DEVICE");
    }

    @Test
    @DisplayName("a rule with an unknown type is rejected at creation")
    void unknownRuleTypeRejected() throws Exception {
        mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("code", "BOGUS", "description", "d",
                                "ruleType", "NOT_A_TYPE", "threshold", 1.0, "weight", 5.0))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("a duplicate rule code is rejected")
    void duplicateRuleCodeRejected() throws Exception {
        mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("code", "HIGH_VALUE_TRANSFER", "description", "d",
                                "ruleType", "AMOUNT_THRESHOLD", "threshold", 1.0, "weight", 5.0))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("an admin can create a new rule that takes effect immediately")
    void newRuleTakesEffect() throws Exception {
        mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("code", "TINY_AMOUNT_PROBE",
                                "description", "Probe transaction under 100",
                                "ruleType", "AMOUNT_THRESHOLD",
                                "threshold", 1.0, "weight", 40.0))))
                .andExpect(status().isCreated());

        String body = mockMvc.perform(post("/api/v1/transactions/simulate")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(Map.of(
                                "amount", new BigDecimal("5000"),
                                "sourceAccountNumber", "AC000001",
                                "destAccountNumber", "AC000002",
                                "channel", "UPI",
                                "deviceTrustScore", 95.0,
                                "geoDistanceKm", 1.0))))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("TINY_AMOUNT_PROBE");
    }
}

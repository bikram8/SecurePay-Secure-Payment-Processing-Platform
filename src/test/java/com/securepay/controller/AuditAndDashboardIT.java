package com.securepay.controller;

import com.securepay.IntegrationTestBase;
import com.securepay.domain.AuditLog;
import com.securepay.domain.FraudRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Audit trail and operational dashboard")
class AuditAndDashboardIT extends IntegrationTestBase {

    private List<String> auditActions() {
        return auditLogRepository.findAll().stream().map(AuditLog::getAction).toList();
    }

    @Test
    @DisplayName("a successful login is recorded")
    void loginAudited() throws Exception {
        adminToken();
        assertThat(auditActions()).contains("LOGIN_SUCCESS");
    }

    @Test
    @DisplayName("a failed login is recorded even though the request fails")
    void failedLoginAudited() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "analyst", "password", "wrong"))))
                .andExpect(status().isUnauthorized());

        // REQUIRES_NEW means the audit row survives the failed transaction
        assertThat(auditActions()).contains("LOGIN_FAILED");
    }

    @Test
    @DisplayName("transaction processing is recorded with its decision")
    void transactionAudited() throws Exception {
        Map<String, Object> m = new HashMap<>();
        m.put("reference", "TXN-AUD-1");
        m.put("sourceAccountNumber", "AC000001");
        m.put("destAccountNumber", "AC000002");
        m.put("amount", new BigDecimal("1500"));
        m.put("channel", "UPI");

        mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", analystToken())
                .contentType("application/json").content(json(m)))
                .andExpect(status().isCreated());

        assertThat(auditActions()).contains("TRANSACTION_PROCESSED");

        String details = auditLogRepository.findAll().stream()
                .filter(a -> a.getAction().equals("TRANSACTION_PROCESSED"))
                .map(AuditLog::getDetails)
                .filter(d -> d != null && d.contains("TXN-AUD-1"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No audit row for TXN-AUD-1"));
        assertThat(details).contains("decision=ALLOW");
    }

    @Test
    @DisplayName("a rule change records both the old and new values")
    void ruleChangeAudited() throws Exception {
        FraudRule rule = ruleRepository.findByCode("HIGH_VALUE_TRANSFER").orElseThrow();
        double original = rule.getWeight();

        mockMvc.perform(patch("/api/v1/rules/" + rule.getId())
                .header("Authorization", adminToken())
                .contentType("application/json")
                .content(json(Map.of("weight", 44.0))))
                .andExpect(status().isOk());

        String details = auditLogRepository.findAll().stream()
                .filter(a -> a.getAction().equals("RULE_UPDATED"))
                .map(AuditLog::getDetails)
                .filter(d -> d != null && d.contains("44.0"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No audit row for the weight change"));

        assertThat(details).contains(String.valueOf(original));
    }

    @Test
    @DisplayName("only an admin can read the audit trail")
    void auditRestrictedToAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/audit").header("Authorization", analystToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit").header("Authorization", investigatorToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit").header("Authorization", adminToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("the audit trail can be filtered by action")
    void auditFilterable() throws Exception {
        String token = adminToken();
        mockMvc.perform(get("/api/v1/audit?action=LOGIN_SUCCESS")
                        .header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].action").value("LOGIN_SUCCESS"));
    }

    @Test
    @DisplayName("the dashboard reports totals, distribution and averages")
    void dashboardShape() throws Exception {
        mockMvc.perform(get("/api/v1/dashboard").header("Authorization", analystToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.transactions").isNumber())
                .andExpect(jsonPath("$.totals.accounts").isNumber())
                .andExpect(jsonPath("$.totals.openCases").isNumber())
                .andExpect(jsonPath("$.riskDistribution.LOW").isNumber())
                .andExpect(jsonPath("$.riskDistribution.MEDIUM").isNumber())
                .andExpect(jsonPath("$.riskDistribution.HIGH").isNumber())
                .andExpect(jsonPath("$.averages.riskScore").isNumber())
                .andExpect(jsonPath("$.averages.evaluationMs").isNumber());
    }

    @Test
    @DisplayName("dashboard counts reflect processed transactions")
    void dashboardCountsUpdate() throws Exception {
        long before = transactionRepository.count();
        Map<String, Object> m = new HashMap<>();
        m.put("reference", "TXN-DASH-1");
        m.put("sourceAccountNumber", "AC000001");
        m.put("destAccountNumber", "AC000002");
        m.put("amount", new BigDecimal("1500"));
        m.put("channel", "UPI");

        mockMvc.perform(post("/api/v1/transactions")
                .header("Authorization", analystToken())
                .contentType("application/json").content(json(m)));

        mockMvc.perform(get("/api/v1/dashboard").header("Authorization", analystToken()))
                .andExpect(jsonPath("$.totals.transactions").value((int) before + 1));
    }

    @Test
    @DisplayName("the health endpoint is public")
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    @DisplayName("error responses never leak a stack trace")
    void noStackTraceLeak() throws Exception {
        String body = mockMvc.perform(get("/api/v1/transactions/DOES-NOT-EXIST")
                        .header("Authorization", analystToken()))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(body)
                .doesNotContain("java.lang")
                .doesNotContain("com.securepay.service")
                .doesNotContain("at org.springframework");
    }
}

package com.securepay;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.securepay.domain.Account;
import com.securepay.domain.User;
import com.securepay.domain.enums.Role;
import com.securepay.repository.*;
import com.securepay.security.RateLimitFilter;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared setup for integration tests: full application context, real
 * migrations against H2, and a clean fixture set per test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles(resolver = com.securepay.TestProfileResolver.class)
@Transactional
public abstract class IntegrationTestBase {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected PasswordEncoder passwordEncoder;

    @Autowired protected UserRepository userRepository;
    @Autowired protected AccountRepository accountRepository;
    @Autowired protected TransactionRepository transactionRepository;
    @Autowired protected FraudCaseRepository caseRepository;
    @Autowired protected FraudRuleRepository ruleRepository;
    @Autowired protected AuditLogRepository auditLogRepository;
    @Autowired protected RateLimitFilter rateLimitFilter;

    protected Account established;
    protected Account counterparty;
    protected Account freshLowKyc;

    @BeforeEach
    void seedFixtures() {
        rateLimitFilter.reset();

        // The audit log is written with REQUIRES_NEW, so it commits and would
        // otherwise survive this test's rollback and leak into the next one.
        auditLogRepository.deleteAll();

        createUser("admin", "admin@test.io", "Admin@12345", Role.ADMIN);
        createUser("investigator", "inv@test.io", "Invest@12345", Role.INVESTIGATOR);
        createUser("analyst", "analyst@test.io", "Analyst@12345", Role.ANALYST);

        established = accountRepository.save(Account.builder()
                .accountNumber("AC000001").holderName("Established Holder")
                .openedAt(LocalDate.now().minusDays(900)).kycLevel(3)
                .balance(new BigDecimal("1000000.00"))
                .dailyLimit(new BigDecimal("500000.00")).build());

        counterparty = accountRepository.save(Account.builder()
                .accountNumber("AC000002").holderName("Counterparty Holder")
                .openedAt(LocalDate.now().minusDays(750)).kycLevel(3)
                .balance(new BigDecimal("1000000.00"))
                .dailyLimit(new BigDecimal("500000.00")).build());

        freshLowKyc = accountRepository.save(Account.builder()
                .accountNumber("MU900001").holderName("Fresh Holder")
                .openedAt(LocalDate.now().minusDays(4)).kycLevel(1)
                .balance(new BigDecimal("500000.00"))
                .dailyLimit(new BigDecimal("200000.00")).build());
    }

    private void createUser(String username, String email, String password, Role role) {
        if (userRepository.existsByUsername(username)) return;
        userRepository.save(User.builder()
                .username(username).email(email)
                .passwordHash(passwordEncoder.encode(password))
                .role(role).enabled(true).build());
    }

    /** Authenticates and returns a ready-to-use bearer header value. */
    protected String bearer(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(
                java.util.Map.of("username", username, "password", password));

        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return "Bearer " + objectMapper.readTree(response).get("accessToken").asText();
    }

    protected String adminToken() throws Exception    { return bearer("admin", "Admin@12345"); }
    protected String investigatorToken() throws Exception { return bearer("investigator", "Invest@12345"); }
    protected String analystToken() throws Exception  { return bearer("analyst", "Analyst@12345"); }

    protected String json(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }
}

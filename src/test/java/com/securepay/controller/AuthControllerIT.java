package com.securepay.controller;

import com.securepay.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Authentication and Authorization")
class AuthControllerIT extends IntegrationTestBase {

    @Test
    @DisplayName("valid credentials return an access and refresh token pair")
    void loginSucceeds() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "admin", "password", "Admin@12345"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("ADMIN"));
    }

    @Test
    @DisplayName("the password hash is never returned in any response")
    void passwordNeverLeaks() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "admin", "password", "Admin@12345"))))
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("passwordHash").doesNotContain("Admin@12345");
    }

    @Test
    @DisplayName("a wrong password is rejected")
    void wrongPasswordRejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "admin", "password", "wrong"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("an unknown user yields the same 401 as a wrong password (no enumeration)")
    void unknownUserIndistinguishable() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "ghost", "password", "whatever"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("protected endpoints reject anonymous requests")
    void anonymousRejected() throws Exception {
        mockMvc.perform(get("/api/v1/transactions"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a tampered token is rejected")
    void tamperedTokenRejected() throws Exception {
        String token = adminToken();
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a refresh token cannot be replayed as an access token")
    void refreshTokenRejectedAsAccessToken() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "admin", "password", "Admin@12345"))))
                .andReturn().getResponse().getContentAsString();

        String refresh = objectMapper.readTree(response).get("refreshToken").asText();

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + refresh))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("a refresh token exchanges for a fresh access token")
    void refreshIssuesNewAccessToken() throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "admin", "password", "Admin@12345"))))
                .andReturn().getResponse().getContentAsString();

        String refresh = objectMapper.readTree(response).get("refreshToken").asText();

        mockMvc.perform(post("/api/v1/auth/refresh").contentType("application/json")
                        .content(json(Map.of("refreshToken", refresh))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    @DisplayName("an analyst cannot provision users")
    void analystCannotRegister() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", analystToken())
                        .contentType("application/json")
                        .content(json(Map.of("username", "newbie", "email", "n@test.io",
                                "password", "Password123", "role", "ANALYST"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("an admin can provision users")
    void adminCanRegister() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("username", "newbie", "email", "n@test.io",
                                "password", "Password123", "role", "ANALYST"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("newbie"));
    }

    @Test
    @DisplayName("a duplicate username is rejected with 409")
    void duplicateUsernameRejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("username", "admin", "email", "other@test.io",
                                "password", "Password123", "role", "ANALYST"))))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("a short password fails bean validation")
    void shortPasswordRejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .header("Authorization", adminToken())
                        .contentType("application/json")
                        .content(json(Map.of("username", "shorty", "email", "s@test.io",
                                "password", "abc", "role", "ANALYST"))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("repeated failures lock the account")
    void accountLocksAfterRepeatedFailures() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                    .content(json(Map.of("username", "analyst", "password", "wrong"))));
        }
        // Even the correct password is now refused while the lock holds
        mockMvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content(json(Map.of("username", "analyst", "password", "Analyst@12345"))))
                .andExpect(status().isBadRequest());
    }
}

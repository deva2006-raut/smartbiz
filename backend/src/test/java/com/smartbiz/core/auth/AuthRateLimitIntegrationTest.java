package com.smartbiz.core.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "smartbiz.security.rate-limit.enabled=true",
        "smartbiz.security.rate-limit.login-ip-max-attempts=5",
        "smartbiz.security.rate-limit.login-ip-window-seconds=60",
        "smartbiz.security.rate-limit.login-account-max-attempts=3",
        "smartbiz.security.rate-limit.login-account-window-seconds=60",
        "smartbiz.security.rate-limit.register-ip-max-attempts=2",
        "smartbiz.security.rate-limit.register-ip-window-seconds=60"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthRateLimitIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    private String uniqueEmail(String prefix) {
        return prefix + "+" + UUID.randomUUID() + "@smartbiz.test";
    }

    private MvcResult register(String email, String ip) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/register")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Rate Limit User", "email": "%s", "password": "Password123!"}
                                """.formatted(email)))
                .andReturn();
    }

    private MvcResult login(String email, String password, String ip) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "%s"}
                                """.formatted(email, password)))
                .andReturn();
    }

    @Test
    void normalRegistrationAndRepeatedSuccessfulLoginsAreAllowed() throws Exception {
        String ip = "10.20.30.1";
        String email = uniqueEmail("ratelimit.normal");
        assertThat(register(email, ip).getResponse().getStatus()).isEqualTo(201);

        // Successful logins must not consume the failure budget.
        for (int i = 0; i < 5; i++) {
            assertThat(login(email, "Password123!", ip).getResponse().getStatus()).isEqualTo(200);
        }
    }

    @Test
    void excessiveFailedLoginsAreRateLimitedWithoutBlockingOtherAccountsOrIps() throws Exception {
        String ip = "10.20.30.2";
        String email = uniqueEmail("ratelimit.target");
        String otherEmail = uniqueEmail("ratelimit.other");
        assertThat(register(email, ip).getResponse().getStatus()).isEqualTo(201);
        assertThat(register(otherEmail, "10.20.30.9").getResponse().getStatus()).isEqualTo(201);

        for (int i = 0; i < 3; i++) {
            MvcResult failed = login(email, "WrongPassword123!", ip);
            assertThat(failed.getResponse().getStatus()).isEqualTo(401);
        }

        // A different account from the same IP can still log in.
        assertThat(login(otherEmail, "Password123!", ip).getResponse().getStatus()).isEqualTo(200);

        // The targeted account is now blocked from this IP.
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password123!"}
                                """.formatted(email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too Many Requests"))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());

        // The account failure limit does not depend on client IP, so changing IP cannot bypass it.
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr("10.20.30.3");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password123!"}
                                """.formatted(email)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));

        // A different legitimate account from another client IP is not blocked.
        assertThat(login(otherEmail, "Password123!", "10.20.30.3").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void successfulLoginResetsOnlyTheAccountFailureCounter() throws Exception {
        String ip = "10.20.30.7";
        String email = uniqueEmail("ratelimit.reset");
        assertThat(register(email, ip).getResponse().getStatus()).isEqualTo(201);

        for (int i = 0; i < 2; i++) {
            assertThat(login(email, "WrongPassword123!", ip).getResponse().getStatus()).isEqualTo(401);
        }
        assertThat(login(email, "Password123!", ip).getResponse().getStatus()).isEqualTo(200);

        // The successful login reset the account counter, so two more failures are still allowed.
        for (int i = 0; i < 2; i++) {
            assertThat(login(email, "WrongPassword123!", ip).getResponse().getStatus()).isEqualTo(401);
        }
        assertThat(login(email, "Password123!", ip).getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void excessiveRegistrationsFromOneIpAreRateLimited() throws Exception {
        String ip = "10.20.30.4";
        assertThat(register(uniqueEmail("ratelimit.reg1"), ip).getResponse().getStatus()).isEqualTo(201);
        assertThat(register(uniqueEmail("ratelimit.reg2"), ip).getResponse().getStatus()).isEqualTo(201);

        mockMvc.perform(post("/api/v1/auth/register")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Rate Limit User", "email": "%s", "password": "Password123!"}
                                """.formatted(uniqueEmail("ratelimit.reg3"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));

        // Another client IP is unaffected.
        assertThat(register(uniqueEmail("ratelimit.reg4"), "10.20.30.5").getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    void rateLimitResponseDoesNotExposeTheEmailOrPassword() throws Exception {
        String ip = "10.20.30.6";
        String email = uniqueEmail("ratelimit.secret");
        assertThat(register(email, ip).getResponse().getStatus()).isEqualTo(201);
        for (int i = 0; i < 3; i++) {
            login(email, "SensitiveWrongPassword!", ip);
        }
        MvcResult blocked = login(email, "SensitiveWrongPassword!", ip);
        assertThat(blocked.getResponse().getStatus()).isEqualTo(429);
        String body = blocked.getResponse().getContentAsString();
        assertThat(body)
                .doesNotContain(email)
                .doesNotContain("SensitiveWrongPassword!");
        JsonNode json = objectMapper.readTree(body);
        assertThat(json.get("status").asInt()).isEqualTo(429);
    }
}

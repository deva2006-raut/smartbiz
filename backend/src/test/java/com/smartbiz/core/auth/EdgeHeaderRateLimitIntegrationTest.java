package com.smartbiz.core.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "smartbiz.security.rate-limit.enabled=true",
                "smartbiz.security.rate-limit.login-ip-max-attempts=5",
                "smartbiz.security.rate-limit.login-ip-window-seconds=60",
                "smartbiz.security.rate-limit.login-account-max-attempts=3",
                "smartbiz.security.rate-limit.login-account-window-seconds=60",
                "smartbiz.security.rate-limit.register-ip-max-attempts=2",
                "smartbiz.security.rate-limit.register-ip-window-seconds=60",
                "smartbiz.security.edge-client-ip-header=X-Real-IP"
        }
)
@ActiveProfiles("test")
class EdgeHeaderRateLimitIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    private String uniqueEmail(String prefix) {
        return prefix + "+" + UUID.randomUUID() + "@smartbiz.test";
    }

    private ResponseEntity<String> postJson(String path, String body, String realIp, String forwardedFor) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (realIp != null) {
            headers.set("X-Real-IP", realIp);
        }
        if (forwardedFor != null) {
            headers.set("X-Forwarded-For", forwardedFor);
        }
        return restTemplate.postForEntity(path, new HttpEntity<>(body, headers), String.class);
    }

    private ResponseEntity<String> register(String email, String realIp, String forwardedFor) {
        return postJson("/api/v1/auth/register", """
                {"fullName": "Edge Header User", "email": "%s", "password": "Password123!"}
                """.formatted(email), realIp, forwardedFor);
    }

    private ResponseEntity<String> login(String email, String password, String realIp, String forwardedFor) {
        return postJson("/api/v1/auth/login", """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password), realIp, forwardedFor);
    }

    @Test
    void edgeRealIpSeparatesRegistrationClientsAndIgnoresSpoofedForwardedFor() {
        String clientA = "203.0.113.10";
        String clientB = "203.0.113.20";
        String sharedSpoof = "198.51.100.1";

        assertThat(register(uniqueEmail("edge.reg.a1"), clientA, sharedSpoof).getStatusCode().value()).isEqualTo(201);
        assertThat(register(uniqueEmail("edge.reg.a2"), clientA, "198.51.100.2").getStatusCode().value()).isEqualTo(201);

        // Changing X-Forwarded-For does not get client A a fresh registration bucket.
        ResponseEntity<String> blocked = register(uniqueEmail("edge.reg.a3"), clientA, "198.51.100.3");
        assertThat(blocked.getStatusCode().value()).isEqualTo(429);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();

        // Changing X-Real-IP creates a separate client bucket even with the same X-Forwarded-For.
        assertThat(register(uniqueEmail("edge.reg.b1"), clientB, sharedSpoof).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void repeatedFailedLoginsTriggerAccountLimitAcrossChangingClientHeaders() {
        String email = uniqueEmail("edge.account");
        String otherEmail = uniqueEmail("edge.other");
        assertThat(register(email, "203.0.113.30", null).getStatusCode().value()).isEqualTo(201);
        assertThat(register(otherEmail, "203.0.113.40", null).getStatusCode().value()).isEqualTo(201);

        for (int i = 0; i < 3; i++) {
            assertThat(login(email, "WrongPassword123!", "203.0.113." + (31 + i), "198.51.100." + (11 + i))
                    .getStatusCode().value()).isEqualTo(401);
        }

        ResponseEntity<String> blocked = login(email, "Password123!", "203.0.113.99", "198.51.100.99");
        assertThat(blocked.getStatusCode().value()).isEqualTo(429);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(blocked.getBody()).doesNotContain(email).doesNotContain("Password123!");

        // A legitimate user on another account and another client IP remains allowed.
        assertThat(login(otherEmail, "Password123!", "203.0.113.40", null).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void legitimatelyAuthenticatedUsersKeepWorkingNormally() {
        String email = uniqueEmail("edge.normal");
        assertThat(register(email, "203.0.113.50", null).getStatusCode().value()).isEqualTo(201);

        for (int i = 0; i < 5; i++) {
            assertThat(login(email, "Password123!", "203.0.113.50", "198.51.100.50")
                    .getStatusCode().value()).isEqualTo(200);
        }
    }

    @Test
    void perIpLoginLimitStillAppliesAcrossDifferentAccountsOnSameEdgeIp() {
        String sharedIp = "203.0.113.60";
        // Register under different client IPs so registration limits do not interfere.
        assertThat(register(uniqueEmail("edge.ip1"), "203.0.113.61", null).getStatusCode().value()).isEqualTo(201);
        assertThat(register(uniqueEmail("edge.ip2"), "203.0.113.62", null).getStatusCode().value()).isEqualTo(201);

        for (int i = 0; i < 5; i++) {
            assertThat(login(uniqueEmail("edge.fail." + i), "WrongPassword123!", sharedIp, null)
                    .getStatusCode().value()).isEqualTo(401);
        }

        ResponseEntity<String> blocked = login(uniqueEmail("edge.unknown"), "WrongPassword123!", sharedIp, "198.51.100.60");
        assertThat(blocked.getStatusCode().value()).isEqualTo(429);
        assertThat(blocked.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(login(uniqueEmail("edge.other.client"), "WrongPassword123!", "203.0.113.63", null)
                .getStatusCode().value()).isEqualTo(401);
    }
}

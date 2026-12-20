package com.smartbiz.core.auth;

import com.smartbiz.core.common.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Fixed-window rate limiter for unauthenticated auth endpoints.
 * Login failures are counted per client IP and per account. The account counter is global and does
 * not trust the client IP, so changing proxy IPs or forwarding headers cannot reset it. Successful
 * logins are not penalized and reset that account's failure count. Counter storage is delegated to
 * RateLimitStore so a shared store can replace the in-memory default.
 */
@Component
public class AuthRateLimiter {

    private static final int MAX_KEY_LENGTH = 64;

    private final RateLimitStore rateLimitStore;
    private final boolean enabled;
    private final int loginIpMaxAttempts;
    private final long loginIpWindowSeconds;
    private final int loginAccountMaxAttempts;
    private final long loginAccountWindowSeconds;
    private final int registerIpMaxAttempts;
    private final long registerIpWindowSeconds;

    public AuthRateLimiter(
            RateLimitStore rateLimitStore,
            @Value("${smartbiz.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${smartbiz.security.rate-limit.login-ip-max-attempts:30}") int loginIpMaxAttempts,
            @Value("${smartbiz.security.rate-limit.login-ip-window-seconds:300}") long loginIpWindowSeconds,
            @Value("${smartbiz.security.rate-limit.login-account-max-attempts:10}") int loginAccountMaxAttempts,
            @Value("${smartbiz.security.rate-limit.login-account-window-seconds:900}") long loginAccountWindowSeconds,
            @Value("${smartbiz.security.rate-limit.register-ip-max-attempts:20}") int registerIpMaxAttempts,
            @Value("${smartbiz.security.rate-limit.register-ip-window-seconds:3600}") long registerIpWindowSeconds
    ) {
        this.rateLimitStore = rateLimitStore;
        this.enabled = enabled;
        this.loginIpMaxAttempts = Math.max(1, loginIpMaxAttempts);
        this.loginIpWindowSeconds = Math.max(1L, loginIpWindowSeconds);
        this.loginAccountMaxAttempts = Math.max(1, loginAccountMaxAttempts);
        this.loginAccountWindowSeconds = Math.max(1L, loginAccountWindowSeconds);
        this.registerIpMaxAttempts = Math.max(1, registerIpMaxAttempts);
        this.registerIpWindowSeconds = Math.max(1L, registerIpWindowSeconds);
    }

    public void checkRegistrationAllowed(String clientIp) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        String key = "register:ip:" + normalizeIp(clientIp);
        RateLimitStore.AcquireResult result = rateLimitStore.tryAcquire(
                key,
                registerIpMaxAttempts,
                registerIpWindowSeconds * 1000L,
                now
        );
        if (!result.allowed()) {
            throw new RateLimitExceededException(
                    "Too many registration attempts. Please try again later.",
                    result.retryAfterSeconds()
            );
        }
    }

    public void checkLoginAllowed(String clientIp, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        String ip = normalizeIp(clientIp);
        String accountKey = accountKey(normalizedEmail);
        long ipRetry = rateLimitStore.retryAfterSeconds(
                "login:ip:" + ip,
                loginIpMaxAttempts,
                now
        );
        long accountRetry = rateLimitStore.retryAfterSeconds(
                accountKey,
                loginAccountMaxAttempts,
                now
        );
        long retryAfter = Math.max(ipRetry, accountRetry);
        if (retryAfter > 0) {
            throw new RateLimitExceededException(
                    "Too many login attempts. Please try again later.",
                    retryAfter
            );
        }
    }

    public void recordLoginFailure(String clientIp, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        long now = System.currentTimeMillis();
        String ip = normalizeIp(clientIp);
        rateLimitStore.increment("login:ip:" + ip, loginIpWindowSeconds * 1000L, now);
        rateLimitStore.increment(
                accountKey(normalizedEmail),
                loginAccountWindowSeconds * 1000L,
                now
        );
    }

    public void resetLoginAccount(String clientIp, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        rateLimitStore.reset(accountKey(normalizedEmail));
    }

    private String accountKey(String normalizedEmail) {
        return "login:account:" + hashEmail(normalizedEmail);
    }

    private String normalizeIp(String clientIp) {
        if (clientIp == null) {
            return "unknown";
        }
        String trimmed = clientIp.trim();
        if (trimmed.isEmpty()) {
            return "unknown";
        }
        return trimmed.length() <= MAX_KEY_LENGTH ? trimmed : trimmed.substring(0, MAX_KEY_LENGTH);
    }

    private String hashEmail(String normalizedEmail) {
        String value = normalizedEmail == null ? "" : normalizedEmail.trim().toLowerCase(Locale.ROOT);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}

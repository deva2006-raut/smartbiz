package com.smartbiz.core.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Resolves the client IP used for rate limiting.
 * The original TCP peer is used by default. X-Forwarded-For is trusted only when the direct peer
 * is inside the configured trusted-proxy CIDR list; the rightmost untrusted hop is returned.
 * For Railway public edge traffic, set edge-client-ip-header=X-Real-IP only because Railway
 * overwrites X-Real-IP on every public edge request. Never enable that mode behind a proxy that
 * preserves client-supplied X-Real-IP values. Other header names are rejected.
 */
@Component
public class ClientIpResolver {

    private static final String SUPPORTED_EDGE_HEADER = "X-Real-IP";

    private final List<CidrBlock> trustedProxies;
    private final String edgeClientIpHeader;

    public ClientIpResolver(
            @Value("${smartbiz.security.trusted-proxy-cidrs:}") String trustedProxyCidrsRaw,
            @Value("${smartbiz.security.edge-client-ip-header:}") String edgeClientIpHeaderRaw
    ) {
        this.trustedProxies = parseTrustedProxies(trustedProxyCidrsRaw);
        this.edgeClientIpHeader = parseEdgeHeader(edgeClientIpHeaderRaw);
    }

    public String resolve(HttpServletRequest request) {
        HttpServletRequest original = unwrap(request);
        String directIp = normalizeIp(original.getRemoteAddr());
        if (trustedProxies.isEmpty() || directIp == null || !isTrusted(directIp)) {
            if (edgeClientIpHeader != null) {
                String edgeIp = normalizeIp(original.getHeader(edgeClientIpHeader));
                if (edgeIp != null) {
                    return edgeIp;
                }
            }
            return directIp == null ? "unknown" : directIp;
        }
        String forwardedFor = original.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return edgeHeaderOrDirectIp(original, directIp);
        }
        String fallback = directIp;
        String[] hops = forwardedFor.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String candidate = normalizeIp(hops[i]);
            if (candidate == null) {
                continue;
            }
            if (!isTrusted(candidate)) {
                return candidate;
            }
            fallback = candidate;
        }
        return fallback;
    }

    private String edgeHeaderOrDirectIp(HttpServletRequest original, String directIp) {
        if (edgeClientIpHeader != null) {
            String edgeIp = normalizeIp(original.getHeader(edgeClientIpHeader));
            if (edgeIp != null) {
                return edgeIp;
            }
        }
        return directIp;
    }

    private String parseEdgeHeader(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String candidate = raw.trim();
        if (!SUPPORTED_EDGE_HEADER.equalsIgnoreCase(candidate)) {
            throw new IllegalArgumentException("Unsupported edge client IP header. Only X-Real-IP is supported.");
        }
        return SUPPORTED_EDGE_HEADER;
    }

    private HttpServletRequest unwrap(HttpServletRequest request) {
        HttpServletRequest current = request;
        while (current instanceof HttpServletRequestWrapper wrapper) {
            current = (HttpServletRequest) wrapper.getRequest();
        }
        return current;
    }

    private List<CidrBlock> parseTrustedProxies(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<CidrBlock> blocks = new ArrayList<>();
        for (String entry : raw.split(",")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            blocks.add(CidrBlock.parse(trimmed));
        }
        return List.copyOf(blocks);
    }

    private boolean isTrusted(String ip) {
        InetAddress address = parseAddress(ip);
        if (address == null) {
            return false;
        }
        byte[] bytes = address.getAddress();
        for (CidrBlock block : trustedProxies) {
            if (block.matches(bytes)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeIp(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.startsWith("[") && value.indexOf(']') > 1) {
            value = value.substring(1, value.indexOf(']'));
        } else if (value.indexOf(':') > 0 && value.indexOf(':') == value.lastIndexOf(':')
                && value.substring(value.indexOf(':') + 1).chars().allMatch(Character::isDigit)) {
            value = value.substring(0, value.indexOf(':'));
        }
        if (!isIpLiteral(value)) {
            return null;
        }
        InetAddress address = parseAddress(value);
        return address == null ? null : address.getHostAddress();
    }

    private boolean isIpLiteral(String value) {
        if (value.indexOf(':') >= 0) {
            return value.indexOf(':') != value.lastIndexOf(':')
                    && value.matches("[0-9a-fA-F:.]+");
        }
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (String part : parts) {
            if (part.isEmpty() || part.length() > 3 || !part.chars().allMatch(Character::isDigit)) {
                return false;
            }
            if (Integer.parseInt(part) > 255) {
                return false;
            }
        }
        return true;
    }

    private InetAddress parseAddress(String value) {
        try {
            return InetAddress.getByName(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private static final class CidrBlock {
        private final byte[] network;
        private final int prefixLength;

        private CidrBlock(byte[] network, int prefixLength) {
            this.network = network;
            this.prefixLength = prefixLength;
        }

        private static CidrBlock parse(String value) {
            String[] parts = value.split("/", -1);
            if (parts.length > 2) {
                throw new IllegalArgumentException("Invalid trusted proxy CIDR: " + value);
            }
            InetAddress address;
            try {
                address = InetAddress.getByName(parts[0].trim());
            } catch (Exception ex) {
                throw new IllegalArgumentException("Invalid trusted proxy address: " + value, ex);
            }
            byte[] bytes = address.getAddress();
            int bits = bytes.length * 8;
            int prefix = bits;
            if (parts.length == 2) {
                try {
                    prefix = Integer.parseInt(parts[1].trim());
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("Invalid trusted proxy prefix: " + value, ex);
                }
                if (prefix < 0 || prefix > bits) {
                    throw new IllegalArgumentException("Invalid trusted proxy prefix: " + value);
                }
            }
            return new CidrBlock(bytes, prefix);
        }

        private boolean matches(byte[] candidate) {
            if (candidate.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (candidate[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remainingBits);
            return (candidate[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}

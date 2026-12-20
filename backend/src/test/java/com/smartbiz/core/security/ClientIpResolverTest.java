package com.smartbiz.core.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientIpResolverTest {

    private static ClientIpResolver defaultResolver() {
        return new ClientIpResolver("", "");
    }

    private static ClientIpResolver edgeHeaderResolver() {
        return new ClientIpResolver("", "X-Real-IP");
    }

    @Test
    void directPeerIsUsedWhenNoTrustedProxyIsConfigured() {
        ClientIpResolver resolver = defaultResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.7");
        request.addHeader("X-Forwarded-For", "203.0.113.5");
        request.addHeader("X-Real-IP", "203.0.113.6");

        assertThat(resolver.resolve(request)).isEqualTo("198.51.100.7");
    }

    @Test
    void untrustedDirectPeerIgnoresForwardedHeader() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8, 127.0.0.1", "");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.0.2.10");
        request.addHeader("X-Forwarded-For", "203.0.113.5");

        assertThat(resolver.resolve(request)).isEqualTo("192.0.2.10");
    }

    @Test
    void trustedProxyUsesRightmostUntrustedForwardedAddress() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8, 127.0.0.1", "");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.1.2.3");
        request.addHeader("X-Forwarded-For", "203.0.113.9, 10.2.3.4");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.9");
    }

    @Test
    void trustedProxyUsesSingleForwardedAddress() {
        ClientIpResolver resolver = new ClientIpResolver("127.0.0.1/32", "");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.15");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.15");
    }

    @Test
    void invalidForwardedAddressFallsBackToDirectPeer() {
        ClientIpResolver resolver = new ClientIpResolver("127.0.0.1/32", "");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "not-an-ip, 203.0.113.15");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.15");

        request.removeHeader("X-Forwarded-For");
        request.addHeader("X-Forwarded-For", "not-an-ip");

        assertThat(resolver.resolve(request)).isEqualTo("127.0.0.1");
    }

    @Test
    void edgeRealIpHeaderIsUsedOnlyWhenExplicitlyConfigured() {
        ClientIpResolver resolver = edgeHeaderResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("100.64.0.10");
        request.addHeader("X-Real-IP", "203.0.113.50");
        request.addHeader("X-Forwarded-For", "198.51.100.99");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.50");
    }

    @Test
    void edgeRealIpHeaderIgnoresSpoofedForwardedForHeader() {
        ClientIpResolver resolver = edgeHeaderResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("100.64.0.10");
        request.addHeader("X-Real-IP", "203.0.113.51");
        request.addHeader("X-Forwarded-For", "198.51.100.1, 198.51.100.2");

        assertThat(resolver.resolve(request)).isEqualTo("203.0.113.51");
    }

    @Test
    void invalidEdgeRealIpHeaderFallsBackToDirectPeer() {
        ClientIpResolver resolver = edgeHeaderResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("100.64.0.10");
        request.addHeader("X-Real-IP", "not-an-ip");
        request.addHeader("X-Forwarded-For", "198.51.100.99");

        assertThat(resolver.resolve(request)).isEqualTo("100.64.0.10");
    }

    @Test
    void unsupportedEdgeHeaderConfigurationIsRejected() {
        assertThatThrownBy(() -> new ClientIpResolver("", "X-Forwarded-For"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("X-Real-IP");
    }

    @Test
    void unwrapsServletWrappersBeforeReadingPeerAndHeader() {
        ClientIpResolver resolver = defaultResolver();
        MockHttpServletRequest original = new MockHttpServletRequest();
        original.setRemoteAddr("198.51.100.8");
        original.addHeader("X-Forwarded-For", "203.0.113.5");
        HttpServletRequest wrapper = new HttpServletRequestWrapper(original) {
            @Override
            public String getRemoteAddr() {
                return "203.0.113.5";
            }
        };

        assertThat(resolver.resolve(wrapper)).isEqualTo("198.51.100.8");
    }
}

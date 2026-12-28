package com.hogar.shared.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpTest {

    private final ClientIp direct = new ClientIp(new ClientIpProperties(" "));
    private final ClientIp behindProxy = new ClientIp(new ClientIpProperties("X-Real-IP"));

    @Test
    void withoutConfiguredHeaderClientHeadersAreIgnored() {
        assertThat(direct.of(request("10.0.0.1", "203.0.113.7"))).isEqualTo("10.0.0.1");
    }

    @Test
    void behindTheProxyItsHeaderWins() {
        assertThat(behindProxy.of(request("10.0.0.1", "203.0.113.7"))).isEqualTo("203.0.113.7");
        assertThat(behindProxy.of(request("10.0.0.1", " 203.0.113.7 , 10.0.0.9"))).isEqualTo("203.0.113.7");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"localhost", "evil.example.com", "999.1.1.1", "1.2.3", "::zz", "1.2.3.4:80"})
    void anythingThatIsNotAnIpFallsBackToTheConnection(String header) {
        assertThat(behindProxy.of(request("10.0.0.1", header))).isEqualTo("10.0.0.1");
    }

    @Test
    void ipv6IsGroupedByNetwork() {
        String one = behindProxy.of(request("10.0.0.1", "2001:db8:1:2:aaaa::1"));

        assertThat(one).isEqualTo(behindProxy.of(request("10.0.0.1", "2001:DB8:1:2:bbbb::9"))).endsWith("/64");
        assertThat(one).isNotEqualTo(behindProxy.of(request("10.0.0.1", "2001:db8:1:3::1")));
        assertThat(ClientIp.normalize("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }

    private static MockHttpServletRequest request(String remote, String header) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (header != null) {
            request.addHeader("X-Real-IP", header);
        }
        return request;
    }
}

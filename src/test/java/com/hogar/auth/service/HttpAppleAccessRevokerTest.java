package com.hogar.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hogar.auth.config.AppleProperties;
import com.hogar.shared.error.ServiceUnavailableException;
import com.hogar.support.FakeApple;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;

class HttpAppleAccessRevokerTest {

    private final FakeApple apple = new FakeApple();

    @AfterEach
    void stop() {
        apple.close();
    }

    @Test
    void exchangesTheCodeAndRevokesTheRefreshToken() {
        assertThat(revoker(apple.privateKeyPem()).revoke(FakeApple.GOOD_CODE, FakeApple.CLIENT_ID, "https://web/cb"))
                .isTrue();

        assertThat(apple.revokedTokens()).containsExactly("refresco-de-apple");
        assertThat(apple.formRequests().getFirst()).containsEntry("grant_type", "authorization_code")
                .containsEntry("redirect_uri", "https://web/cb");
        assertThat(apple.formRequests().getLast()).containsEntry("token_type_hint", "refresh_token");
    }

    @Test
    void failuresAreReportedButNeverThrown() {
        HttpAppleAccessRevoker revoker = revoker(apple.privateKeyPem());

        assertThat(revoker.revoke("caducado", FakeApple.CLIENT_ID, null)).isFalse();
        assertThat(revoker.revoke(FakeApple.GOOD_CODE, "otra.app", null)).isFalse();
        assertThat(new HttpAppleAccessRevoker(props(null, null, null), Clock.systemUTC())
                .revoke(FakeApple.GOOD_CODE, FakeApple.CLIENT_ID, null)).isFalse();
        apple.close();
        assertThat(revoker.revoke(FakeApple.GOOD_CODE, FakeApple.CLIENT_ID, null)).isFalse();
        assertThat(apple.revokedTokens()).isEmpty();
    }

    @Test
    void badConfigurationFailsAtStartupWithoutLeakingTheKey() {
        assertThatThrownBy(() -> revoker("-----BEGIN PRIVATE KEY-----\\nU0VDUkVUTw==\\n-----END PRIVATE KEY-----"))
                .isInstanceOf(IllegalStateException.class).hasNoCause().hasMessageNotContaining("U0VDUkVUTw");
        assertThatThrownBy(() -> props("TEAM", null, "clave")).isInstanceOf(IllegalArgumentException.class);
        assertThat(props("TEAM", "KEY", "secreta").toString()).doesNotContain("secreta");
    }

    @Test
    void clientIdsAreCleaned() {
        assertThat(new AppleProperties(Arrays.asList(" a ", "", null), "http://x", null, null, null).clientIds())
                .containsExactly("a");
        assertThat(new AppleProperties(null, "http://x", null, null, null).clientIds()).isEmpty();
    }

    @Test
    void unreachableAppleKeysAreServiceUnavailable() {
        NimbusAppleIdTokenVerifier verifier = new NimbusAppleIdTokenVerifier(token -> {
            throw new JwtException("connect timed out");
        });

        assertThatThrownBy(() -> verifier.verify("t", "n")).isInstanceOf(ServiceUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "apple-unavailable");
    }

    private HttpAppleAccessRevoker revoker(String pem) {
        return new HttpAppleAccessRevoker(props(FakeApple.TEAM_ID, FakeApple.KEY_ID, pem), Clock.systemUTC());
    }

    private AppleProperties props(String team, String key, String pem) {
        return new AppleProperties(List.of(FakeApple.CLIENT_ID), apple.baseUrl(), team, key, pem);
    }
}

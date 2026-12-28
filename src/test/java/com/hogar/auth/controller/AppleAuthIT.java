package com.hogar.auth.controller;

import static com.hogar.auth.controller.AuthFlowIT.uniqueEmail;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.hogar.auth.dto.AuthResponse;
import com.hogar.auth.dto.RefreshTokenRequest;
import com.hogar.auth.dto.RegisterRequest;
import com.hogar.support.AbstractIntegrationTest;
import com.hogar.support.FakeApple;
import com.nimbusds.jwt.JWTClaimsSet;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Login con Apple y retirada del permiso, con el verificador real contra un {@link FakeApple} por HTTP. */
class AppleAuthIT extends AbstractIntegrationTest {

    private static final String NONCE = "nonce-aleatorio-del-cliente";
    private static final FakeApple APPLE = new FakeApple();

    @Autowired
    private JdbcTemplate jdbc;

    @DynamicPropertySource
    static void apple(DynamicPropertyRegistry registry) {
        registry.add("hogar.security.apple.base-url", APPLE::baseUrl);
        registry.add("hogar.security.apple.client-ids", () -> FakeApple.CLIENT_ID);
        registry.add("hogar.security.apple.team-id", () -> FakeApple.TEAM_ID);
        registry.add("hogar.security.apple.key-id", () -> FakeApple.KEY_ID);
        registry.add("hogar.security.apple.private-key", APPLE::privateKeyPem);
        // El límite de Apple es por IP y aquí todo sale de 127.0.0.1.
        registry.add("hogar.security.rate-limit.capacity", () -> 1000);
    }

    @Test
    void firstSignInCreatesTheAccountAndTheNextOneNeedsNoEmail() {
        String subject = subject();
        String email = uniqueEmail("apple");

        AuthResponse first = signIn(subject, "Ana García", c -> c.claim("email", email).claim("email_verified", "true"));

        assertThat(first.user().email()).isEqualTo(email);
        assertThat(first.user().displayName()).isEqualTo("Ana García");
        assertThat(first.user().emailVerified()).isTrue();
        assertThat(first.user().hasPassword()).isFalse();
        assertThat(first.user().linkedProviders()).containsExactly("APPLE");
        // Otro día Apple no manda ni nombre ni email: se entra por el sub, sin tocar el perfil.
        AuthResponse again = signIn(subject, "Otro nombre", c -> { });
        assertThat(again.user()).isEqualTo(first.user());
    }

    @Test
    void hiddenEmailWorksAndIsNotUsedAsName() {
        String relay = "x7k2" + UUID.randomUUID() + "@privaterelay.appleid.com";

        AuthResponse auth = signIn(subject(), null, c -> c.claim("email", relay).claim("email_verified", true));

        assertThat(auth.user().email()).isEqualTo(relay);
        assertThat(auth.user().displayName()).isEqualTo("Usuario");
    }

    @Test
    void linkingToAnUnverifiedAccountRemovesItsPasswordAndSessions() {
        String email = uniqueEmail("apple-vincula");
        AuthResponse registered = rest.postForEntity("/api/auth/register",
                new RegisterRequest(email, "contraseña-segura-1", "Pablo"), AuthResponse.class).getBody();

        AuthResponse linked = signIn(subject(), null, c -> c.claim("email", email).claim("email_verified", true));

        assertThat(linked.user().id()).isEqualTo(registered.user().id());
        assertThat(linked.user().hasPassword()).isFalse();
        assertThat(rest.postForEntity("/api/auth/refresh", new RefreshTokenRequest(registered.refreshToken()),
                JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void newAccountNeedsAVerifiedEmail() {
        assertProblem(login(token(subject(), c -> { }), NONCE, null), HttpStatus.UNAUTHORIZED, "apple-email-required");
        String email = uniqueEmail("sin-verificar");
        assertProblem(login(token(subject(), c -> c.claim("email", email).claim("email_verified", "false")), NONCE,
                null), HttpStatus.UNAUTHORIZED, "apple-email-required");
        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Long.class, email)).isZero();
    }

    @Test
    void forgedReplayedOrForeignTokensAreRejected() {
        String email = uniqueEmail("falso");
        Consumer<JWTClaimsSet.Builder> withEmail = c -> c.claim("email", email).claim("email_verified", true);
        String good = token(subject(), withEmail);
        FakeApple impostor = new FakeApple();

        assertInvalid(login(good, "otro-nonce", null));
        assertInvalid(login(impostor.idToken(subject(), sha256(NONCE), withEmail), NONCE, null));
        assertInvalid(login(APPLE.idToken(subject(), NONCE, withEmail), NONCE, null));
        assertInvalid(login(APPLE.idToken(subject(), null, withEmail), NONCE, null));
        assertInvalid(login(token(subject(), withEmail.andThen(c -> c.audience("otra.app"))), NONCE, null));
        assertInvalid(login(token(subject(), withEmail.andThen(c -> c.issuer("https://evil.example"))), NONCE, null));
        assertInvalid(login(token(subject(), withEmail.andThen(c -> c.expirationTime(
                Date.from(Instant.now().minusSeconds(120))))), NONCE, null));
        assertInvalid(login("no-es-un-jwt", NONCE, null));
        assertProblem(login(good, null, null), HttpStatus.BAD_REQUEST, "validation-error");
        impostor.close();
    }

    @Test
    void deletingTheAccountRevokesTheAccessInApple() {
        AuthResponse auth = signIn(subject(), "Ana", c -> c.claim("email", uniqueEmail("borra"))
                .claim("email_verified", true));
        int before = APPLE.revokedTokens().size();

        ResponseEntity<JsonNode> response = delete(auth, FakeApple.GOOD_CODE);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(APPLE.revokedTokens()).hasSize(before + 1).last().isEqualTo("refresco-de-apple");
        assertThat(isDeleted(auth)).isTrue();
    }

    @Test
    void appleRejectingTheCodeDoesNotBlockTheDeletion() {
        String subject = subject();
        String email = uniqueEmail("caducado");
        Consumer<JWTClaimsSet.Builder> claims = c -> c.claim("email", email).claim("email_verified", true);
        AuthResponse auth = signIn(subject, "Ana", claims);

        assertThat(delete(auth, "codigo-caducado").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(isDeleted(auth)).isTrue();
        // La identidad quedó libre: la misma persona puede volver a empezar con una cuenta nueva.
        assertThat(signIn(subject, "Ana", claims).user().id()).isNotEqualTo(auth.user().id());
    }

    // --- Helpers ---

    private AuthResponse signIn(String subject, String name, Consumer<JWTClaimsSet.Builder> claims) {
        ResponseEntity<AuthResponse> response = rest.postForEntity("/api/auth/apple",
                body(token(subject, claims), NONCE, name), AuthResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> login(String idToken, String nonce, String name) {
        return rest.postForEntity("/api/auth/apple", body(idToken, nonce, name), JsonNode.class);
    }

    private ResponseEntity<JsonNode> delete(AuthResponse auth, String code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(auth.accessToken());
        return rest.exchange("/api/users/me/deletion", HttpMethod.POST, new HttpEntity<>(Map.of("apple",
                Map.of("authorizationCode", code, "clientId", FakeApple.CLIENT_ID)), headers), JsonNode.class);
    }

    private boolean isDeleted(AuthResponse auth) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select deleted_at is not null from users where id = ?",
                Boolean.class, auth.user().id()));
    }

    private static Map<String, Object> body(String idToken, String nonce, String name) {
        Map<String, Object> body = new HashMap<>();
        body.put("idToken", idToken);
        body.put("nonce", nonce);
        body.put("displayName", name);
        return body;
    }

    private static String token(String subject, Consumer<JWTClaimsSet.Builder> claims) {
        return APPLE.idToken(subject, sha256(NONCE), claims);
    }

    private static String subject() {
        return "apple-" + UUID.randomUUID();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertInvalid(ResponseEntity<JsonNode> response) {
        assertProblem(response, HttpStatus.UNAUTHORIZED, "invalid-apple-token");
    }

    private static void assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().get("code").asText()).isEqualTo(code);
    }
}

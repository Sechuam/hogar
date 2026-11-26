package com.hogar.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.hogar.auth.dto.AuthResponse;
import com.hogar.auth.dto.LoginRequest;
import com.hogar.auth.dto.RefreshTokenRequest;
import com.hogar.auth.dto.RegisterRequest;
import com.hogar.shared.email.EmailMessage;
import com.hogar.support.AbstractIntegrationTest;
import com.hogar.support.RecordingEmailSender;
import com.hogar.support.TestUsers.TestUser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

/** Recuperar contraseña y verificar email de punta a punta: HTTP → BD → email → enlace. */
class AccountEmailIT extends AbstractIntegrationTest {

    private static final String PASSWORD = "contraseña-inicial-1";
    private static final String NEW_PASSWORD = "contraseña-nueva-2";

    @Autowired
    private RecordingEmailSender emails;

    @Autowired
    private JdbcTemplate jdbc;

    // ---- Recuperar contraseña ----

    @Test
    void forgotAndResetChangesThePasswordAndClosesEverySession() {
        TestUser ana = users().create("Ana");
        AuthResponse session = login(ana.email(), com.hogar.support.TestUsers.PASSWORD).getBody();

        assertThat(forgot(ana.email().toUpperCase()).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        EmailMessage email = emails.awaitNth(ana.email(), 1);
        assertThat(email.subject()).isEqualTo("Restablece tu contraseña de Hogar");
        assertThat(email.body()).contains("http://localhost:5000/reset-password?token=", "60 minutos");

        ResponseEntity<JsonNode> reset = reset(RecordingEmailSender.tokenIn(email), NEW_PASSWORD);

        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(login(ana.email(), com.hogar.support.TestUsers.PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login(ana.email(), NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<JsonNode> refresh = rest.postForEntity("/api/auth/refresh",
                new RefreshTokenRequest(session.refreshToken()), JsonNode.class);
        assertThat(refresh.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(emailVerified(ana.id())).isTrue();
    }

    @Test
    void resetLinkWorksOnlyOnce() {
        TestUser ana = users().create("Ana");
        forgot(ana.email());
        String token = RecordingEmailSender.tokenIn(emails.awaitNth(ana.email(), 1));
        reset(token, NEW_PASSWORD);

        ResponseEntity<JsonNode> again = reset(token, "otra-contraseña-3");

        assertProblem(again, HttpStatus.BAD_REQUEST, "invalid-email-token");
        assertThat(login(ana.email(), NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void askingForAnotherLinkInvalidatesThePreviousOne() {
        TestUser ana = users().create("Ana");
        forgot(ana.email());
        String first = RecordingEmailSender.tokenIn(emails.awaitNth(ana.email(), 1));
        forgot(ana.email());
        String second = RecordingEmailSender.tokenIn(emails.awaitNth(ana.email(), 2));

        assertProblem(reset(first, NEW_PASSWORD), HttpStatus.BAD_REQUEST, "invalid-email-token");
        assertThat(reset(second, NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    void unknownEmailGetsTheSameAnswerAndNoEmail() {
        String nobody = "nadie-" + UUID.randomUUID() + "@test.hogar";

        assertThat(forgot(nobody).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(emails.sentTo(nobody)).isEmpty();
    }

    @Test
    void expiredOrUnknownTokensAreRejected() {
        TestUser ana = users().create("Ana");
        forgot(ana.email());
        String token = RecordingEmailSender.tokenIn(emails.awaitNth(ana.email(), 1));
        jdbc.update("update email_tokens set created_at = now() - interval '2 hours', "
                + "expires_at = now() - interval '1 second' where user_id = ?", ana.id());

        assertProblem(reset(token, NEW_PASSWORD), HttpStatus.BAD_REQUEST, "invalid-email-token");
        assertProblem(reset("no-existe", NEW_PASSWORD), HttpStatus.BAD_REQUEST, "invalid-email-token");
    }

    @Test
    void verificationTokenIsNotAResetToken() {
        String email = uniqueEmail("cruce");
        register(email);
        String verifyToken = RecordingEmailSender.tokenIn(emails.awaitNth(email, 1));

        assertProblem(reset(verifyToken, NEW_PASSWORD), HttpStatus.BAD_REQUEST, "invalid-email-token");
    }

    @Test
    void resetValidatesThePassword() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/auth/password/reset",
                Map.of("token", "x", "newPassword", "corta"), JsonNode.class);

        assertProblem(response, HttpStatus.BAD_REQUEST, "validation-error");
        assertThat(response.getBody().get("errors").findValuesAsText("field")).containsExactly("newPassword");
    }

    @Test
    void googleOnlyAccountCanSetAPasswordThroughTheLink() {
        TestUser bea = users().create("Bea");
        jdbc.update("update users set password_hash = null where id = ?", bea.id());
        forgot(bea.email());

        reset(RecordingEmailSender.tokenIn(emails.awaitNth(bea.email(), 1)), NEW_PASSWORD);

        assertThat(login(bea.email(), NEW_PASSWORD).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void concurrentRedemptionsOfTheSameLinkSucceedOnlyOnce() throws Exception {
        TestUser ana = users().create("Ana");
        forgot(ana.email());
        String token = RecordingEmailSender.tokenIn(emails.awaitNth(ana.email(), 1));
        int threads = 6;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<HttpStatus>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String password = NEW_PASSWORD + i;
                Callable<HttpStatus> call = () -> {
                    start.await();
                    return HttpStatus.valueOf(reset(token, password).getStatusCode().value());
                };
                results.add(pool.submit(call));
            }
            start.countDown();
            List<HttpStatus> statuses = new ArrayList<>();
            for (Future<HttpStatus> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsOnlyOnce(HttpStatus.NO_CONTENT)
                    .filteredOn(s -> s != HttpStatus.NO_CONTENT).allMatch(s -> s == HttpStatus.BAD_REQUEST);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- Verificar email ----

    @Test
    void registerSendsAVerificationLinkThatVerifiesTheEmail() {
        String email = uniqueEmail("verifica");
        AuthResponse auth = register(email);
        assertThat(auth.user().emailVerified()).isFalse();

        EmailMessage message = emails.awaitNth(email, 1);
        assertThat(message.subject()).isEqualTo("Confirma tu email en Hogar");
        assertThat(message.body()).contains("http://localhost:5000/verify-email?token=", "48 horas");
        ResponseEntity<JsonNode> verify = verify(RecordingEmailSender.tokenIn(message));

        assertThat(verify.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(me(auth.accessToken()).getBody().get("emailVerified").asBoolean()).isTrue();
        assertProblem(verify(RecordingEmailSender.tokenIn(message)), HttpStatus.BAD_REQUEST, "invalid-email-token");
    }

    @Test
    void resendSendsANewLinkAndInvalidatesTheOldOne() {
        String email = uniqueEmail("reenvio");
        AuthResponse auth = register(email);
        String first = RecordingEmailSender.tokenIn(emails.awaitNth(email, 1));

        ResponseEntity<JsonNode> resend = resend(auth.accessToken());

        assertThat(resend.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String second = RecordingEmailSender.tokenIn(emails.awaitNth(email, 2));
        assertProblem(verify(first), HttpStatus.BAD_REQUEST, "invalid-email-token");
        assertThat(verify(second).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertProblem(resend(auth.accessToken()), HttpStatus.CONFLICT, "email-already-verified");
    }

    @Test
    void resendRequiresAToken() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/users/me/email-verification", null, JsonNode.class);

        assertProblem(response, HttpStatus.UNAUTHORIZED, "unauthorized");
    }

    @Test
    void resendIsRateLimitedPerUser() {
        String email = uniqueEmail("limite");
        AuthResponse auth = register(email);
        HttpStatus last = HttpStatus.ACCEPTED;
        for (int i = 0; i < 6 && last == HttpStatus.ACCEPTED; i++) {
            last = HttpStatus.valueOf(resend(auth.accessToken()).getStatusCode().value());
        }

        assertThat(last).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void verificationLinkIsUselessOnceTheUserChangedEmail() {
        String email = uniqueEmail("cambio");
        AuthResponse auth = register(email);
        String token = RecordingEmailSender.tokenIn(emails.awaitNth(email, 1));
        jdbc.update("update users set email = ? where id = ?", uniqueEmail("otro"), auth.user().id());

        assertProblem(verify(token), HttpStatus.BAD_REQUEST, "invalid-email-token");
        assertThat(emailVerified(auth.user().id())).isFalse();
    }

    // ---- Helpers ----

    private ResponseEntity<JsonNode> forgot(String email) {
        return rest.postForEntity("/api/auth/password/forgot", Map.of("email", email), JsonNode.class);
    }

    private ResponseEntity<JsonNode> reset(String token, String password) {
        return rest.postForEntity("/api/auth/password/reset", Map.of("token", token, "newPassword", password),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> verify(String token) {
        return rest.postForEntity("/api/auth/email/verify", Map.of("token", token), JsonNode.class);
    }

    private ResponseEntity<JsonNode> resend(String accessToken) {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setBearerAuth(accessToken);
        return rest.exchange("/api/users/me/email-verification", HttpMethod.POST, new HttpEntity<>(headers),
                JsonNode.class);
    }

    private ResponseEntity<AuthResponse> login(String email, String password) {
        return rest.postForEntity("/api/auth/login", new LoginRequest(email, password), AuthResponse.class);
    }

    private AuthResponse register(String email) {
        ResponseEntity<AuthResponse> response = rest.postForEntity("/api/auth/register",
                new RegisterRequest(email, PASSWORD, "Nuevo"), AuthResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> me(String accessToken) {
        var headers = new org.springframework.http.HttpHeaders();
        headers.setBearerAuth(accessToken);
        return rest.exchange("/api/users/me", HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
    }

    private boolean emailVerified(UUID userId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select email_verified from users where id = ?",
                Boolean.class, userId));
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@test.hogar";
    }

    private static void assertProblem(ResponseEntity<JsonNode> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).isEqualTo(status);
        assertThat(response.getBody().get("code").asText()).isEqualTo(code);
    }
}

package com.hogar;

import static org.assertj.core.api.Assertions.assertThat;

import com.hogar.expense.FinanceApiSupport;
import com.hogar.expense.dto.ExpenseResponse;
import com.hogar.household.domain.SplitPolicy;
import com.hogar.support.S3Mock;
import com.hogar.support.TestUsers.TestUser;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;

/** La aplicación con el perfil {@code prod}, configurada solo con las variables de docs/DEPLOY.md. */
@ActiveProfiles(profiles = "prod", inheritProfiles = false)
class ProductionProfileIT extends FinanceApiSupport {

    @DynamicPropertySource
    static void environment(DynamicPropertyRegistry registry) {
        Map.of("DB_URL", "jdbc:postgresql://lo-sustituye/testcontainers", "DB_USERNAME", "x", "DB_PASSWORD", "x",
                "JWT_SECRET", "dGVzdC1vbmx5LXNlY3JldC1ub3QtZm9yLXByb2R1Y3Rpb24tMDEyMzQ1Njc4OWFiY2Q=",
                "CLIENT_IP_HEADER", "X-Real-IP", "APP_PUBLIC_URL", "https://app.hogar.test",
                "MAIL_HOST", "localhost", "MAIL_FROM", "Hogar <no-reply@hogar.test>")
                .forEach((name, value) -> registry.add(name, () -> value));
        registry.add("S3_BUCKET", () -> S3Mock.BUCKET);
        registry.add("S3_ENDPOINT", S3Mock::endpoint);
        registry.add("S3_ACCESS_KEY", () -> "clave");
        registry.add("S3_SECRET_KEY", () -> "secreto");
        registry.add("S3_PATH_STYLE", () -> "true");
        registry.add("MANAGEMENT_PORT", () -> 0);
    }

    @Test
    void invoicesLiveInS3() {
        TestUser ana = users().create("Ana");
        UUID home = createHousehold(ana, SplitPolicy.EQUAL);
        ExpenseResponse expense = createExpense(ana, home, expense("40.00", LocalDate.now(), ana.id()));
        String path = expensePath(home, expense.id()) + "/invoice";
        byte[] pdf = "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
        LinkedMultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(pdf) {
            @Override
            public String getFilename() {
                return "luz.pdf";
            }
        });
        HttpHeaders headers = ana.bearer();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);

        assertThat(rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class).getStatusCode())
                .isEqualTo(HttpStatus.CREATED);
        assertThat(rest.exchange(path, HttpMethod.GET, new HttpEntity<>(ana.bearer()), byte[].class).getBody())
                .isEqualTo(pdf);
        assertThat(call(HttpMethod.DELETE, path, ana, null).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(get(path, ana).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void behindTheTlsProxyLinksAreHttpsAndHstsIsOn() {
        HttpHeaders headers = users().create("Ana").bearer();
        headers.set("X-Forwarded-Proto", "https");
        headers.set("X-Forwarded-Host", "api.hogar.test");

        ResponseEntity<String> created = rest.exchange("/api/households", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Piso"), headers), String.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getHeaders().getLocation().toString()).startsWith("https://api.hogar.test/api/households/");
        assertThat(created.getHeaders().getFirst("Strict-Transport-Security")).contains("max-age");
    }

    @Test
    void loginAttemptsAreCountedPerRealClientIp() {
        for (int i = 0; i < 5; i++) {
            assertThat(login("203.0.113.1")).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
        assertThat(login("203.0.113.1")).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        // Otro usuario detrás del mismo proxy no se ve afectado.
        assertThat(login("203.0.113.2")).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void apiDocsAndMetricsAreNotPublic() {
        for (String path : new String[] {"/v3/api-docs", "/swagger-ui/index.html", "/actuator/prometheus"}) {
            assertThat(rest.getForEntity(path, String.class).getStatusCode().is2xxSuccessful()).as(path).isFalse();
        }
        assertThat(rest.getForEntity("/readyz", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private HttpStatus login(String ip) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Real-IP", ip);
        return HttpStatus.valueOf(rest.exchange("/api/auth/login", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", "nadie@test.hogar", "password", "incorrecta"), headers), String.class)
                .getStatusCode().value());
    }
}

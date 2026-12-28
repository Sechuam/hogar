package com.hogar.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.hogar.auth.dto.AuthResponse;
import com.hogar.auth.dto.LoginRequest;
import com.hogar.auth.dto.RefreshTokenRequest;
import com.hogar.auth.dto.RegisterRequest;
import com.hogar.expense.FinanceApiSupport;
import com.hogar.expense.dto.ExpenseResponse;
import com.hogar.household.domain.SplitPolicy;
import com.hogar.support.TestUsers;
import com.hogar.support.TestUsers.TestUser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.LinkedMultiValueMap;

/** Borrado de cuenta de punta a punta (D-072): qué desaparece, qué se conserva y qué ven los demás. */
class AccountDeletionIT extends FinanceApiSupport {

    private static final LocalDate MARCH = LocalDate.of(2026, 3, 10);
    private static final List<String> HOUSEHOLD_TABLES = List.of("memberships", "invitations", "incomes",
            "shared_expenses", "invoices", "tasks", "settlements");

    @Autowired
    private JdbcTemplate db;

    @Test
    void sharedHouseholdKeepsItsAccountsUnderAnAnonymousName() {
        TestUser ana = users().create("Ana");
        TestUser luis = users().create("Luis");
        TestUser eva = users().create("Eva");
        UUID home = createHousehold(ana, SplitPolicy.EQUAL);
        join(ana, home, luis, eva);
        oneOffIncome(ana, home, "2000.00", MARCH);
        oneOffIncome(luis, home, "1500.00", MARCH);
        ExpenseResponse expense = createExpense(ana, home, expense("90.00", MARCH, ana.id()));
        ok(HttpMethod.POST, householdPath(home) + "/settlements", luis, Map.of("fromUserId", luis.id(),
                "toUserId", ana.id(), "amount", "10.00", "date", MARCH.toString()), HttpStatus.CREATED);
        ok(HttpMethod.POST, householdPath(home) + "/tasks", ana, Map.of("title", "Basura", "recurrence", "DAILY",
                "dueDate", MARCH.toString(), "rotation", List.of(ana.id(), luis.id())), HttpStatus.CREATED);
        Map<String, String> before = balances(luis, home);

        assertThat(delete(ana, TestUsers.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // Las cuentas de los demás no cambian ni un céntimo.
        assertThat(balances(luis, home)).isEqualTo(before).containsEntry(ana.id().toString(), "50.00");
        assertThat(shares(getExpense(luis, home, expense.id()))).containsEntry(ana.id(), "30.00");
        // Luis (el más antiguo) hereda el rol de OWNER; Ana ya no aparece como miembro.
        JsonNode members = tree(get(householdPath(home) + "/members", luis));
        assertThat(members).hasSize(2);
        assertThat(members.toString()).doesNotContain(ana.email());
        assertThat(db.queryForList("select user_id from memberships where household_id = ? and left_at is null "
                + "and role = 'OWNER'", UUID.class, home)).containsExactly(luis.id());
        // Los ingresos son datos personales: los de Ana se borran, los de Luis no.
        assertThat(db.queryForList("select user_id from incomes where household_id = ?", UUID.class, home))
                .containsExactly(luis.id());
        // La tarea sigue rotando entre quienes quedan.
        UUID task = db.queryForObject("select id from tasks where household_id = ?", UUID.class, home);
        ok(HttpMethod.POST, householdPath(home) + "/tasks/" + task + "/complete", luis, null, HttpStatus.OK);
        assertThat(db.queryForObject("select assignee_id from tasks where id = ?", UUID.class, task))
                .isEqualTo(luis.id());
    }

    @Test
    void personalDataAndEverySessionDisappearAndTheEmailCanBeUsedAgain() {
        String email = "borrame-" + UUID.randomUUID() + "@test.hogar";
        AuthResponse session = register(email);
        UUID id = session.user().id();
        TestUser user = new TestUser(id, email, "Nuevo", session.accessToken());
        db.update("insert into user_identities (id, user_id, provider, subject, email, created_at) "
                + "values (?, ?, 'GOOGLE', ?, ?, now())", UUID.randomUUID(), id, UUID.randomUUID().toString(), email);

        assertThat(delete(user, TestUsers.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        Map<String, Object> row = db.queryForMap("select * from users where id = ?", id);
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(row.get("password_hash")).isNull();
        assertThat(row.toString()).doesNotContain(email, "Nuevo");
        for (String table : List.of("user_identities", "refresh_tokens", "email_tokens")) {
            assertThat(count(table, "user_id", id)).as(table).isZero();
        }
        assertThat(rest.postForEntity("/api/auth/login", new LoginRequest(email, TestUsers.PASSWORD), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rest.postForEntity("/api/auth/refresh", new RefreshTokenRequest(session.refreshToken()),
                String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        assertThat(register(email).user().id()).isNotEqualTo(id);
    }

    @Test
    void householdWithoutOtherMembersIsDeletedWithItsFiles() throws IOException {
        TestUser ana = users().create("Ana");
        TestUser luis = users().create("Luis");
        UUID home = createHousehold(ana, SplitPolicy.EQUAL);
        join(ana, home, luis);
        oneOffIncome(ana, home, "2000.00", MARCH);
        oneOffIncome(luis, home, "1000.00", MARCH);
        ExpenseResponse expense = createExpense(ana, home, expense("40.00", MARCH, ana.id()));
        uploadInvoice(ana, home, expense.id());
        ok(HttpMethod.POST, householdPath(home) + "/settlements", luis, Map.of("fromUserId", luis.id(),
                "toUserId", ana.id(), "amount", "5.00", "date", MARCH.toString()), HttpStatus.CREATED);
        ok(HttpMethod.POST, householdPath(home) + "/tasks", ana, Map.of("title", "Basura", "recurrence", "DAILY",
                "dueDate", MARCH.toString(), "rotation", List.of(ana.id(), luis.id())), HttpStatus.CREATED);
        String key = db.queryForObject("select storage_key from invoices where household_id = ?", String.class, home);
        assertThat(storedFiles(key)).isEqualTo(1);
        ok(HttpMethod.POST, householdPath(home) + "/leave", luis, null, HttpStatus.NO_CONTENT);
        UUID other = createHousehold(luis, SplitPolicy.EQUAL);

        assertThat(delete(ana, TestUsers.PASSWORD).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        for (String table : HOUSEHOLD_TABLES) {
            assertThat(count(table, "household_id", home)).as(table).isZero();
        }
        assertThat(count("households", "id", home)).isZero();
        assertThat(storedFiles(key)).isZero();
        assertThat(get(householdPath(other), luis).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void householdAbandonedByEveryoneIsAlsoDeleted() {
        TestUser ana = users().create("Ana");
        UUID home = createHousehold(ana, SplitPolicy.EQUAL);
        createExpense(ana, home, expense("40.00", MARCH, ana.id()));
        ok(HttpMethod.POST, householdPath(home) + "/leave", ana, null, HttpStatus.NO_CONTENT);

        delete(ana, TestUsers.PASSWORD);

        assertThat(count("households", "id", home)).isZero();
    }

    @Test
    void remainingAccessTokenIsUseless() {
        TestUser ana = users().create("Ana");
        TestUser luis = users().create("Luis");
        UUID home = createHousehold(luis, SplitPolicy.EQUAL);
        String code = tree(ok(HttpMethod.POST, householdPath(home) + "/invitations", luis, Map.of(),
                HttpStatus.CREATED)).path("code").asText();
        delete(ana, TestUsers.PASSWORD);

        assertProblem(get("/api/users/me", ana), HttpStatus.UNAUTHORIZED, "unauthorized");
        assertProblem(call(HttpMethod.PATCH, "/api/users/me", ana, Map.of("displayName", "Vuelvo")),
                HttpStatus.UNAUTHORIZED, "unauthorized");
        assertProblem(call(HttpMethod.POST, "/api/households", ana, Map.of("name", "Otro")),
                HttpStatus.UNAUTHORIZED, "unauthorized");
        assertProblem(call(HttpMethod.POST, "/api/invitations/" + code + "/accept", ana, null),
                HttpStatus.UNAUTHORIZED, "unauthorized");
        assertProblem(delete(ana, TestUsers.PASSWORD), HttpStatus.UNAUTHORIZED, "unauthorized");
    }

    @Test
    void passwordIsRequiredAndAttemptsAreLimited() {
        TestUser ana = users().create("Ana");

        assertProblem(delete(ana, null), HttpStatus.UNPROCESSABLE_ENTITY, "password-required");
        for (int i = 0; i < 4; i++) {
            assertProblem(delete(ana, "incorrecta"), HttpStatus.UNPROCESSABLE_ENTITY, "invalid-password");
        }
        assertProblem(delete(ana, TestUsers.PASSWORD), HttpStatus.TOO_MANY_REQUESTS, "rate-limited");
        assertThat(get("/api/users/me", ana).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rest.postForEntity("/api/users/me/deletion", Map.of(), String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void membersDeletingTheirAccountsAtTheSameTimeLeaveNothingBehind() throws Exception {
        List<TestUser> members = List.of(users().create("Ana"), users().create("Luis"), users().create("Eva"));
        // Dos hogares en común: si se bloqueasen en distinto orden habría interbloqueo.
        UUID first = createHousehold(members.get(0), SplitPolicy.EQUAL);
        join(members.get(0), first, members.get(1), members.get(2));
        UUID second = createHousehold(members.get(2), SplitPolicy.EQUAL);
        join(members.get(2), second, members.get(1), members.get(0));
        createExpense(members.get(0), first, expense("30.00", MARCH, members.get(1).id()));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(members.size());
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (TestUser member : members) {
                results.add(pool.submit(() -> {
                    start.await();
                    return delete(member, TestUsers.PASSWORD).getStatusCode().value();
                }));
            }
            start.countDown();
            for (Future<Integer> result : results) {
                assertThat(result.get()).isEqualTo(204);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(count("households", "id", first) + count("households", "id", second)).isZero();
    }

    // --- Helpers ---

    private ResponseEntity<String> delete(TestUser user, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("password", password);
        return call(HttpMethod.POST, "/api/users/me/deletion", user, body);
    }

    private ResponseEntity<String> ok(HttpMethod method, String path, TestUser user, Object body, HttpStatus status) {
        ResponseEntity<String> response = call(method, path, user, body);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(status);
        return response;
    }

    private AuthResponse register(String email) {
        ResponseEntity<AuthResponse> response = rest.postForEntity("/api/auth/register",
                new RegisterRequest(email, TestUsers.PASSWORD, "Nuevo"), AuthResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    /** Saldo por usuario, tal como lo calcula la API. */
    private Map<String, String> balances(TestUser user, UUID household) {
        JsonNode body = tree(ok(HttpMethod.GET, householdPath(household) + "/balances", user, null, HttpStatus.OK));
        Map<String, String> result = new HashMap<>();
        for (JsonNode node : body.path("members")) {
            String userId = node.has("userId") ? node.path("userId").asText() : node.at("/user/id").asText();
            result.put(userId, node.path("balance").decimalValue().setScale(2).toPlainString());
        }
        assertThat(result).isNotEmpty();
        return result;
    }

    private long count(String table, String column, UUID id) {
        return db.queryForObject("select count(*) from " + table + " where " + column + " = ?", Long.class, id);
    }

    private void uploadInvoice(TestUser user, UUID household, UUID expense) {
        LinkedMultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource("%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public String getFilename() {
                return "luz.pdf";
            }
        });
        HttpHeaders headers = user.bearer();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<String> response = rest.exchange(expensePath(household, expense) + "/invoice",
                HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.CREATED);
    }

    private static long storedFiles(String key) throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("target/test-storage"))) {
            return files.filter(file -> file.getFileName().toString().contains(key)).count();
        }
    }
}

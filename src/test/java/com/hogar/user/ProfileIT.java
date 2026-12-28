package com.hogar.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.hogar.expense.FinanceApiSupport;
import com.hogar.household.domain.SplitPolicy;
import com.hogar.support.TestUsers.TestUser;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ProfileIT extends FinanceApiSupport {

    @Test
    void newNameIsSeenByTheOtherMembers() {
        TestUser ana = users().create("Ana");
        TestUser luis = users().create("Luis");
        UUID home = createHousehold(ana, SplitPolicy.EQUAL);
        join(ana, home, luis);

        ResponseEntity<String> updated = rename(ana, "  Ana García ");

        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(tree(updated).path("displayName").asText()).isEqualTo("Ana García");
        assertThat(tree(updated).path("email").asText()).isEqualTo(ana.email());
        assertThat(get(householdPath(home) + "/members", luis).getBody()).contains("Ana García");
    }

    @Test
    void blankOrTooLongNamesAreRejected() {
        TestUser ana = users().create("Ana");

        assertValidationError(rename(ana, "   "), "displayName");
        assertValidationError(rename(ana, "x".repeat(101)), "displayName");
        assertThat(tree(get("/api/users/me", ana)).path("displayName").asText()).isEqualTo("Ana");
    }

    private ResponseEntity<String> rename(TestUser user, String name) {
        return call(HttpMethod.PATCH, "/api/users/me", user, Map.of("displayName", name));
    }
}

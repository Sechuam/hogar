package com.hogar.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EmailTokenTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");

    @Test
    void usableUntilExpiryExclusiveAndUntilUsed() {
        EmailToken token = token(NOW.plusSeconds(60));

        assertThat(token.isNew()).isTrue();
        assertThat(token.isUsable(NOW)).isTrue();
        assertThat(token.isUsable(NOW.plusSeconds(60))).isFalse();

        token.markUsed(NOW.plusSeconds(1));
        token.markUsed(NOW.plusSeconds(2));
        assertThat(token.getUsedAt()).isEqualTo(NOW.plusSeconds(1));
        assertThat(token.isUsable(NOW)).isFalse();
    }

    @Test
    void expiryMustBeAfterCreation() {
        assertThatThrownBy(() -> token(NOW)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void exposesItsDataAndIdentity() {
        UUID user = UUID.randomUUID();
        EmailToken token = EmailToken.issue(user, EmailTokenPurpose.EMAIL_VERIFICATION, "a@b.c", "hash", NOW,
                NOW.plusSeconds(5));
        token.markNotNew();

        assertThat(token.isNew()).isFalse();
        assertThat(token.getUserId()).isEqualTo(user);
        assertThat(token.getPurpose()).isEqualTo(EmailTokenPurpose.EMAIL_VERIFICATION);
        assertThat(token.getEmail()).isEqualTo("a@b.c");
        assertThat(token.getTokenHash()).isEqualTo("hash");
        assertThat(token.getCreatedAt()).isEqualTo(NOW);
        assertThat(token.getExpiresAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(token).isEqualTo(token).isNotEqualTo(token(NOW.plusSeconds(5))).hasSameHashCodeAs(token);
        assertThat(token.toString()).contains("EMAIL_VERIFICATION").doesNotContain("hash");
    }

    private static EmailToken token(Instant expiresAt) {
        return EmailToken.issue(UUID.randomUUID(), EmailTokenPurpose.PASSWORD_RESET, "ana@example.com", "h", NOW,
                expiresAt);
    }
}

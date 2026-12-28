package com.hogar.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.hogar.support.AbstractIntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class ExpiredTokenPurgeIT extends AbstractIntegrationTest {

    @Autowired
    private ExpiredTokenPurge purge;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void deletesOnlyTokensExpiredForMoreThanADay() {
        UUID user = users().create("Ana").id();
        for (String expiry : new String[] {"- interval '25 hours'", "- interval '1 hour'", "+ interval '1 hour'"}) {
            // El revocado que aún no ha caducado se conserva: sirve para detectar su reutilización.
            jdbc.update("insert into refresh_tokens (id, user_id, family_id, token_hash, created_at, expires_at, revoked_at)"
                    + " values (?, ?, ?, ?, now() - interval '40 days', now() " + expiry + ", now() - interval '30 days')",
                    UUID.randomUUID(), user, UUID.randomUUID(), hash());
            jdbc.update("insert into email_tokens (id, user_id, purpose, email, token_hash, created_at, expires_at)"
                    + " values (?, ?, 'PASSWORD_RESET', 'a@b.c', ?, now() - interval '40 days', now() " + expiry + ")",
                    UUID.randomUUID(), user, hash());
        }

        purge.purge();

        for (String table : new String[] {"refresh_tokens", "email_tokens"}) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where user_id = ?", Long.class, user))
                    .as(table).isEqualTo(2);
        }
    }

    private static String hash() {
        return (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", "");
    }
}

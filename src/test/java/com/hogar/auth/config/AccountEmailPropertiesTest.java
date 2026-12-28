package com.hogar.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AccountEmailPropertiesTest {

    private static final Duration HOUR = Duration.ofHours(1);

    @Test
    void trailingSlashIsRemoved() {
        assertThat(new AccountEmailProperties("https://app.hogar.test/", HOUR, HOUR).publicUrl())
                .isEqualTo("https://app.hogar.test");
    }

    @Test
    void urlMustBeHttpAndTtlsPositive() {
        assertThatThrownBy(() -> new AccountEmailProperties("app.hogar.test", HOUR, HOUR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AccountEmailProperties("https://a", Duration.ZERO, HOUR))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AccountEmailProperties("https://a", HOUR, Duration.ofSeconds(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

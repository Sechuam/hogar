package com.hogar.shared.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionRequirementsTest {

    private final MockEnvironment environment = new MockEnvironment()
            .withProperty("DB_URL", "x").withProperty("DB_USERNAME", "x").withProperty("DB_PASSWORD", "x")
            .withProperty("JWT_SECRET", "x").withProperty("CLIENT_IP_HEADER", "X-Real-IP")
            .withProperty("MAIL_HOST", "x").withProperty("MAIL_FROM", "x")
            .withProperty("APP_PUBLIC_URL", "https://app.hogar.test");

    @Test
    void completeConfigurationIsAccepted() {
        assertThatCode(() -> ProductionRequirements.verify(environment)).doesNotThrowAnyException();
    }

    @Test
    void everyMissingOrBlankVariableIsListedAtOnce() {
        environment.setProperty("MAIL_FROM", " ");
        environment.setProperty("hogar.storage.type", "s3");
        environment.setProperty("S3_BUCKET", "b");

        assertThatThrownBy(() -> ProductionRequirements.verify(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_FROM, S3_ACCESS_KEY, S3_SECRET_KEY.");
    }

    @Test
    void publicUrlMustBeHttps() {
        environment.setProperty("APP_PUBLIC_URL", "http://app.hogar.test");

        assertThatThrownBy(() -> ProductionRequirements.verify(environment)).hasMessageContaining("https://");
    }
}

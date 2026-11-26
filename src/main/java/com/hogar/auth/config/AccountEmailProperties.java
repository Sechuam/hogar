package com.hogar.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Enlaces de los emails de cuenta.
 *
 * @param publicUrl               URL pública del cliente (web y enlaces universales de la app), sin barra final:
 *                                los emails enlazan a {@code <publicUrl>/reset-password?token=…} y
 *                                {@code <publicUrl>/verify-email?token=…}
 * @param passwordResetTtl        validez del enlace para restablecer la contraseña
 * @param emailVerificationTtl    validez del enlace para verificar el email
 */
@Validated
@ConfigurationProperties("hogar.account-emails")
public record AccountEmailProperties(@NotBlank String publicUrl, @NotNull Duration passwordResetTtl,
                                     @NotNull Duration emailVerificationTtl) {

    public AccountEmailProperties {
        if (publicUrl != null) {
            publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
            if (!publicUrl.startsWith("https://") && !publicUrl.startsWith("http://")) {
                throw new IllegalArgumentException("hogar.account-emails.public-url debe empezar por http(s)://");
            }
        }
        requirePositive(passwordResetTtl, "password-reset-ttl");
        requirePositive(emailVerificationTtl, "email-verification-ttl");
    }

    private static void requirePositive(Duration ttl, String name) {
        if (ttl != null && (ttl.isZero() || ttl.isNegative())) {
            throw new IllegalArgumentException("hogar.account-emails." + name + " debe ser positivo");
        }
    }
}

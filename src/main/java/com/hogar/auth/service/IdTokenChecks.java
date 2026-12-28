package com.hogar.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;

/** Comprobaciones comunes a los ID tokens de los proveedores externos (Google y Apple). */
final class IdTokenChecks {

    private static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

    private IdTokenChecks() {
    }

    /** {@code exp}/{@code nbf} (con el {@link Clock} dado), {@code iss} permitido y {@code aud} ∩ clientIds ≠ ∅. */
    static OAuth2TokenValidator<Jwt> validator(Set<String> issuers, Collection<String> clientIds, Clock clock) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator(CLOCK_SKEW);
        timestamps.setClock(clock);
        Set<String> allowedAudiences = Set.copyOf(clientIds);
        // getClaimAsString y no getIssuer(): "accounts.google.com" (sin esquema) no es una URL válida.
        // Set.of no admite contains(null): se comprueba antes.
        OAuth2TokenValidator<Jwt> issuer = jwt -> check(
                jwt.getClaimAsString("iss") != null && issuers.contains(jwt.getClaimAsString("iss")),
                "iss no es del proveedor");
        OAuth2TokenValidator<Jwt> audience = jwt -> {
            List<String> aud = jwt.getAudience();
            return check(aud != null && aud.stream().anyMatch(allowedAudiences::contains),
                    "aud no corresponde a esta aplicación");
        };
        return new DelegatingOAuth2TokenValidator<>(timestamps, issuer, audience);
    }

    /** Los dos proveedores envían {@code email_verified} como booleano o como texto. */
    static boolean isTrue(Object claim) {
        return claim instanceof Boolean b ? b : claim instanceof String s && Boolean.parseBoolean(s);
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static OAuth2TokenValidatorResult check(boolean ok, String description) {
        return ok ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
    }
}

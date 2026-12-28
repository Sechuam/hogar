package com.hogar.auth.service;

import com.hogar.shared.error.ServiceUnavailableException;
import com.hogar.shared.error.UnauthorizedException;
import java.time.Clock;
import java.util.Collection;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Verificación real de ID tokens de Google. El {@link JwtDecoder} que recibe aporta la firma
 * (JWKS de Google en producción, una clave RSA local en los tests) y debe llevar los
 * validadores de {@link #validator}.
 */
@Component
public class NimbusGoogleIdTokenVerifier implements GoogleIdTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(NimbusGoogleIdTokenVerifier.class);

    public static final String DECODER_QUALIFIER = "googleIdTokenDecoder";

    static final Set<String> GOOGLE_ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    static final String INVALID_GOOGLE_TOKEN = "invalid-google-token";

    private final JwtDecoder decoder;

    public NimbusGoogleIdTokenVerifier(@Qualifier(DECODER_QUALIFIER) JwtDecoder decoder) {
        this.decoder = decoder;
    }

    /** {@code exp}/{@code nbf} (con el {@link Clock} dado), {@code iss} de Google y {@code aud} ∩ clientIds ≠ ∅. */
    public static OAuth2TokenValidator<Jwt> validator(Collection<String> clientIds, Clock clock) {
        return IdTokenChecks.validator(GOOGLE_ISSUERS, clientIds, clock);
    }

    @Override
    public GoogleIdentity verify(String idToken) {
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (BadJwtException e) {
            // Firma, formato, iss, aud o exp no válidos. El token nunca se registra.
            throw invalidToken();
        } catch (JwtException e) {
            // No se pudo comprobar (p. ej. el JWKS de Google no responde): no es culpa del cliente.
            log.warn("No se pudo verificar el ID token de Google: {}", e.getMessage());
            throw new ServiceUnavailableException("google-unavailable",
                    "No se puede verificar el inicio de sesión con Google en este momento.");
        }
        String subject = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        if (IdTokenChecks.isBlank(subject) || IdTokenChecks.isBlank(email)) {
            throw invalidToken();
        }
        return new GoogleIdentity(subject, email, IdTokenChecks.isTrue(jwt.getClaim("email_verified")),
                jwt.getClaimAsString("name"));
    }

    private static UnauthorizedException invalidToken() {
        return new UnauthorizedException(INVALID_GOOGLE_TOKEN, "El token de Google no es válido.");
    }
}

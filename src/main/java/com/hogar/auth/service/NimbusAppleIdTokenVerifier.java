package com.hogar.auth.service;

import com.hogar.shared.error.ServiceUnavailableException;
import com.hogar.shared.error.UnauthorizedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Collection;
import java.util.Locale;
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
 * Verificación real de ID tokens de Apple. Como en Google, el {@link JwtDecoder} aporta la firma y los
 * validadores de {@link #validator}; aquí se comprueba además el {@code nonce}, que ata el token a la
 * petición del cliente: un ID token robado no sirve sin el valor original.
 */
@Component
public class NimbusAppleIdTokenVerifier implements AppleIdTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(NimbusAppleIdTokenVerifier.class);

    public static final String DECODER_QUALIFIER = "appleIdTokenDecoder";

    static final String APPLE_ISSUER = "https://appleid.apple.com";
    static final String INVALID_APPLE_TOKEN = "invalid-apple-token";
    private static final String PRIVATE_RELAY_DOMAIN = "@privaterelay.appleid.com";

    private final JwtDecoder decoder;

    public NimbusAppleIdTokenVerifier(@Qualifier(DECODER_QUALIFIER) JwtDecoder decoder) {
        this.decoder = decoder;
    }

    public static OAuth2TokenValidator<Jwt> validator(Collection<String> clientIds, Clock clock) {
        return IdTokenChecks.validator(Set.of(APPLE_ISSUER), clientIds, clock);
    }

    @Override
    public AppleIdentity verify(String idToken, String rawNonce) {
        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (BadJwtException e) {
            throw invalidToken();
        } catch (JwtException e) {
            log.warn("No se pudo verificar el ID token de Apple: {}", e.getMessage());
            throw new ServiceUnavailableException("apple-unavailable",
                    "No se puede verificar el inicio de sesión con Apple en este momento.");
        }
        String subject = jwt.getSubject();
        if (IdTokenChecks.isBlank(subject) || !nonceMatches(jwt.getClaimAsString("nonce"), rawNonce)) {
            throw invalidToken();
        }
        String email = jwt.getClaimAsString("email");
        if (IdTokenChecks.isBlank(email)) {
            return new AppleIdentity(subject, null, false, false);
        }
        boolean privateEmail = IdTokenChecks.isTrue(jwt.getClaim("is_private_email"))
                || email.toLowerCase(Locale.ROOT).endsWith(PRIVATE_RELAY_DOMAIN);
        return new AppleIdentity(subject, email, IdTokenChecks.isTrue(jwt.getClaim("email_verified")), privateEmail);
    }

    private static boolean nonceMatches(String claim, String rawNonce) {
        if (claim == null || IdTokenChecks.isBlank(rawNonce)) {
            return false;
        }
        return MessageDigest.isEqual(OpaqueTokens.sha256Hex(rawNonce).getBytes(StandardCharsets.US_ASCII),
                claim.getBytes(StandardCharsets.UTF_8));
    }

    private static UnauthorizedException invalidToken() {
        return new UnauthorizedException(INVALID_APPLE_TOKEN, "El token de Apple no es válido.");
    }
}

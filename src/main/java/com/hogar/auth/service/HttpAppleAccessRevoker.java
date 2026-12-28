package com.hogar.auth.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.hogar.auth.config.AppleProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.ECPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * API REST de Apple: {@code /auth/token} (canje del código) y {@code /auth/revoke}. El
 * {@code client_secret} es un JWT ES256 de vida corta firmado con la clave de la cuenta de desarrollador.
 */
@Component
class HttpAppleAccessRevoker implements AppleAccessRevoker {

    private static final Logger log = LoggerFactory.getLogger(HttpAppleAccessRevoker.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(5);
    private static final Duration SECRET_TTL = Duration.ofMinutes(5);

    private final AppleProperties props;
    private final Clock clock;
    /** {@code null} si no hay clave configurada. Se lee al arrancar para que una clave mal copiada falle ya. */
    private final ECPrivateKey key;
    private final RestClient http;

    HttpAppleAccessRevoker(AppleProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
        this.key = props.canRevoke() ? parse(props.privateKey()) : null;
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(TIMEOUT);
        requests.setReadTimeout(TIMEOUT);
        this.http = RestClient.builder().baseUrl(props.baseUrl()).requestFactory(requests).build();
    }

    @Override
    public boolean revoke(String authorizationCode, String clientId, String redirectUri) {
        if (key == null || !props.clientIds().contains(clientId)) {
            log.warn("Acceso de Apple sin revocar: {}", key == null ? "falta la clave de Apple" : "clientId desconocido");
            return false;
        }
        try {
            String secret = clientSecret(clientId);
            MultiValueMap<String, String> exchange = form(clientId, secret);
            exchange.add("grant_type", "authorization_code");
            exchange.add("code", authorizationCode);
            if (redirectUri != null && !redirectUri.isBlank()) {
                exchange.add("redirect_uri", redirectUri);
            }
            AppleTokens tokens = post("/auth/token", exchange).body(AppleTokens.class);
            if (tokens == null || tokens.refreshToken() == null) {
                log.warn("Acceso de Apple sin revocar: el canje no devolvió refresh token");
                return false;
            }
            MultiValueMap<String, String> revocation = form(clientId, secret);
            revocation.add("token", tokens.refreshToken());
            revocation.add("token_type_hint", "refresh_token");
            post("/auth/revoke", revocation).toBodilessEntity();
            return true;
        } catch (RuntimeException | JOSEException e) {
            // Solo el tipo: el mensaje podría arrastrar parte de la petición o de la respuesta.
            log.warn("Acceso de Apple sin revocar: {}", e.getClass().getSimpleName());
            return false;
        }
    }

    private RestClient.ResponseSpec post(String path, MultiValueMap<String, String> form) {
        return http.post().uri(path).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve();
    }

    private static MultiValueMap<String, String> form(String clientId, String secret) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("client_secret", secret);
        return form;
    }

    private String clientSecret(String clientId) throws JOSEException {
        Instant now = Instant.now(clock);
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(props.keyId()).build(),
                new JWTClaimsSet.Builder()
                        .issuer(props.teamId())
                        .subject(clientId)
                        .audience(NimbusAppleIdTokenVerifier.APPLE_ISSUER)
                        .issueTime(Date.from(now))
                        .expirationTime(Date.from(now.plus(SECRET_TTL)))
                        .build());
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private static ECPrivateKey parse(String pem) {
        String base64 = pem.replace("\\n", "").replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replaceAll("\\s", "");
        try {
            return (ECPrivateKey) KeyFactory.getInstance("EC")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Sin la causa: no debe acabar en el log ningún fragmento de la clave.
            throw new IllegalStateException("hogar.security.apple.private-key no es una clave .p8 de Apple válida");
        }
    }

    private record AppleTokens(@JsonProperty("refresh_token") String refreshToken) {
    }
}

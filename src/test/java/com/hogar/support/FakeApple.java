package com.hogar.support;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Servidor de identidad de Apple en miniatura: publica sus claves, firma ID tokens, canjea códigos y
 * registra las revocaciones. Comprueba el {@code client_secret} con la clave pública de la aplicación.
 */
public final class FakeApple implements AutoCloseable {

    public static final String CLIENT_ID = "app.hogar.test";
    public static final String TEAM_ID = "TEAM123456";
    public static final String KEY_ID = "KEY1234567";
    public static final String GOOD_CODE = "codigo-valido";

    private final HttpServer server;
    private final RSAKey signingKey;
    private final KeyPair appKey;
    private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();
    private final List<String> revoked = new CopyOnWriteArrayList<>();

    public FakeApple() {
        try {
            signingKey = new RSAKeyGenerator(2048).keyID("apple-1").generate();
            KeyPairGenerator ec = KeyPairGenerator.getInstance("EC");
            ec.initialize(new ECGenParameterSpec("secp256r1"));
            appKey = ec.generateKeyPair();
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/auth/keys", ex -> reply(ex, 200, new JWKSet(signingKey.toPublicJWK()).toString()));
        server.createContext("/auth/token", ex -> {
            Map<String, String> form = form(ex);
            if (!validSecret(form)) {
                reply(ex, 400, "{\"error\":\"invalid_client\"}");
            } else if (!GOOD_CODE.equals(form.get("code"))) {
                reply(ex, 400, "{\"error\":\"invalid_grant\"}");
            } else {
                reply(ex, 200, "{\"access_token\":\"a\",\"token_type\":\"Bearer\",\"expires_in\":3600,"
                        + "\"refresh_token\":\"refresco-de-apple\",\"id_token\":\"x\"}");
            }
        });
        server.createContext("/auth/revoke", ex -> {
            Map<String, String> form = form(ex);
            if (validSecret(form)) {
                revoked.add(form.get("token"));
            }
            reply(ex, 200, "");
        });
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** Clave de la aplicación como la da Apple (.p8), en una línea con {@code \n} literales. */
    public String privateKeyPem() {
        return "-----BEGIN PRIVATE KEY-----\\n"
                + Base64.getEncoder().encodeToString(appKey.getPrivate().getEncoded())
                + "\\n-----END PRIVATE KEY-----\\n";
    }

    /** ID token firmado por este "Apple"; {@code customizer} puede cambiar cualquier claim. */
    public String idToken(String subject, String nonceClaim, Consumer<JWTClaimsSet.Builder> customizer) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer("https://appleid.apple.com").audience(CLIENT_ID).subject(subject)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600)))
                .claim("nonce", nonceClaim);
        customizer.accept(claims);
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("apple-1").build(), claims.build());
        try {
            jwt.sign(new RSASSASigner(signingKey));
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
        return jwt.serialize();
    }

    public List<String> revokedTokens() {
        return revoked;
    }

    public List<Map<String, String>> formRequests() {
        return requests;
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private boolean validSecret(Map<String, String> form) {
        try {
            SignedJWT secret = SignedJWT.parse(form.get("client_secret"));
            JWTClaimsSet claims = secret.getJWTClaimsSet();
            return secret.verify(new ECDSAVerifier((ECPublicKey) appKey.getPublic()))
                    && KEY_ID.equals(secret.getHeader().getKeyID())
                    && TEAM_ID.equals(claims.getIssuer())
                    && CLIENT_ID.equals(claims.getSubject()) && CLIENT_ID.equals(form.get("client_id"))
                    && claims.getAudience().equals(List.of("https://appleid.apple.com"))
                    && claims.getExpirationTime().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, String> form(HttpExchange exchange) throws IOException {
        Map<String, String> form = new HashMap<>();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        for (String pair : body.split("&")) {
            String[] parts = pair.split("=", 2);
            form.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        requests.add(form);
        return form;
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (exchange) {
            exchange.getResponseBody().write(bytes);
        }
    }
}

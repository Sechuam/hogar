package com.hogar.auth.config;

import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Iniciar sesión con Apple.
 *
 * @param clientIds  identificadores aceptados como {@code aud}: el bundle ID de iOS y el Services ID de web y
 *                   Android. Vacío → login con Apple deshabilitado, sin impedir que la app arranque
 * @param baseUrl    servidor de identidad de Apple (claves públicas, canje y revocación)
 * @param teamId     Team ID de la cuenta de desarrollador; con {@code keyId} y {@code privateKey} permite
 *                   revocar el acceso al borrar la cuenta. O los tres, o ninguno
 * @param keyId      identificador de la clave de "Sign in with Apple"
 * @param privateKey contenido del fichero {@code .p8} (PEM); admite {@code \n} literales, habituales al
 *                   guardarlo en una variable de entorno
 */
@Validated
@ConfigurationProperties("hogar.security.apple")
public record AppleProperties(List<String> clientIds, @NotBlank String baseUrl, String teamId, String keyId,
                              String privateKey) {

    public AppleProperties {
        clientIds = clientIds == null ? List.of()
                : clientIds.stream().filter(id -> id != null && !id.isBlank()).map(String::trim).toList();
        long configured = Stream.of(teamId, keyId, privateKey).filter(v -> v != null && !v.isBlank()).count();
        if (configured != 0 && configured != 3) {
            throw new IllegalArgumentException(
                    "hogar.security.apple: team-id, key-id y private-key se configuran los tres o ninguno");
        }
    }

    /** Si hay clave para hablar con Apple en nombre de la aplicación. */
    public boolean canRevoke() {
        return privateKey != null && !privateKey.isBlank();
    }

    @Override
    public String toString() {
        return "AppleProperties[clientIds=" + clientIds + ", canRevoke=" + canRevoke() + "]";
    }
}

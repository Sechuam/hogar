package com.hogar.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Resultado de "Iniciar sesión con Apple" en el cliente. */
public record AppleLoginRequest(
        @Schema(description = "ID token de Apple (JWT firmado por Apple).",
                example = "eyJhbGciOiJSUzI1NiIsImtpZCI6IjEifQ.eyJpc3MiOiJodHRwczovL2FwcGxlaWQuYXBwbGUuY29tIn0.firma")
        @NotBlank @Size(max = 4096) String idToken,
        @Schema(description = "Valor aleatorio generado por el cliente, **sin** hash. A Apple se le envía su "
                + "SHA-256 en hexadecimal como `nonce`.", example = "b7f1c0a94e2d4d6f8a3b5c7d9e1f2a4b")
        @NotBlank @Size(max = 256) String nonce,
        @Schema(description = "Nombre del usuario. Apple solo se lo da al cliente la primera vez; se usa únicamente "
                + "al crear la cuenta.", example = "Ana García", nullable = true)
        @Size(max = 100) String displayName) {
}

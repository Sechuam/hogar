package com.hogar.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeleteAccountRequest(
        @Schema(description = "Contraseña actual. Obligatoria si la cuenta tiene contraseña (`hasPassword`); "
                + "se ignora en las que solo entran con un proveedor externo.",
                example = "correct-horse-battery", nullable = true)
        @Size(max = 72) String password,
        @Schema(description = "Solo en cuentas vinculadas a Apple: autorización recién obtenida, para retirar el "
                + "permiso de la aplicación en la cuenta de Apple.", nullable = true)
        @Valid AppleAuthorization apple) {

    /** El código es de un solo uso y caduca en minutos: el cliente lo pide justo antes de borrar. */
    @Schema(description = "Código de autorización de Apple.")
    public record AppleAuthorization(
            @Schema(description = "`authorizationCode` de Apple.", example = "c1a2b3c4d5e6f7.0.abcd.efgh")
            @NotBlank @Size(max = 1024) String authorizationCode,
            @Schema(description = "Identificador con el que se pidió: bundle ID (iOS) o Services ID (web, Android).",
                    example = "app.hogar.hogarApp")
            @NotBlank @Size(max = 255) String clientId,
            @Schema(description = "URI de redirección, si se obtuvo por web o Android.",
                    example = "https://hogar.example.com/apple", nullable = true)
            @Size(max = 500) String redirectUri) {

        @Override
        public String toString() {
            return "AppleAuthorization[clientId=" + clientId + "]";
        }
    }

    @Override
    public String toString() {
        return "DeleteAccountRequest[]";
    }
}

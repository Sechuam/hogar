package com.hogar.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

public record DeleteAccountRequest(
        @Schema(description = "Contraseña actual. Obligatoria si la cuenta tiene contraseña (`hasPassword`); "
                + "se ignora en las que solo entran con un proveedor externo.",
                example = "correct-horse-battery", nullable = true)
        @Size(max = 72) String password) {

    @Override
    public String toString() {
        return "DeleteAccountRequest[]";
    }
}

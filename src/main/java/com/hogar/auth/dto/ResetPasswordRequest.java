package com.hogar.auth.dto;

import com.hogar.shared.validation.MaxUtf8Bytes;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Canje del enlace de recuperación. La contraseña sigue las reglas del registro. */
public record ResetPasswordRequest(
        @Schema(description = "Token del enlace recibido por email (parámetro `token`).",
                example = "dGhpcy1pcy1hLXNhbXBsZS1yZXNldC10b2tlbi0xMjM0NTY")
        @NotBlank @Size(max = 256) String token,
        @Schema(description = "Contraseña nueva: de 8 a 72 caracteres y como mucho 72 bytes en UTF-8.",
                example = "otra-frase-mas-larga")
        @NotBlank @Size(min = 8, max = 72) @MaxUtf8Bytes(72) String newPassword) {
}

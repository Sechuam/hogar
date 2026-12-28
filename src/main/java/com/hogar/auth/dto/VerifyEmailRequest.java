package com.hogar.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record VerifyEmailRequest(
        @Schema(description = "Token del enlace recibido por email (parámetro `token`).",
                example = "dGhpcy1pcy1hLXNhbXBsZS12ZXJpZnktdG9rZW4tMTIzNDU2")
        @NotBlank @Size(max = 256) String token) {
}

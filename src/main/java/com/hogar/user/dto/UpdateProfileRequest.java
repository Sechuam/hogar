package com.hogar.user.dto;

import com.hogar.shared.validation.HasText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Schema(description = "Nombre visible para el resto de miembros.", example = "Ana García")
        @NotNull @HasText @Size(max = 100) String displayName) {
}

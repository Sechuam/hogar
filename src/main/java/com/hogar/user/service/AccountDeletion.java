package com.hogar.user.service;

import java.util.UUID;

/** Contrato público para borrar una cuenta. */
public interface AccountDeletion {

    /**
     * Borra la cuenta y los datos personales del usuario, sin vuelta atrás (D-072).
     *
     * @param rawPassword contraseña actual; obligatoria si la cuenta tiene contraseña, si no se ignora
     * @throws com.hogar.shared.error.BusinessRuleException {@code password-required} o {@code invalid-password}
     * @throws com.hogar.shared.error.UnauthorizedException {@code unauthorized} si la cuenta ya no existe
     */
    void delete(UUID userId, String rawPassword);
}

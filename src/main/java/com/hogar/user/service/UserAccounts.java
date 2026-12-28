package com.hogar.user.service;

import com.hogar.user.domain.IdentityProvider;
import com.hogar.user.dto.ExternalSignIn;
import com.hogar.user.dto.UserResponse;
import java.util.Optional;
import java.util.UUID;

/**
 * Contrato público de la feature user para gestionar cuentas (alta, credenciales, identidades
 * externas y perfil). Lo usa la feature {@code auth}, que nunca toca entidades ni repositorios
 * de {@code user}.
 */
public interface UserAccounts {

    /**
     * Alta con email y contraseña (la contraseña se guarda con BCrypt).
     *
     * @throws com.hogar.shared.error.ConflictException {@code email-already-registered}
     */
    UserResponse registerWithPassword(String email, String rawPassword, String displayName);

    /**
     * Comprueba email + contraseña. Vacío si el email no existe, el usuario no tiene contraseña
     * (solo Google) o la contraseña no coincide; en todos los casos se ejecuta un BCrypt para que
     * el tiempo de respuesta no revele si el email existe.
     */
    Optional<UserResponse> authenticate(String email, String rawPassword);

    /**
     * Entrada con una identidad externa <b>ya verificada</b> (firma, {@code aud}, {@code iss},
     * {@code exp} y {@code email_verified}). Orden de resolución: por {@code subject} vinculado →
     * por email de una cuenta existente (se vincula) → alta nueva sin contraseña.
     */
    ExternalSignIn signInWithProvider(IdentityProvider provider, String subject, String email, String displayName);

    /** Usuario que ya tiene vinculada esa identidad externa, si hay alguno. */
    Optional<UserResponse> findByIdentity(IdentityProvider provider, String subject);

    /** Perfil del usuario, si existe y no ha borrado su cuenta. */
    Optional<UserResponse> findProfile(UUID userId);

    /** Cambia el nombre visible. Vacío si el usuario no existe o ha borrado su cuenta. */
    Optional<UserResponse> changeDisplayName(UUID userId, String displayName);

    /** Perfil del usuario con ese email (sin distinguir mayúsculas), si existe. */
    Optional<UserResponse> findByEmail(String email);

    /**
     * Fija una contraseña nueva tras demostrar la posesión del email (enlace de recuperación): también
     * marca el email como verificado. Vale para cuentas que solo entraban con Google o Apple.
     *
     * @return {@code false} si el usuario ya no existe
     */
    boolean resetPassword(UUID userId, String rawPassword);

    /**
     * Marca el email como verificado si el usuario sigue teniendo {@code email}.
     *
     * @return {@code false} si el usuario no existe o su email ya es otro
     */
    boolean markEmailVerified(UUID userId, String email);
}

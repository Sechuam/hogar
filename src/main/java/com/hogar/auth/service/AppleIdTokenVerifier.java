package com.hogar.auth.service;

/** Verifica un ID token de Apple y extrae la identidad. Interfaz para sustituirla en los IT. */
public interface AppleIdTokenVerifier {

    /**
     * @param rawNonce valor aleatorio del cliente, sin hash: el token debe llevar su SHA-256 en hexadecimal
     * @throws com.hogar.shared.error.UnauthorizedException {@code invalid-apple-token}
     */
    AppleIdentity verify(String idToken, String rawNonce);

    /**
     * Datos del ID token que usa la aplicación. Apple nunca incluye el nombre.
     *
     * @param email        {@code null} si el usuario no lo compartió
     * @param privateEmail si es una dirección de "Ocultar mi correo"
     */
    record AppleIdentity(String subject, String email, boolean emailVerified, boolean privateEmail) {
    }
}

package com.hogar.auth.service;

/** Retira el permiso que el usuario dio a la aplicación en su cuenta de Apple. */
public interface AppleAccessRevoker {

    /**
     * Canjea un código de autorización reciente y revoca el acceso.
     *
     * @param clientId    identificador con el que el cliente pidió el código (bundle ID o Services ID)
     * @param redirectUri solo si el código se obtuvo por web o Android
     * @return {@code false} si no se pudo (sin clave configurada, código caducado o Apple caído); nunca lanza
     */
    boolean revoke(String authorizationCode, String clientId, String redirectUri);
}

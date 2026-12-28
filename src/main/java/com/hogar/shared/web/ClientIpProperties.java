package com.hogar.shared.web;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param header cabecera con la que el proxy de la plataforma informa de la IP real (en Railway
 *               {@code X-Real-IP}, en Fly.io {@code Fly-Client-IP}). Vacía = la IP de la conexión. Solo es
 *               segura si el proxy <b>sobrescribe</b> la que mande el cliente y no hay otra forma de llegar
 *               a la aplicación: si no, cualquiera podría inventarse su IP y saltarse el rate limiting
 */
@ConfigurationProperties("hogar.security.client-ip")
public record ClientIpProperties(String header) {

    boolean enabled() {
        return header != null && !header.isBlank();
    }
}

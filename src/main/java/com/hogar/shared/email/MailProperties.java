package com.hogar.shared.email;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración del correo saliente. No se usa {@code spring.mail.*} para que un {@code MAIL_HOST} vacío en
 * {@code .env} signifique "sin SMTP" (la autoconfiguración de Spring lo daría por configurado).
 *
 * @param from        remitente de los emails (p. ej. {@code Hogar <no-reply@tudominio.com>})
 * @param requireSmtp si es {@code true} la aplicación no arranca sin SMTP (producción)
 * @param smtp        servidor SMTP; sin {@code host} los emails solo se escriben en el log
 */
@Validated
@ConfigurationProperties("hogar.mail")
public record MailProperties(@NotBlank String from, boolean requireSmtp, @DefaultValue Smtp smtp) {

    /**
     * @param port     587 (STARTTLS) por defecto
     * @param starttls exigir STARTTLS (por defecto sí)
     */
    public record Smtp(String host, @DefaultValue("587") int port, String username, String password,
                       @DefaultValue("true") boolean starttls) {

        public boolean configured() {
            return host != null && !host.isBlank();
        }

        @Override
        public String toString() {
            return "Smtp[host=" + host + ", port=" + port + "]";
        }
    }
}

package com.hogar.shared.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Transporte de desarrollo: escribe el email en el log (con sus enlaces) en vez de enviarlo. Nunca se
 * usa en producción: {@code hogar.mail.require-smtp=true} impide arrancar sin SMTP.
 */
class LoggingEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.info("Email (no enviado, sin SMTP configurado) para {} — {}\n{}",
                message.to(), message.subject(), message.body());
    }
}

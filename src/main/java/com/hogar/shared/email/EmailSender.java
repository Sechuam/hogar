package com.hogar.shared.email;

/**
 * Transporte de emails. En producción {@link SmtpEmailSender}; sin SMTP configurado,
 * {@link LoggingEmailSender} (solo desarrollo: el perfil {@code prod} exige SMTP).
 */
public interface EmailSender {

    /** Envía el email; lanza una excepción si el transporte falla. */
    void send(EmailMessage message);
}

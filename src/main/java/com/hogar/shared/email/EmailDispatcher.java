package com.hogar.shared.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envía los {@link EmailMessage} publicados como eventos <b>después del commit</b> y en otro hilo:
 * <ul>
 *   <li>si la transacción falla no sale ningún email con un token que no llegó a guardarse;</li>
 *   <li>la latencia del SMTP no retrasa la respuesta ni revela (por tiempo) si un email tiene cuenta.</li>
 * </ul>
 * Un fallo del transporte se registra y se descarta: el usuario puede volver a pedir el email.
 */
@Component
class EmailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);

    private final EmailSender sender;

    EmailDispatcher(EmailSender sender) {
        this.sender = sender;
    }

    @Async(EmailConfig.EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void dispatch(EmailMessage message) {
        try {
            sender.send(message);
        } catch (RuntimeException e) {
            log.error("No se pudo enviar el email {}", message, e);
        }
    }
}

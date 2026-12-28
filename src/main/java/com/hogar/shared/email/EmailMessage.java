package com.hogar.shared.email;

import java.util.Objects;

/**
 * Email transaccional de texto plano. Se publica como evento de Spring ({@code ApplicationEventPublisher})
 * y {@link EmailDispatcher} lo envía cuando la transacción que lo publicó se confirma.
 *
 * @param to      destinatario (un único email)
 * @param subject asunto (texto fijo de la aplicación, nunca datos del usuario: evita inyectar cabeceras)
 * @param body    cuerpo en texto plano
 */
public record EmailMessage(String to, String subject, String body) {

    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(body, "body");
        if (subject.contains("\r") || subject.contains("\n")) {
            throw new IllegalArgumentException("subject must be a single line");
        }
    }

    @Override
    public String toString() {
        // Sin cuerpo: puede llevar enlaces con tokens de un solo uso.
        return "EmailMessage[subject=" + subject + "]";
    }
}

package com.hogar.support;

import com.hogar.shared.email.EmailMessage;
import com.hogar.shared.email.EmailSender;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Transporte de email de los IT: guarda los emails en memoria. Como los IT comparten contexto y datos,
 * se consultan por destinatario (cada test usa emails únicos). El envío es asíncrono, así que las
 * consultas esperan un poco.
 */
@Component
@Primary
@Profile("test")
public class RecordingEmailSender implements EmailSender {

    private static final Duration WAIT = Duration.ofSeconds(5);
    private static final Pattern TOKEN = Pattern.compile("[?&]token=([A-Za-z0-9_-]+)");

    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

    @Override
    public void send(EmailMessage message) {
        sent.add(message);
    }

    /** Emails enviados a {@code to}, en orden, sin esperar. */
    public List<EmailMessage> sentTo(String to) {
        return sent.stream().filter(m -> m.to().equalsIgnoreCase(to)).toList();
    }

    /** Espera a que haya al menos {@code count} emails para {@code to} y devuelve el último. */
    public EmailMessage awaitNth(String to, int count) {
        Instant deadline = Instant.now().plus(WAIT);
        while (Instant.now().isBefore(deadline)) {
            List<EmailMessage> messages = sentTo(to);
            if (messages.size() >= count) {
                return messages.get(count - 1);
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
        throw new AssertionError("No llegaron " + count + " emails para " + to + " (hay " + sentTo(to).size() + ")");
    }

    /** Token del enlace del email. */
    public static String tokenIn(EmailMessage message) {
        Matcher m = TOKEN.matcher(message.body());
        return Optional.of(m).filter(Matcher::find).map(x -> x.group(1))
                .orElseThrow(() -> new AssertionError("El email no tiene enlace con token"));
    }
}

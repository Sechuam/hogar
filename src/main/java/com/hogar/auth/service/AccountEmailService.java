package com.hogar.auth.service;

import com.hogar.auth.config.AccountEmailProperties;
import com.hogar.auth.domain.EmailToken;
import com.hogar.auth.domain.EmailTokenPurpose;
import com.hogar.auth.repository.EmailTokenRepository;
import com.hogar.shared.email.EmailMessage;
import com.hogar.shared.error.BadRequestException;
import com.hogar.shared.error.ConflictException;
import com.hogar.shared.error.UnauthorizedException;
import com.hogar.user.dto.UserResponse;
import com.hogar.user.service.UserAccounts;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Emails de cuenta con enlace de un solo uso: restablecer la contraseña y verificar el email.
 *
 * <p>Los tokens son de 256 bits y solo se guarda su SHA-256 (como los refresh tokens). Pedir un enlace
 * nuevo invalida los pendientes del mismo tipo. El email se publica como evento y sale tras el commit
 * ({@code EmailDispatcher}), así que nunca se envía un enlace que no quedó guardado.
 */
@Service
public class AccountEmailService {

    private static final Logger log = LoggerFactory.getLogger(AccountEmailService.class);

    static final String INVALID_EMAIL_TOKEN = "invalid-email-token";
    static final String EMAIL_ALREADY_VERIFIED = "email-already-verified";

    static final String RESET_SUBJECT = "Restablece tu contraseña de Hogar";
    static final String VERIFY_SUBJECT = "Confirma tu email en Hogar";

    private final EmailTokenRepository tokens;
    private final UserAccounts userAccounts;
    private final RefreshTokenService refreshTokens;
    private final ApplicationEventPublisher events;
    private final AccountEmailProperties props;
    private final Clock clock;

    public AccountEmailService(EmailTokenRepository tokens, UserAccounts userAccounts,
                               RefreshTokenService refreshTokens, ApplicationEventPublisher events,
                               AccountEmailProperties props, Clock clock) {
        this.tokens = tokens;
        this.userAccounts = userAccounts;
        this.refreshTokens = refreshTokens;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    /**
     * Envía el enlace para restablecer la contraseña si el email tiene cuenta. Si no la tiene no hace nada:
     * el endpoint responde igual en los dos casos para no revelar qué emails están registrados.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        userAccounts.findByEmail(email).ifPresent(user -> {
            String token = issue(user, EmailTokenPurpose.PASSWORD_RESET, props.passwordResetTtl());
            events.publishEvent(new EmailMessage(user.email(), RESET_SUBJECT, resetBody(user, token)));
        });
    }

    /**
     * Canjea el enlace de recuperación: fija la contraseña nueva, da el email por verificado y cierra todas
     * las sesiones abiertas (quien tuviera la contraseña antigua deja de tener acceso).
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        EmailToken token = redeem(rawToken, EmailTokenPurpose.PASSWORD_RESET);
        if (!userAccounts.resetPassword(token.getUserId(), newPassword)) {
            throw invalidToken();
        }
        refreshTokens.revokeAllForUser(token.getUserId());
    }

    /** Envía el enlace de verificación (tras el registro con contraseña). No hace nada si ya está verificado. */
    @Transactional
    public void sendVerification(UserResponse user) {
        if (user.emailVerified()) {
            return;
        }
        String token = issue(user, EmailTokenPurpose.EMAIL_VERIFICATION, props.emailVerificationTtl());
        events.publishEvent(new EmailMessage(user.email(), VERIFY_SUBJECT, verifyBody(user, token)));
    }

    /** Reenvío pedido por el usuario autenticado. */
    @Transactional
    public void resendVerification(UUID userId) {
        UserResponse user = userAccounts.findProfile(userId)
                .orElseThrow(() -> new UnauthorizedException("unauthorized", "Se requiere autenticación."));
        if (user.emailVerified()) {
            throw new ConflictException(EMAIL_ALREADY_VERIFIED, "Tu email ya está verificado.");
        }
        sendVerification(user);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        EmailToken token = redeem(rawToken, EmailTokenPurpose.EMAIL_VERIFICATION);
        if (!userAccounts.markEmailVerified(token.getUserId(), token.getEmail())) {
            throw invalidToken();
        }
    }

    private String issue(UserResponse user, EmailTokenPurpose purpose, Duration ttl) {
        Instant now = Instant.now(clock);
        tokens.invalidatePending(user.id(), purpose, now);
        String raw = OpaqueTokens.generate();
        tokens.save(EmailToken.issue(user.id(), purpose, user.email(), OpaqueTokens.sha256Hex(raw), now, now.plus(ttl)));
        log.info("Enlace {} emitido para el usuario {}", purpose, user.id());
        return raw;
    }

    /** Busca el token con bloqueo, comprueba que se puede usar y lo marca como usado (junto a los pendientes). */
    private EmailToken redeem(String rawToken, EmailTokenPurpose purpose) {
        Instant now = Instant.now(clock);
        EmailToken token = tokens.findForUpdate(OpaqueTokens.sha256Hex(rawToken), purpose)
                .filter(t -> t.isUsable(now))
                .orElseThrow(AccountEmailService::invalidToken);
        token.markUsed(now);
        tokens.invalidatePending(token.getUserId(), purpose, now);
        return token;
    }

    private String resetBody(UserResponse user, String token) {
        return """
                Hola, %s:

                Hemos recibido una petición para restablecer la contraseña de tu cuenta de Hogar.
                Abre este enlace para elegir una nueva (caduca en %s):

                %s/reset-password?token=%s

                Al cambiarla se cerrará la sesión en todos tus dispositivos.
                Si no lo has pedido tú, ignora este correo: tu contraseña no cambia.
                """.formatted(user.displayName(), human(props.passwordResetTtl()), props.publicUrl(), token);
    }

    private String verifyBody(UserResponse user, String token) {
        return """
                Hola, %s:

                Te damos la bienvenida a Hogar. Confirma que este email es tuyo abriendo este enlace
                (caduca en %s):

                %s/verify-email?token=%s

                Si no has creado tú la cuenta, ignora este correo.
                """.formatted(user.displayName(), human(props.emailVerificationTtl()), props.publicUrl(), token);
    }

    /** "60 minutos", "48 horas", "7 días". */
    static String human(Duration ttl) {
        if (ttl.toDays() >= 3 && ttl.toHours() % 24 == 0) {
            return ttl.toDays() + " días";
        }
        if (ttl.toHours() >= 2 && ttl.toMinutes() % 60 == 0) {
            return ttl.toHours() + " horas";
        }
        long minutes = Math.max(1, ttl.toMinutes());
        return minutes + (minutes == 1 ? " minuto" : " minutos");
    }

    private static BadRequestException invalidToken() {
        return new BadRequestException(INVALID_EMAIL_TOKEN,
                "El enlace no es válido, ya se ha usado o ha caducado. Pide uno nuevo.");
    }
}

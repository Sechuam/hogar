package com.hogar.user.service;

import com.hogar.shared.error.BusinessRuleException;
import com.hogar.shared.error.UnauthorizedException;
import com.hogar.user.domain.User;
import com.hogar.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borra una cuenta en una sola transacción: cada feature limpia lo suyo
 * ({@link AccountDeletionParticipant}) y al final se anonimiza el usuario.
 */
@Service
class AccountDeletionService implements AccountDeletion {

    private static final Logger log = LoggerFactory.getLogger(AccountDeletionService.class);

    static final String PASSWORD_REQUIRED = "password-required";
    static final String INVALID_PASSWORD = "invalid-password";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final List<AccountDeletionParticipant> participants;
    private final Clock clock;

    AccountDeletionService(UserRepository users, PasswordEncoder passwordEncoder,
                           List<AccountDeletionParticipant> participants, Clock clock) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.participants = participants;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void delete(UUID userId, String rawPassword) {
        requirePassword(activeUser(userId), rawPassword);
        participants.forEach(participant -> participant.onAccountDeletion(userId));
        // Se vuelve a leer: los borrados masivos de los participantes vacían el contexto de persistencia.
        activeUser(userId).anonymize(Instant.now(clock));
        log.info("Cuenta borrada y anonimizada: {}", userId);
    }

    private User activeUser(UUID userId) {
        return users.findById(userId)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new UnauthorizedException("unauthorized", "Se requiere autenticación."));
    }

    /** 422 y no 401: el access token es válido y un 401 haría que el cliente intentase renovarlo. */
    private void requirePassword(User user, String rawPassword) {
        if (!user.hasPassword()) {
            return;
        }
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new BusinessRuleException(PASSWORD_REQUIRED, "Escribe tu contraseña para borrar la cuenta.");
        }
        if (!passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
            throw new BusinessRuleException(INVALID_PASSWORD, "La contraseña no es correcta.");
        }
    }
}

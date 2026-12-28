package com.hogar.auth.service;

import com.hogar.auth.repository.EmailTokenRepository;
import com.hogar.auth.repository.RefreshTokenRepository;
import com.hogar.user.service.AccountDeletionParticipant;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Al borrar una cuenta elimina sus sesiones y los enlaces enviados por email (que guardan la dirección). */
@Service
@Order(AccountDeletionParticipant.CREDENTIALS)
class CredentialsAccountDeletion implements AccountDeletionParticipant {

    private final RefreshTokenRepository refreshTokens;
    private final EmailTokenRepository emailTokens;

    CredentialsAccountDeletion(RefreshTokenRepository refreshTokens, EmailTokenRepository emailTokens) {
        this.refreshTokens = refreshTokens;
        this.emailTokens = emailTokens;
    }

    @Override
    @Transactional
    public void onAccountDeletion(UUID userId) {
        refreshTokens.deleteAllByUserId(userId);
        emailTokens.deleteAllByUserId(userId);
    }
}

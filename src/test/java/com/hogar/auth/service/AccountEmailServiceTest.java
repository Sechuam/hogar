package com.hogar.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class AccountEmailServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-26T10:00:00Z");
    private static final UserResponse ANA =
            new UserResponse(UUID.randomUUID(), "ana@example.com", "Ana", false, true, List.of());

    private final EmailTokenRepository tokens = mock(EmailTokenRepository.class);
    private final UserAccounts userAccounts = mock(UserAccounts.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private AccountEmailService service;

    @BeforeEach
    void setUp() {
        AccountEmailProperties props = new AccountEmailProperties("https://app.hogar.test/", Duration.ofHours(1),
                Duration.ofHours(48));
        service = new AccountEmailService(tokens, userAccounts, refreshTokens, events, props,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void passwordResetStoresOnlyTheHashAndEmailsTheLink() {
        when(userAccounts.findByEmail("ana@example.com")).thenReturn(Optional.of(ANA));

        service.requestPasswordReset("ana@example.com");

        ArgumentCaptor<EmailToken> saved = ArgumentCaptor.forClass(EmailToken.class);
        verify(tokens).invalidatePending(ANA.id(), EmailTokenPurpose.PASSWORD_RESET, NOW);
        verify(tokens).save(saved.capture());
        EmailMessage email = sentEmail();
        String raw = email.body().replaceAll("(?s).*token=([A-Za-z0-9_-]+).*", "$1");
        assertThat(saved.getValue().getTokenHash()).isEqualTo(OpaqueTokens.sha256Hex(raw));
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        assertThat(email.to()).isEqualTo("ana@example.com");
        assertThat(email.body()).contains("Hola, Ana:", "https://app.hogar.test/reset-password?token=", "60 minutos");
    }

    @Test
    void passwordResetForUnknownEmailDoesNothing() {
        when(userAccounts.findByEmail(anyString())).thenReturn(Optional.empty());

        service.requestPasswordReset("nadie@example.com");

        verifyNoInteractions(tokens, events);
    }

    @Test
    void resetPasswordChangesItAndRevokesSessions() {
        EmailToken token = usable(EmailTokenPurpose.PASSWORD_RESET);
        when(tokens.findForUpdate(OpaqueTokens.sha256Hex("raw"), EmailTokenPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(token));
        when(userAccounts.resetPassword(ANA.id(), "nueva-contraseña")).thenReturn(true);

        service.resetPassword("raw", "nueva-contraseña");

        assertThat(token.getUsedAt()).isEqualTo(NOW);
        verify(tokens).invalidatePending(ANA.id(), EmailTokenPurpose.PASSWORD_RESET, NOW);
        verify(refreshTokens).revokeAllForUser(ANA.id());
    }

    @Test
    void resetPasswordOfADeletedUserIsAnInvalidToken() {
        when(tokens.findForUpdate(anyString(), eq(EmailTokenPurpose.PASSWORD_RESET)))
                .thenReturn(Optional.of(usable(EmailTokenPurpose.PASSWORD_RESET)));
        when(userAccounts.resetPassword(any(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> service.resetPassword("raw", "nueva-contraseña"))
                .isInstanceOf(BadRequestException.class).hasFieldOrPropertyWithValue("code", "invalid-email-token");
        verify(refreshTokens, never()).revokeAllForUser(any());
    }

    @Test
    void usedExpiredOrUnknownTokensAreRejected() {
        EmailToken used = usable(EmailTokenPurpose.PASSWORD_RESET);
        used.markUsed(NOW.minusSeconds(5));
        EmailToken expired = EmailToken.issue(ANA.id(), EmailTokenPurpose.PASSWORD_RESET, ANA.email(), "h",
                NOW.minus(Duration.ofHours(2)), NOW);
        when(tokens.findForUpdate(OpaqueTokens.sha256Hex("used"), EmailTokenPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(used));
        when(tokens.findForUpdate(OpaqueTokens.sha256Hex("expired"), EmailTokenPurpose.PASSWORD_RESET))
                .thenReturn(Optional.of(expired));

        for (String raw : List.of("used", "expired", "unknown")) {
            assertThatThrownBy(() -> service.resetPassword(raw, "nueva-contraseña"))
                    .as(raw).isInstanceOf(BadRequestException.class);
        }
        verifyNoInteractions(userAccounts, refreshTokens);
    }

    @Test
    void verificationIsSentOnlyToUnverifiedUsers() {
        service.sendVerification(ANA);
        service.sendVerification(verified(ANA));

        EmailMessage email = sentEmail();
        assertThat(email.subject()).isEqualTo("Confirma tu email en Hogar");
        assertThat(email.body()).contains("https://app.hogar.test/verify-email?token=", "48 horas");
        verify(tokens).invalidatePending(ANA.id(), EmailTokenPurpose.EMAIL_VERIFICATION, NOW);
    }

    @Test
    void resendRejectsVerifiedOrMissingUsers() {
        when(userAccounts.findProfile(ANA.id())).thenReturn(Optional.of(verified(ANA)));
        UUID ghost = UUID.randomUUID();
        when(userAccounts.findProfile(ghost)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resendVerification(ANA.id())).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.resendVerification(ghost)).isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(events);
    }

    @Test
    void resendSendsTheEmailForUnverifiedUsers() {
        when(userAccounts.findProfile(ANA.id())).thenReturn(Optional.of(ANA));

        service.resendVerification(ANA.id());

        assertThat(sentEmail().to()).isEqualTo(ANA.email());
    }

    @Test
    void verifyEmailChecksTheEmailStillMatches() {
        when(tokens.findForUpdate(OpaqueTokens.sha256Hex("ok"), EmailTokenPurpose.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(usable(EmailTokenPurpose.EMAIL_VERIFICATION)));
        when(tokens.findForUpdate(OpaqueTokens.sha256Hex("changed"), EmailTokenPurpose.EMAIL_VERIFICATION))
                .thenReturn(Optional.of(usable(EmailTokenPurpose.EMAIL_VERIFICATION)));
        when(userAccounts.markEmailVerified(ANA.id(), ANA.email())).thenReturn(true, false);

        service.verifyEmail("ok");

        assertThatThrownBy(() -> service.verifyEmail("changed")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void humanDurations() {
        assertThat(AccountEmailService.human(Duration.ofHours(1))).isEqualTo("60 minutos");
        assertThat(AccountEmailService.human(Duration.ofMinutes(1))).isEqualTo("1 minuto");
        assertThat(AccountEmailService.human(Duration.ofSeconds(10))).isEqualTo("1 minuto");
        assertThat(AccountEmailService.human(Duration.ofHours(48))).isEqualTo("48 horas");
        assertThat(AccountEmailService.human(Duration.ofDays(7))).isEqualTo("7 días");
        assertThat(AccountEmailService.human(Duration.ofMinutes(90))).isEqualTo("90 minutos");
    }

    private EmailMessage sentEmail() {
        ArgumentCaptor<EmailMessage> email = ArgumentCaptor.forClass(EmailMessage.class);
        verify(events).publishEvent(email.capture());
        return email.getValue();
    }

    private static EmailToken usable(EmailTokenPurpose purpose) {
        return EmailToken.issue(ANA.id(), purpose, ANA.email(), "hash", NOW.minusSeconds(60), NOW.plusSeconds(60));
    }

    private static UserResponse verified(UserResponse user) {
        return new UserResponse(user.id(), user.email(), user.displayName(), true, user.hasPassword(),
                user.linkedProviders());
    }
}

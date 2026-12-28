package com.hogar.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.hogar.shared.error.BusinessRuleException;
import com.hogar.shared.error.UnauthorizedException;
import com.hogar.user.domain.IdentityProvider;
import com.hogar.user.domain.User;
import com.hogar.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AccountDeletionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AccountDeletionParticipant first = mock(AccountDeletionParticipant.class);
    private final AccountDeletionParticipant second = mock(AccountDeletionParticipant.class);
    private final AccountDeletionService service = new AccountDeletionService(users, passwordEncoder,
            List.of(first, second), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void runsParticipantsInOrderAndAnonymizes() {
        User ana = given(User.registerWithPassword("ana@example.com", "Ana", "hash", NOW.minusSeconds(60)));
        when(passwordEncoder.matches("secreta-123", "hash")).thenReturn(true);

        service.delete(ana.getId(), "secreta-123");

        InOrder order = inOrder(first, second);
        order.verify(first).onAccountDeletion(ana.getId());
        order.verify(second).onAccountDeletion(ana.getId());
        assertThat(ana.isDeleted()).isTrue();
        assertThat(ana.getDeletedAt()).isEqualTo(NOW);
        assertThat(ana.getDisplayName()).isEqualTo("Usuario eliminado");
        // El email sustituto no se puede deducir del ID, que conocen los compañeros de hogar.
        assertThat(ana.getEmail()).endsWith("@deleted.invalid").doesNotContain("ana", ana.getId().toString());
    }

    @Test
    void wrongOrMissingPasswordChangesNothing() {
        User ana = given(User.registerWithPassword("ana@example.com", "Ana", "hash", NOW));

        for (String missing : new String[] {null, "", "  "}) {
            assertThatThrownBy(() -> service.delete(ana.getId(), missing))
                    .isInstanceOf(BusinessRuleException.class).hasFieldOrPropertyWithValue("code", "password-required");
        }
        assertThatThrownBy(() -> service.delete(ana.getId(), "otra"))
                .isInstanceOf(BusinessRuleException.class).hasFieldOrPropertyWithValue("code", "invalid-password");
        verify(first, never()).onAccountDeletion(any());
        assertThat(ana.isDeleted()).isFalse();
    }

    @Test
    void externalAccountNeedsNoPasswordAndLosesItsIdentities() {
        User bea = User.registerExternal("bea@example.com", "Bea", NOW);
        bea.linkIdentity(IdentityProvider.GOOGLE, "sub", "bea@example.com", NOW);
        given(bea);

        service.delete(bea.getId(), null);

        assertThat(bea.isDeleted()).isTrue();
        assertThat(bea.getIdentities()).isEmpty();
        assertThat(bea.isEmailVerified()).isFalse();
    }

    @Test
    void missingOrAlreadyDeletedAccountIsUnauthorized() {
        User gone = User.registerExternal("ida@example.com", "Ida", NOW);
        gone.anonymize(NOW);
        String email = gone.getEmail();
        gone.anonymize(NOW.plusSeconds(5));
        given(gone);

        assertThat(gone.getEmail()).isEqualTo(email);
        assertThat(gone.getDeletedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.delete(gone.getId(), null)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> service.delete(UUID.randomUUID(), null)).isInstanceOf(UnauthorizedException.class);
    }

    private User given(User user) {
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }
}

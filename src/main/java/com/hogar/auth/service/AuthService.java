package com.hogar.auth.service;

import com.hogar.auth.dto.AppleLoginRequest;
import com.hogar.auth.dto.AuthResponse;
import com.hogar.auth.dto.GoogleLoginRequest;
import com.hogar.auth.dto.LoginRequest;
import com.hogar.auth.dto.RefreshTokenRequest;
import com.hogar.auth.dto.RegisterRequest;
import com.hogar.auth.service.AppleIdTokenVerifier.AppleIdentity;
import com.hogar.auth.service.GoogleIdTokenVerifier.GoogleIdentity;
import com.hogar.shared.error.UnauthorizedException;
import com.hogar.user.domain.IdentityProvider;
import com.hogar.user.dto.ExternalSignIn;
import com.hogar.user.dto.UserResponse;
import com.hogar.user.service.UserAccounts;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de autenticación. Delega las cuentas en {@link UserAccounts} (feature user) y
 * emite el par access token + refresh token.
 */
@Service
public class AuthService {

    static final String INVALID_CREDENTIALS = "invalid-credentials";
    static final String GOOGLE_EMAIL_NOT_VERIFIED = "google-email-not-verified";
    static final String APPLE_EMAIL_REQUIRED = "apple-email-required";
    /** Nombre de quien entra con Apple sin compartir ni el nombre ni su email real. */
    static final String ANONYMOUS_DISPLAY_NAME = "Usuario";
    static final int MAX_DISPLAY_NAME = 100;

    private final UserAccounts userAccounts;
    private final GoogleIdTokenVerifier googleVerifier;
    private final AppleIdTokenVerifier appleVerifier;
    private final AccessTokenIssuer accessTokens;
    private final RefreshTokenService refreshTokens;
    private final AccountEmailService accountEmails;

    public AuthService(UserAccounts userAccounts, GoogleIdTokenVerifier googleVerifier,
                       AppleIdTokenVerifier appleVerifier, AccessTokenIssuer accessTokens, RefreshTokenService refreshTokens,
                       AccountEmailService accountEmails) {
        this.userAccounts = userAccounts;
        this.googleVerifier = googleVerifier;
        this.appleVerifier = appleVerifier;
        this.accessTokens = accessTokens;
        this.refreshTokens = refreshTokens;
        this.accountEmails = accountEmails;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        UserResponse user = userAccounts.registerWithPassword(request.email(), request.password(), request.displayName());
        accountEmails.sendVerification(user);
        return startSession(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        UserResponse user = userAccounts.authenticate(request.email(), request.password())
                .orElseThrow(() -> new UnauthorizedException(INVALID_CREDENTIALS, "Email o contraseña incorrectos."));
        return startSession(user);
    }

    /**
     * Sin transacción propia a propósito: la verificación puede descargar el JWKS de Google y no
     * debe retener una conexión a BD mientras tanto. La vinculación y la emisión del refresh
     * token van cada una en su transacción.
     */
    public AuthResponse google(GoogleLoginRequest request) {
        GoogleIdentity identity = googleVerifier.verify(request.idToken());
        if (!identity.emailVerified()) {
            throw new UnauthorizedException(GOOGLE_EMAIL_NOT_VERIFIED,
                    "La cuenta de Google no tiene el email verificado.");
        }
        ExternalSignIn signIn = userAccounts.signInWithProvider(IdentityProvider.GOOGLE, 
                identity.subject(), identity.email(), displayNameFor(identity));
        return startExternalSession(signIn);
    }

    /**
     * Sin transacción propia por lo mismo que {@link #google}. Primero se busca la identidad ya vinculada:
     * Apple puede no incluir el email, y para volver a entrar no hace falta. El email solo es
     * imprescindible para crear la cuenta o vincularla a una existente.
     */
    public AuthResponse apple(AppleLoginRequest request) {
        AppleIdentity identity = appleVerifier.verify(request.idToken(), request.nonce());
        Optional<UserResponse> linked = userAccounts.findByIdentity(IdentityProvider.APPLE, identity.subject());
        if (linked.isPresent()) {
            return startSession(linked.get());
        }
        if (identity.email() == null || !identity.emailVerified()) {
            throw new UnauthorizedException(APPLE_EMAIL_REQUIRED,
                    "Apple no ha compartido un email verificado, necesario para crear la cuenta.");
        }
        return startExternalSession(userAccounts.signInWithProvider(IdentityProvider.APPLE, identity.subject(),
                identity.email(), displayNameFor(identity, request.displayName())));
    }

    /** Ver {@link RefreshTokenService#rotate}: la revocación por reutilización se confirma pese al 401. */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(RefreshTokenRequest request) {
        RefreshTokenService.Rotation rotation = refreshTokens.rotate(request.refreshToken());
        UserResponse user = userAccounts.findProfile(rotation.userId())
                .orElseThrow(() -> new UnauthorizedException(RefreshTokenService.INVALID_REFRESH_TOKEN,
                        "El refresh token no es válido."));
        return respond(user, rotation.refreshToken());
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        refreshTokens.revokeFamilyOf(request.refreshToken());
    }

    private AuthResponse startExternalSession(ExternalSignIn signIn) {
        if (signIn.credentialsReset()) {
            refreshTokens.revokeAllForUser(signIn.user().id());
        }
        return startSession(signIn.user());
    }

    private AuthResponse startSession(UserResponse user) {
        return respond(user, refreshTokens.issue(user.id()));
    }

    private AuthResponse respond(UserResponse user, String refreshToken) {
        AccessTokenIssuer.AccessToken access = accessTokens.issue(user.id());
        return AuthResponse.bearer(access.value(), access.expiresIn(), refreshToken, user);
    }

    /** {@code name} de Google, o la parte local del email si no viene; recortado al máximo de la columna. */
    static String displayNameFor(GoogleIdentity identity) {
        return displayName(identity.name(), identity.email());
    }

    /** Como en Google, pero la parte local de un email privado de Apple es aleatoria: no sirve de nombre. */
    static String displayNameFor(AppleIdentity identity, String clientName) {
        boolean noName = clientName == null || clientName.isBlank();
        return noName && identity.privateEmail() ? ANONYMOUS_DISPLAY_NAME : displayName(clientName, identity.email());
    }

    private static String displayName(String name, String email) {
        if (name == null || name.isBlank()) {
            int at = email.indexOf('@');
            name = at > 0 ? email.substring(0, at) : email;
        }
        name = name.strip();
        return name.length() > MAX_DISPLAY_NAME ? name.substring(0, MAX_DISPLAY_NAME) : name;
    }
}

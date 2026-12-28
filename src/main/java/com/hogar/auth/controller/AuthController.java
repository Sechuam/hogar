package com.hogar.auth.controller;

import com.hogar.auth.dto.AppleLoginRequest;
import com.hogar.auth.dto.AuthResponse;
import com.hogar.auth.dto.ForgotPasswordRequest;
import com.hogar.auth.dto.GoogleLoginRequest;
import com.hogar.auth.dto.LoginRequest;
import com.hogar.auth.dto.RefreshTokenRequest;
import com.hogar.auth.dto.RegisterRequest;
import com.hogar.auth.dto.ResetPasswordRequest;
import com.hogar.auth.dto.VerifyEmailRequest;
import com.hogar.auth.service.AccountEmailService;
import com.hogar.auth.service.AuthRateLimiter;
import com.hogar.auth.service.AuthService;
import com.hogar.shared.config.ApiDoc;
import com.hogar.shared.web.ClientIp;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints públicos de autenticación. El rate limiting usa la IP que da
 * {@link ClientIp}: la de la conexión, o la que informe el proxy de la plataforma si está configurado.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = ApiDoc.TAG_AUTH)
@SecurityRequirements
@ApiResponse(responseCode = "400", description = ApiDoc.VALIDATION_ERROR + ApiDoc.NL + ApiDoc.MALFORMED_BODY)
class AuthController {

    private static final String RETRY_AFTER = "Retry-After";
    private static final String RETRY_AFTER_DOC = "Segundos que hay que esperar antes de reintentar.";

    private static final String INVALID_EMAIL_TOKEN_DOC =
            "`invalid-email-token`: el enlace no existe, ya se usó, se pidió otro después o ha caducado.";

    private static final URI ME = URI.create("/api/users/me");

    private final AuthService authService;
    private final AccountEmailService accountEmails;
    private final AuthRateLimiter rateLimiter;
    private final ClientIp clientIp;

    AuthController(AuthService authService, AccountEmailService accountEmails, AuthRateLimiter rateLimiter,
                   ClientIp clientIp) {
        this.authService = authService;
        this.accountEmails = accountEmails;
        this.rateLimiter = rateLimiter;
        this.clientIp = clientIp;
    }

    @Operation(summary = "Registrar una cuenta con email y contraseña",
            description = "Crea el usuario (email guardado en minúsculas) y abre sesión: devuelve access y "
                    + "refresh token. La contraseña tiene entre 8 y 72 caracteres "
                    + "y como mucho 72 bytes en UTF-8 (límite de BCrypt). "
                    + "Envía un email con el enlace para verificar la dirección (la cuenta funciona sin verificar). "
                    + "Rate limiting por IP + email y por IP.")
    @ApiResponse(responseCode = "201", description = "Cuenta creada y sesión abierta.",
            headers = @Header(name = "Location", description = "`/api/users/me`", schema = @Schema(type = "string")))
    @ApiResponse(responseCode = "409", description = "`email-already-registered`: ya existe una cuenta con ese email.")
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        rateLimiter.checkRegister(clientIp.of(http), request.email());
        return ResponseEntity.created(ME).body(authService.register(request));
    }

    @Operation(summary = "Iniciar sesión con email y contraseña",
            description = "Devuelve un par de tokens nuevo. El mismo error si el email no existe, la contraseña "
                    + "no coincide o la cuenta solo entra con Google (no se revela qué cuentas existen).")
    @ApiResponse(responseCode = "200", description = "Sesión abierta.")
    @ApiResponse(responseCode = "401", description = "`invalid-credentials`: email o contraseña incorrectos.")
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @PostMapping("/login")
    AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        rateLimiter.checkLogin(clientIp.of(http), request.email());
        return authService.login(request);
    }

    @Operation(summary = "Iniciar sesión con Google",
            description = "Valida el ID token de Google Sign-In (firma con las claves públicas de Google, emisor, "
                    + "audiencia y caducidad). Si el `sub` de Google ya está vinculado entra en esa cuenta; si no, "
                    + "un email verificado igual al de una cuenta existente se vincula a ella; si no existe, se crea "
                    + "un usuario sin contraseña. Al vincular una cuenta cuyo email no estaba verificado se elimina "
                    + "su contraseña y se cierran sus sesiones (D-021). Rate limiting por IP.")
    @ApiResponse(responseCode = "200", description = "Sesión abierta.")
    @ApiResponse(responseCode = "401", description = "`invalid-google-token`: el ID token no es válido, ha caducado "
            + "o no es para esta aplicación." + ApiDoc.NL
            + "`google-email-not-verified`: Google no ha verificado el email de esa cuenta.")
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @ApiResponse(responseCode = "503", description = "`google-unavailable`: no se pudieron obtener las claves "
            + "públicas de Google; reintenta más tarde.")
    @PostMapping("/google")
    AuthResponse google(@Valid @RequestBody GoogleLoginRequest request, HttpServletRequest http) {
        rateLimiter.checkGoogle(clientIp.of(http));
        return authService.google(request);
    }

    @Operation(summary = "Iniciar sesión con Apple",
            description = "Valida el ID token de Apple (firma con sus claves públicas, emisor, audiencia, caducidad y "
                    + "`nonce`). La cuenta se resuelve como en Google: por el `sub` ya vinculado, por un email "
                    + "verificado igual al de una cuenta existente (D-021) o creando un usuario sin contraseña. "
                    + "Admite \"Ocultar mi correo\". Rate limiting por IP.")
    @ApiResponse(responseCode = "200", description = "Sesión abierta.")
    @ApiResponse(responseCode = "401", description = "`invalid-apple-token`: el ID token no es válido, ha caducado, "
            + "no es para esta aplicación o el `nonce` no coincide." + ApiDoc.NL
            + "`apple-email-required`: cuenta nueva sin email verificado en el token.")
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @ApiResponse(responseCode = "503", description = "`apple-unavailable`: no se pudieron obtener las claves "
            + "públicas de Apple; reintenta más tarde.")
    @PostMapping("/apple")
    AuthResponse apple(@Valid @RequestBody AppleLoginRequest request, HttpServletRequest http) {
        rateLimiter.checkApple(clientIp.of(http));
        return authService.apple(request);
    }

    @Operation(summary = "Renovar el access token",
            description = "Canjea un refresh token por un par nuevo. Es de un solo uso (rotatorio): presentar uno "
                    + "ya canjeado se trata como robo y revoca toda la familia de tokens de esa sesión.")
    @ApiResponse(responseCode = "200", description = "Par de tokens nuevo.")
    @ApiResponse(responseCode = "401", description = "`invalid-refresh-token`: desconocido, caducado, revocado "
            + "o reutilizado.")
    @PostMapping("/refresh")
    AuthResponse refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return authService.refresh(request);
    }

    @Operation(summary = "Pedir el email para restablecer la contraseña",
            description = "Si el email tiene cuenta, le envía un enlace de un solo uso "
                    + "(`<publicUrl>/reset-password?token=…`, caduca en 1 h); pedir otro invalida el anterior. "
                    + "Responde 202 exista o no la cuenta, para no revelar qué emails están registrados. "
                    + "Sirve también para poner contraseña a una cuenta que solo entraba con Google o Apple.")
    @ApiResponse(responseCode = "202", description = "Petición aceptada (se envía el email si la cuenta existe).")
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest http) {
        rateLimiter.checkPasswordForgot(clientIp.of(http), request.email());
        accountEmails.requestPasswordReset(request.email());
    }

    @Operation(summary = "Restablecer la contraseña con el enlace del email",
            description = "Canjea el token del enlace: fija la contraseña nueva, da el email por verificado y "
                    + "cierra todas las sesiones abiertas (revoca los refresh tokens). Después hay que iniciar sesión.")
    @ApiResponse(responseCode = "204", description = "Contraseña cambiada.")
    @ApiResponse(responseCode = "400", description = ApiDoc.VALIDATION_ERROR + ApiDoc.NL + ApiDoc.MALFORMED_BODY
            + ApiDoc.NL + INVALID_EMAIL_TOKEN_DOC)
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@Valid @RequestBody ResetPasswordRequest request, HttpServletRequest http) {
        rateLimiter.checkEmailTokenRedeem(clientIp.of(http));
        accountEmails.resetPassword(request.token(), request.newPassword());
    }

    @Operation(summary = "Verificar el email con el enlace recibido",
            description = "Canjea el token del enlace de verificación (`<publicUrl>/verify-email?token=…`, "
                    + "caduca en 48 h). No requiere sesión: el enlace se puede abrir en otro dispositivo.")
    @ApiResponse(responseCode = "204", description = "Email verificado.")
    @ApiResponse(responseCode = "400", description = ApiDoc.VALIDATION_ERROR + ApiDoc.NL + ApiDoc.MALFORMED_BODY
            + ApiDoc.NL + INVALID_EMAIL_TOKEN_DOC)
    @ApiResponse(responseCode = "429", description = ApiDoc.RATE_LIMITED,
            headers = @Header(name = RETRY_AFTER, description = RETRY_AFTER_DOC, schema = @Schema(type = "integer")))
    @PostMapping("/email/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void verifyEmail(@Valid @RequestBody VerifyEmailRequest request, HttpServletRequest http) {
        rateLimiter.checkEmailTokenRedeem(clientIp.of(http));
        accountEmails.verifyEmail(request.token());
    }

    @Operation(summary = "Cerrar sesión",
            description = "Revoca el refresh token indicado (y con él la sesión). Idempotente: responde 204 aunque "
                    + "el token no exista o ya esté revocado, para no revelar nada.")
    @ApiResponse(responseCode = "204", description = "Sesión cerrada (o ya lo estaba).")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request);
    }
}

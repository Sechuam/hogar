package com.hogar.auth.controller;

import com.hogar.auth.service.AccountEmailService;
import com.hogar.auth.service.AuthRateLimiter;
import com.hogar.shared.config.ApiDoc;
import com.hogar.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Reenvío del email de verificación: requiere sesión, así que vive fuera de {@code /api/auth}. */
@RestController
@Tag(name = ApiDoc.TAG_USERS)
class EmailVerificationController {

    private final AccountEmailService accountEmails;
    private final AuthRateLimiter rateLimiter;
    private final CurrentUser currentUser;

    EmailVerificationController(AccountEmailService accountEmails, AuthRateLimiter rateLimiter,
                                CurrentUser currentUser) {
        this.accountEmails = accountEmails;
        this.rateLimiter = rateLimiter;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Reenviar el email de verificación",
            description = "Envía otro enlace de verificación al email del usuario e invalida el anterior.")
    @ApiResponse(responseCode = "202", description = "Email enviado.")
    @ApiResponse(responseCode = "401", description = ApiDoc.UNAUTHORIZED)
    @ApiResponse(responseCode = "409", description = "`email-already-verified`: el email ya está verificado.")
    @ApiResponse(responseCode = "429", description = "`rate-limited`: demasiados reenvíos; reintenta pasados los "
            + "segundos de la cabecera `Retry-After`.",
            headers = @Header(name = "Retry-After", description = "Segundos que hay que esperar antes de reintentar.",
                    schema = @Schema(type = "integer")))
    @PostMapping("/api/users/me/email-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void resend() {
        rateLimiter.checkVerificationResend(currentUser.id());
        accountEmails.resendVerification(currentUser.id());
    }
}

package com.hogar.auth.controller;

import com.hogar.auth.dto.DeleteAccountRequest;
import com.hogar.auth.service.AccountClosureService;
import com.hogar.auth.service.AuthRateLimiter;
import com.hogar.shared.config.ApiDoc;
import com.hogar.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Borrado de la propia cuenta. Es un {@code POST} y no {@code DELETE /me} porque lleva cuerpo (la
 * contraseña), y algunos proxies y clientes descartan el cuerpo de un DELETE.
 */
@RestController
@Tag(name = ApiDoc.TAG_USERS)
class AccountDeletionController {

    private final AccountClosureService accounts;
    private final AuthRateLimiter rateLimiter;
    private final CurrentUser currentUser;

    AccountDeletionController(AccountClosureService accounts, AuthRateLimiter rateLimiter, CurrentUser currentUser) {
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Borrar mi cuenta",
            description = "Borra la cuenta sin vuelta atrás. Se eliminan el email, el nombre, las credenciales, las "
                    + "sesiones y los ingresos. Los hogares sin ningún otro miembro se borran enteros, con sus "
                    + "facturas. En los compartidos se conservan los gastos y liquidaciones, ya sin "
                    + "datos que te identifiquen, y si eras el último OWNER el rol pasa al miembro más antiguo. "
                    + "Si la cuenta usa Apple, envía `apple` para retirar también el permiso en Apple; si eso falla, la "
                    + "cuenta se borra igualmente.")
    @ApiResponse(responseCode = "204", description = "Cuenta borrada.")
    @ApiResponse(responseCode = "400", description = ApiDoc.VALIDATION_ERROR + ApiDoc.NL + ApiDoc.MALFORMED_BODY)
    @ApiResponse(responseCode = "401", description = ApiDoc.UNAUTHORIZED)
    @ApiResponse(responseCode = "422", description = "`password-required`: la cuenta tiene contraseña y no se ha "
            + "enviado." + ApiDoc.NL + "`invalid-password`: la contraseña no es correcta.")
    @ApiResponse(responseCode = "429", description = "`rate-limited`: demasiados intentos; reintenta pasados los "
            + "segundos de la cabecera `Retry-After`.",
            headers = @Header(name = "Retry-After", description = "Segundos que hay que esperar antes de reintentar.",
                    schema = @Schema(type = "integer")))
    @PostMapping("/api/users/me/deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@Valid @RequestBody DeleteAccountRequest request) {
        rateLimiter.checkAccountDeletion(currentUser.id());
        accounts.close(currentUser.id(), request);
    }
}

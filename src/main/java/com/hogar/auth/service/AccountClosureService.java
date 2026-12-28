package com.hogar.auth.service;

import com.hogar.auth.dto.DeleteAccountRequest;
import com.hogar.user.service.AccountDeletion;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Borra la cuenta y después retira el permiso en Apple. Sin transacción propia a propósito: Apple se
 * llama con el borrado ya confirmado, para no retener una conexión a BD ni revocar el acceso de una
 * cuenta que al final no se borra. Que Apple falle no impide el borrado (D-073).
 */
@Service
public class AccountClosureService {

    private final AccountDeletion accountDeletion;
    private final AppleAccessRevoker appleAccess;

    AccountClosureService(AccountDeletion accountDeletion, AppleAccessRevoker appleAccess) {
        this.accountDeletion = accountDeletion;
        this.appleAccess = appleAccess;
    }

    public void close(UUID userId, DeleteAccountRequest request) {
        accountDeletion.delete(userId, request.password());
        DeleteAccountRequest.AppleAuthorization apple = request.apple();
        if (apple != null) {
            appleAccess.revoke(apple.authorizationCode(), apple.clientId(), apple.redirectUri());
        }
    }
}

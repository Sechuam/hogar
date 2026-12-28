package com.hogar.user.service;

import java.util.UUID;

/**
 * Puerto que implementan las features con datos ligados a un usuario para colaborar en el borrado de
 * su cuenta ({@link AccountDeletionService}). Así {@code user} no depende de ellas (la dependencia va
 * al revés). Se invocan en orden ({@code @Order}) dentro de la misma transacción, antes de anonimizar
 * al usuario.
 */
public interface AccountDeletionParticipant {

    /** Orden de household: primero, porque vacía y borra los hogares en los que el usuario estaba solo. */
    int HOUSEHOLDS = 10;
    /** Orden de los datos personales del usuario en el resto de hogares (ingresos). */
    int PERSONAL_DATA = 20;
    /** Orden de las credenciales y sesiones. */
    int CREDENTIALS = 30;

    void onAccountDeletion(UUID userId);
}

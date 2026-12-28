package com.hogar.user.service;

import com.hogar.user.dto.UserSummary;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Contrato público de la feature user para el resto de features. */
public interface UserDirectory {

    /** Resúmenes de los usuarios pedidos; los IDs inexistentes simplemente no aparecen. */
    Map<UUID, UserSummary> findSummaries(Collection<UUID> userIds);

    /**
     * Comprueba que la cuenta sigue existiendo. Un access token vive unos minutos más que la cuenta
     * borrada: hay que llamarlo antes de dar al usuario acceso a algo nuevo (crear un hogar o unirse).
     *
     * @throws com.hogar.shared.error.UnauthorizedException {@code unauthorized}
     */
    void requireActive(UUID userId);
}

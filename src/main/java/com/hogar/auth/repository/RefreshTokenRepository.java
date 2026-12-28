package com.hogar.auth.repository;

import com.hogar.auth.domain.RefreshToken;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /**
     * Igual que {@link #findByTokenHash} pero con {@code SELECT ... FOR UPDATE}: dos refresh
     * simultáneos del mismo token se serializan y el segundo ve el token ya rotado (reutilización)
     * en vez de crear un segundo sucesor.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    /**
     * Revoca todos los tokens aún no revocados de una familia (detección de reutilización).
     * Actualización masiva: vacía y limpia el contexto de persistencia para no dejar entidades
     * obsoletas cargadas.
     *
     * @return número de tokens revocados
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(UUID familyId, Instant now);

    /** Revoca todas las sesiones de un usuario (p. ej. al cambiar la contraseña). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revokedAt = :now where t.userId = :userId and t.revokedAt is null")
    int revokeAllByUserId(UUID userId, Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RefreshToken t where t.userId = :userId")
    int deleteAllByUserId(UUID userId);

    /** Purga de refresh tokens caducados antes de {@code limit}: ya no los acepta nadie. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RefreshToken t where t.expiresAt < :limit")
    int deleteExpiredBefore(Instant limit);
}

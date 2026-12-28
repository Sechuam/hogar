package com.hogar.auth.repository;

import com.hogar.auth.domain.EmailToken;
import com.hogar.auth.domain.EmailTokenPurpose;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface EmailTokenRepository extends JpaRepository<EmailToken, UUID> {

    /** {@code SELECT ... FOR UPDATE}: dos canjes simultáneos del mismo enlace se serializan y solo uno vale. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from EmailToken t where t.tokenHash = :tokenHash and t.purpose = :purpose")
    Optional<EmailToken> findForUpdate(String tokenHash, EmailTokenPurpose purpose);

    /** Invalida los enlaces pendientes de un tipo (al pedir uno nuevo o al canjear uno). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update EmailToken t set t.usedAt = :now "
            + "where t.userId = :userId and t.purpose = :purpose and t.usedAt is null")
    int invalidatePending(UUID userId, EmailTokenPurpose purpose, Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from EmailToken t where t.userId = :userId")
    int deleteAllByUserId(UUID userId);

    /** Purga de enlaces caducados antes de {@code limit}: ya no los acepta nadie. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from EmailToken t where t.expiresAt < :limit")
    int deleteExpiredBefore(Instant limit);
}

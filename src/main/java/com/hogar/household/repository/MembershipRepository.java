package com.hogar.household.repository;

import org.springframework.data.jpa.repository.Modifying;
import com.hogar.household.domain.Membership;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** "Activa" = {@code leftAt IS NULL}. Las membresías históricas solo se ven con los métodos base. */
public interface MembershipRepository extends JpaRepository<Membership, UUID> {

    @Query("select m from Membership m where m.householdId = :householdId and m.userId = :userId and m.leftAt is null")
    Optional<Membership> findActive(UUID householdId, UUID userId);

    @Query("select count(m) > 0 from Membership m"
            + " where m.householdId = :householdId and m.userId = :userId and m.leftAt is null")
    boolean existsActive(UUID householdId, UUID userId);

    /** Alguna membresía, activa o pasada. */
    boolean existsByHouseholdIdAndUserId(UUID householdId, UUID userId);

    /** Si el usuario fue expulsado del hogar en algún momento posterior a {@code since}. */
    @Query("select count(m) > 0 from Membership m where m.householdId = :householdId and m.userId = :userId"
            + " and m.removedBy is not null and m.leftAt > :since")
    boolean wasRemovedAfter(UUID householdId, UUID userId, Instant since);

    @Query("select m from Membership m where m.userId = :userId and m.leftAt is null order by m.joinedAt")
    List<Membership> findActiveByUserId(UUID userId);

    /** Miembros activos en orden de alta (y por ID para que el orden sea total). */
    @Query("select m from Membership m where m.householdId = :householdId and m.leftAt is null"
            + " order by m.joinedAt, m.id")
    List<Membership> findActiveByHouseholdIdOrderByJoinedAt(UUID householdId);

    @Query("select count(m) from Membership m where m.householdId = :householdId and m.leftAt is null")
    long countActive(UUID householdId);

    /**
     * Miembros activos de varios hogares en una sola consulta agregada. Los hogares sin miembros
     * activos no aparecen en el resultado.
     */
    @Query("select new com.hogar.household.repository.ActiveMemberCount(m.householdId, count(m))"
            + " from Membership m where m.householdId in :householdIds and m.leftAt is null"
            + " group by m.householdId")
    List<ActiveMemberCount> countActiveByHouseholdIds(Collection<UUID> householdIds);

    @Query("select count(m) from Membership m where m.householdId = :householdId and m.leftAt is null"
            + " and m.role = com.hogar.household.domain.HouseholdRole.OWNER")
    long countActiveOwners(UUID householdId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Membership m where m.householdId = :householdId")
    int deleteAllByHouseholdId(UUID householdId);

    /** Hogares con alguna membresía del usuario, activa o pasada, en orden estable (evita interbloqueos). */
    @Query("select distinct m.householdId from Membership m where m.userId = :userId order by m.householdId")
    List<UUID> findHouseholdIdsByUserId(UUID userId);
}

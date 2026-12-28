package com.hogar.household.service;

import com.hogar.household.domain.HouseholdRole;
import com.hogar.household.domain.Membership;
import com.hogar.household.repository.HouseholdRepository;
import com.hogar.household.repository.InvitationRepository;
import com.hogar.household.repository.MembershipRepository;
import com.hogar.user.service.AccountDeletionParticipant;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Parte de household en el borrado de una cuenta (D-072). Por cada hogar del usuario, actual o pasado:
 * <ul>
 *   <li>si no queda ningún otro miembro activo, nadie puede volver a verlo: el hogar desaparece con
 *       todos sus datos ({@link HouseholdDataPurge});</li>
 *   <li>si queda alguien, el usuario sale como en un abandono; si era el último OWNER, el rol pasa al
 *       miembro más antiguo (borrar la cuenta no puede quedar bloqueado por esa regla).</li>
 * </ul>
 * Bloqueos en el mismo orden que al aceptar una invitación: usuario → invitaciones → hogar.
 */
@Service
@Order(AccountDeletionParticipant.HOUSEHOLDS)
class HouseholdAccountDeletion implements AccountDeletionParticipant {

    private static final Logger log = LoggerFactory.getLogger(HouseholdAccountDeletion.class);

    private final HouseholdRepository households;
    private final MembershipRepository memberships;
    private final InvitationRepository invitations;
    private final List<HouseholdDataPurge> purges;
    private final Clock clock;

    HouseholdAccountDeletion(HouseholdRepository households, MembershipRepository memberships,
                             InvitationRepository invitations, List<HouseholdDataPurge> purges, Clock clock) {
        this.households = households;
        this.memberships = memberships;
        this.invitations = invitations;
        this.purges = purges;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void onAccountDeletion(UUID userId) {
        households.lockUserHouseholds(userId);
        // Solo los IDs: las membresías se leen con el hogar ya bloqueado, para no decidir con un rol antiguo.
        for (UUID householdId : memberships.findHouseholdIdsByUserId(userId)) {
            leaveOrPurge(householdId, userId);
        }
    }

    private void leaveOrPurge(UUID householdId, UUID userId) {
        invitations.lockAllByHouseholdId(householdId);
        if (households.findByIdForUpdate(householdId).isEmpty()) {
            return;
        }
        List<Membership> others = memberships.findActiveByHouseholdIdOrderByJoinedAt(householdId).stream()
                .filter(m -> !m.getUserId().equals(userId))
                .toList();
        if (others.isEmpty()) {
            purge(householdId);
            return;
        }
        Optional<Membership> mine = memberships.findActive(householdId, userId);
        if (mine.isEmpty()) {
            return;
        }
        if (others.stream().noneMatch(Membership::isOwner)) {
            Membership successor = others.getFirst();
            successor.changeRole(HouseholdRole.OWNER);
            log.info("Hogar {}: el rol OWNER pasa a {} porque el último OWNER borra su cuenta",
                    householdId, successor.getUserId());
        }
        mine.get().leave(Instant.now(clock));
    }

    private void purge(UUID householdId) {
        purges.forEach(purge -> purge.purgeHousehold(householdId));
        invitations.deleteAllByHouseholdId(householdId);
        memberships.deleteAllByHouseholdId(householdId);
        households.deleteHousehold(householdId);
        log.info("Hogar {} borrado con todos sus datos: no quedaba ningún otro miembro", householdId);
    }
}

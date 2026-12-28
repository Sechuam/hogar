package com.hogar.income.service;

import com.hogar.household.service.HouseholdDataPurge;
import com.hogar.income.repository.IncomeRepository;
import com.hogar.user.service.AccountDeletionParticipant;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borrado de ingresos: los de un hogar que desaparece y, al borrar una cuenta, todos los del usuario
 * (son datos personales). Los repartos PROPORTIONAL ya hechos no cambian: sus partes se guardaron al crearlos.
 */
class IncomeDataRemoval {

    private IncomeDataRemoval() {
    }

    @Service
    @Order(HouseholdDataPurge.INCOMES)
    static class HouseholdPurge implements HouseholdDataPurge {

        private final IncomeRepository incomes;

        HouseholdPurge(IncomeRepository incomes) {
            this.incomes = incomes;
        }

        @Override
        @Transactional
        public void purgeHousehold(UUID householdId) {
            incomes.deleteAllByHouseholdId(householdId);
        }
    }

    @Service
    @Order(AccountDeletionParticipant.PERSONAL_DATA)
    static class AccountDeletion implements AccountDeletionParticipant {

        private final IncomeRepository incomes;

        AccountDeletion(IncomeRepository incomes) {
            this.incomes = incomes;
        }

        @Override
        @Transactional
        public void onAccountDeletion(UUID userId) {
            incomes.deleteAllByUserId(userId);
        }
    }
}

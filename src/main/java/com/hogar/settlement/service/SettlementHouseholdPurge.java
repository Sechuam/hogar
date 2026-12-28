package com.hogar.settlement.service;

import com.hogar.household.service.HouseholdDataPurge;
import com.hogar.settlement.repository.SettlementRepository;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Order(HouseholdDataPurge.SETTLEMENTS)
class SettlementHouseholdPurge implements HouseholdDataPurge {

    private final SettlementRepository settlements;

    SettlementHouseholdPurge(SettlementRepository settlements) {
        this.settlements = settlements;
    }

    @Override
    @Transactional
    public void purgeHousehold(UUID householdId) {
        settlements.deleteAllByHouseholdId(householdId);
    }
}

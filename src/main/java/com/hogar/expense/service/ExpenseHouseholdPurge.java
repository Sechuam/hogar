package com.hogar.expense.service;

import com.hogar.expense.repository.SharedExpenseRepository;
import com.hogar.household.service.HouseholdDataPurge;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Order(HouseholdDataPurge.EXPENSES)
class ExpenseHouseholdPurge implements HouseholdDataPurge {

    private final SharedExpenseRepository expenses;

    ExpenseHouseholdPurge(SharedExpenseRepository expenses) {
        this.expenses = expenses;
    }

    @Override
    @Transactional
    public void purgeHousehold(UUID householdId) {
        expenses.deleteAllByHouseholdId(householdId);
    }
}

package com.hogar.task.service;

import com.hogar.household.service.HouseholdDataPurge;
import com.hogar.task.repository.TaskRepository;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Order(HouseholdDataPurge.TASKS)
class TaskHouseholdPurge implements HouseholdDataPurge {

    private final TaskRepository tasks;

    TaskHouseholdPurge(TaskRepository tasks) {
        this.tasks = tasks;
    }

    @Override
    @Transactional
    public void purgeHousehold(UUID householdId) {
        tasks.deleteAllByHouseholdId(householdId);
    }
}

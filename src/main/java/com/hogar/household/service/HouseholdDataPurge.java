package com.hogar.household.service;

import java.util.UUID;

/**
 * Puerto que implementan las features con datos de un hogar (ingresos, gastos, facturas, tareas,
 * liquidaciones) para borrarlos cuando el hogar desaparece: al borrar la cuenta de su último miembro.
 * Se invocan en orden ({@code @Order}) para respetar las claves foráneas.
 */
public interface HouseholdDataPurge {

    /** Facturas primero: su fichero se borra tras el commit y su fila depende del gasto. */
    int INVOICES = 10;
    int SETTLEMENTS = 20;
    int TASKS = 30;
    int EXPENSES = 40;
    int INCOMES = 50;

    void purgeHousehold(UUID householdId);
}

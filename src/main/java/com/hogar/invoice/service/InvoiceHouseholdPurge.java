package com.hogar.invoice.service;

import com.hogar.household.service.HouseholdDataPurge;
import com.hogar.invoice.repository.InvoiceRepository;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Borra las facturas de un hogar que desaparece; los ficheros, tras el commit (como al borrar una). */
@Service
@Order(HouseholdDataPurge.INVOICES)
class InvoiceHouseholdPurge implements HouseholdDataPurge {

    private final InvoiceRepository invoices;
    private final InvoiceFileCleanup files;

    InvoiceHouseholdPurge(InvoiceRepository invoices, InvoiceFileCleanup files) {
        this.invoices = invoices;
        this.files = files;
    }

    @Override
    @Transactional
    public void purgeHousehold(UUID householdId) {
        invoices.findStorageKeysByHouseholdId(householdId).forEach(files::deleteAfterCommit);
        invoices.deleteAllByHouseholdId(householdId);
    }
}

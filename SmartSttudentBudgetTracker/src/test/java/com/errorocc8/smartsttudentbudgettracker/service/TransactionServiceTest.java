package com.errorocc8.smartsttudentbudgettracker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.errorocc8.smartsttudentbudgettracker.model.OpeningBalance;
import com.errorocc8.smartsttudentbudgettracker.model.AdjustmentBucket;
import com.errorocc8.smartsttudentbudgettracker.model.AdjustmentEntry;
import com.errorocc8.smartsttudentbudgettracker.model.FinancialAdjustment;
import com.errorocc8.smartsttudentbudgettracker.model.SavingsTargetOpeningAllocation;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionType;
import com.errorocc8.smartsttudentbudgettracker.store.CategoryStore;
import com.errorocc8.smartsttudentbudgettracker.store.TransactionFileStore;
import com.errorocc8.smartsttudentbudgettracker.store.TransactionStore;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TransactionServiceTest {
    @TempDir Path directory;

    @Test
    void persistsCrudAndRequiresDeleteConfirmation() throws Exception {
        var store = new TransactionStore();
        var categories = new CategoryStore();
        var file = new TransactionFileStore(directory.resolve("transactions.txt"));
        AtomicInteger next = new AtomicInteger(1);
        LocalDate today = LocalDate.of(2026, 12, 2);
        var opening = new OpeningBalance(today, new BigDecimal("500.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new SavingsTargetOpeningAllocation[0]);
        var service = new TransactionService(store, categories,
                () -> "TXN-%04d".formatted(next.getAndIncrement()), file, new AccountBookService(opening),
                () -> new FinancialAdjustment[0]);
        service.initializeEmpty(true);

        assertThrows(IllegalArgumentException.class, () -> service.add(today, "Too expensive",
                new BigDecimal("500.01"), TransactionType.EXPENSE, "STD-EXPENSE-OTHER", null, null, today));

        var created = service.add(today, "Allowance", new BigDecimal("50.00"), TransactionType.INCOME,
                "STD-INCOME-ALLOWANCE", null, null, today);
        assertEquals("TXN-0001", created.getId());
        assertEquals(1, file.load().length);
        service.edit(created.getId(), today, "Monthly allowance", new BigDecimal("60.00"),
                TransactionType.INCOME, "STD-INCOME-ALLOWANCE", null, "updated", today);
        assertEquals("Monthly allowance", file.load()[0].getDescription());
        var restarted = new TransactionService(new TransactionStore(), new CategoryStore(), () -> "TXN-0002", file,
                new AccountBookService(opening), () -> new FinancialAdjustment[0]);
        restarted.loadExisting(today);
        assertEquals("Monthly allowance", restarted.getAll()[0].getDescription());
        assertThrows(IllegalStateException.class, () -> restarted.delete(created.getId(), false));
        assertTrue(restarted.delete(created.getId(), true));
        assertEquals(0, file.load().length);
    }

    @Test
    void refusesEditsAndDeletesThatWouldMakeLaterBalancesNegative() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 2);
        var store = new TransactionStore();
        var categories = new CategoryStore();
        var file = new TransactionFileStore(directory.resolve("balance-guard.txt"));
        var opening = new OpeningBalance(today, new BigDecimal("100.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new SavingsTargetOpeningAllocation[0]);
        AtomicInteger next = new AtomicInteger(1);
        var service = new TransactionService(store, categories, () -> "TXN-%04d".formatted(next.getAndIncrement()), file,
                new AccountBookService(opening), () -> new FinancialAdjustment[0]);
        service.initializeEmpty(true);
        var income = service.add(today, "Income", new BigDecimal("50.00"), TransactionType.INCOME,
                "STD-INCOME-ALLOWANCE", null, null, today);
        service.add(today, "Expense", new BigDecimal("120.00"), TransactionType.EXPENSE,
                "STD-EXPENSE-OTHER", null, null, today);
        assertThrows(IllegalArgumentException.class, () -> service.edit(income.getId(), today, "Income",
                new BigDecimal("19.99"), TransactionType.INCOME, "STD-INCOME-ALLOWANCE", null, null, today));
        assertEquals(new BigDecimal("50.00"), service.findById(income.getId()).getAmount());
        assertThrows(IllegalArgumentException.class, () -> service.delete(income.getId(), true));
        assertEquals(2, service.getAll().length);
    }

    @Test
    void validatesNewExpensesAgainstSavedFinancialAdjustments() throws Exception {
        LocalDate today = LocalDate.of(2026, 12, 2);
        var opening = new OpeningBalance(today, new BigDecimal("100.00"), BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, new SavingsTargetOpeningAllocation[0]);
        FinancialAdjustment[] adjustments = {new FinancialAdjustment("ADJ-0001", today,
            "Cash correction", null, new AdjustmentEntry[]{
                new AdjustmentEntry(AdjustmentBucket.AVAILABLE_BALANCE, null, new BigDecimal("-80.00"))})};
        var service = new TransactionService(new TransactionStore(), new CategoryStore(), () -> "TXN-0001",
                new TransactionFileStore(directory.resolve("adjusted-balance.txt")), new AccountBookService(opening),
                () -> adjustments);
        service.initializeEmpty(true);

        assertThrows(IllegalArgumentException.class, () -> service.add(today, "Overspend", new BigDecimal("50.00"),
                TransactionType.EXPENSE, "STD-EXPENSE-OTHER", null, null, today));
        assertEquals(0, service.getAll().length);
    }
}

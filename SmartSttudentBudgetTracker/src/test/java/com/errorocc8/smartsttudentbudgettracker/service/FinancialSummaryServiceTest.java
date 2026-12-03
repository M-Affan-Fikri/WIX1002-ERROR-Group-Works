package com.errorocc8.smartsttudentbudgettracker.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.errorocc8.smartsttudentbudgettracker.model.OpeningBalance;
import com.errorocc8.smartsttudentbudgettracker.model.AdjustmentBucket;
import com.errorocc8.smartsttudentbudgettracker.model.AdjustmentEntry;
import com.errorocc8.smartsttudentbudgettracker.model.FinancialAdjustment;
import com.errorocc8.smartsttudentbudgettracker.model.SavingsTarget;
import com.errorocc8.smartsttudentbudgettracker.model.SavingsTargetOpeningAllocation;
import com.errorocc8.smartsttudentbudgettracker.model.Transaction;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionType;
import com.errorocc8.smartsttudentbudgettracker.store.SavingsFileStore;
import com.errorocc8.smartsttudentbudgettracker.store.SavingsStore;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FinancialSummaryServiceTest {
    @TempDir Path directory;

    @Test
    void calculatesSelectedMonthAndKeepsCurrentPositionSeparate() throws Exception {
        LocalDate start = LocalDate.of(2026, 11, 1);
        var opening = new OpeningBalance(start, new BigDecimal("100"), new BigDecimal("50"),
                new BigDecimal("10"), new BigDecimal("10"),
                new SavingsTargetOpeningAllocation[]{new SavingsTargetOpeningAllocation("T1", new BigDecimal("30"))});
        var savings = new SavingsService(new SavingsStore(), new SavingsFileStore(directory.resolve("savings.txt")), () -> "T2");
        savings.initialize(opening, new SavingsTarget[]{new SavingsTarget("T1", "Goal", new BigDecimal("100"))}, true);
        var accountBook = new AccountBookService(opening);
        Transaction[] transactions = {
            transaction("TXN-0001", LocalDate.of(2026, 11, 10), "income", "50", TransactionType.INCOME),
            transaction("TXN-0002", LocalDate.of(2026, 11, 12), "expense", "15", TransactionType.EXPENSE),
            transaction("TXN-0003", LocalDate.of(2026, 12, 1), "other month", "7", TransactionType.EXPENSE)
        };
        FinancialAdjustment[] adjustments = {new FinancialAdjustment("ADJ-0001", LocalDate.of(2026, 12, 3),
            "Cash correction", null, new AdjustmentEntry[]{
                new AdjustmentEntry(AdjustmentBucket.AVAILABLE_BALANCE, null, new BigDecimal("-10"))})};
        var summary = new FinancialSummaryService(accountBook, savings, () -> adjustments)
                .calculate(YearMonth.of(2026, 11), transactions);
        assertEquals(new BigDecimal("50.00"), summary.totalIncome());
        assertEquals(new BigDecimal("15.00"), summary.grossExpenses());
        assertEquals(new BigDecimal("15.00"), summary.netExpenses());
        assertEquals(new BigDecimal("35.00"), summary.netCashFlow());
        assertEquals(new BigDecimal("118.00"), summary.availableBalance());
        assertEquals(new BigDecimal("50.00"), summary.totalActualSavings());
    }

    private static Transaction transaction(String id, LocalDate date, String text, String amount, TransactionType type) {
        return new Transaction(id, date, text, new BigDecimal(amount), type, "CAT", null, null);
    }
}

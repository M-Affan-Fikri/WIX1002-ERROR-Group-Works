package com.errorocc8.smartsttudentbudgettracker.service;

import com.errorocc8.smartsttudentbudgettracker.model.FinancialSummary;
import com.errorocc8.smartsttudentbudgettracker.model.FinancialAdjustment;
import com.errorocc8.smartsttudentbudgettracker.model.OpeningBalance;
import com.errorocc8.smartsttudentbudgettracker.model.Transaction;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionRole;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionType;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Objects;
import java.util.function.Supplier;

/** Calculates Feature 1 summary metrics from currently supported STANDARD transactions. */
public final class FinancialSummaryService {
    private final AccountBookService accountBook;
    private final SavingsService savings;
    private final Supplier<FinancialAdjustment[]> adjustmentSupplier;

    public FinancialSummaryService(AccountBookService accountBook, SavingsService savings,
            Supplier<FinancialAdjustment[]> adjustmentSupplier) {
        this.accountBook = Objects.requireNonNull(accountBook);
        this.savings = Objects.requireNonNull(savings);
        this.adjustmentSupplier = Objects.requireNonNull(adjustmentSupplier);
    }

    /** Refund and Savings Interest roles are not yet supported by the current transaction model. */
    public FinancialSummary calculate(YearMonth period, Transaction[] transactions) {
        Objects.requireNonNull(period, "Summary period is required.");
        if (transactions == null) throw new IllegalArgumentException("Transactions are required.");
        OpeningBalance opening = accountBook.getOpeningBalance();
        BigDecimal income = BigDecimal.ZERO.setScale(2);
        BigDecimal expenses = BigDecimal.ZERO.setScale(2);
        BigDecimal refunds = BigDecimal.ZERO.setScale(2);
        for (Transaction transaction : transactions) {
            if (transaction == null) throw new IllegalArgumentException("Transactions cannot contain null.");
            if (transaction.getRole() == TransactionRole.SAVINGS_INTEREST)
                throw new IllegalArgumentException("Savings Interest is not yet supported in this summary slice.");
            if (transaction.getDate().isBefore(opening.getStartDate())
                    || !YearMonth.from(transaction.getDate()).equals(period)) continue;
            if (transaction.getRole() == TransactionRole.REFUND) refunds = refunds.add(transaction.getAmount());
            else if (transaction.getType() == TransactionType.INCOME) income = income.add(transaction.getAmount());
            else expenses = expenses.add(transaction.getAmount());
        }
        BigDecimal netExpenses = expenses.subtract(refunds).max(BigDecimal.ZERO.setScale(2));
        BigDecimal netCashFlow = income.add(refunds).subtract(expenses);
        return new FinancialSummary(period, income, expenses, refunds, netExpenses, netCashFlow,
                accountBook.currentAvailableBalance(transactions, adjustmentSupplier.get()), savings.getTotalActualSavings());
    }
}

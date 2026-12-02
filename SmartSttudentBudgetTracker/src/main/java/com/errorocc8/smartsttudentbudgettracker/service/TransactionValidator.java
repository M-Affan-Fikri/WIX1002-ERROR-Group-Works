package com.errorocc8.smartsttudentbudgettracker.service;

import com.errorocc8.smartsttudentbudgettracker.model.Category;
import com.errorocc8.smartsttudentbudgettracker.model.Transaction;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionRole;
import com.errorocc8.smartsttudentbudgettracker.model.TransactionType;
import java.time.LocalDate;
import java.util.Objects;

/** Backend checks for the initial ordinary Income/Expense transaction slice. */
public final class TransactionValidator {
    private static final String SAVINGS_INTEREST_CATEGORY_ID = "STD-INCOME-SAVINGS-INTEREST";

    private TransactionValidator() {
    }

    public static void validateNew(Transaction transaction, Category category, LocalDate today) {
        validateCommon(transaction, category, today);
        validateSupportedStandardFlow(transaction, category);
        if (!category.isActive()) {
            throw new IllegalArgumentException("A new transaction must use an active category.");
        }
    }

    public static void validateEdit(
            Transaction existing,
            Transaction replacement,
            Category category,
            LocalDate today) {
        Objects.requireNonNull(existing, "Existing transaction is required.");
        validateCommon(replacement, category, today);
        validateSupportedStandardFlow(replacement, category);
        if (!existing.getId().equals(replacement.getId())) {
            throw new IllegalArgumentException("A transaction ID cannot change during editing.");
        }
        boolean categoryChanged = !existing.getCategoryId().equals(replacement.getCategoryId());
        if (categoryChanged && !category.isActive()) {
            throw new IllegalArgumentException("A changed category must be active.");
        }
    }

    private static void validateCommon(Transaction transaction, Category category, LocalDate today) {
        Objects.requireNonNull(transaction, "Transaction is required.");
        Objects.requireNonNull(category, "Transaction category must exist.");
        Objects.requireNonNull(today, "Validation date is required.");
        if (transaction.getDate().isAfter(today)) {
            throw new IllegalArgumentException("Future-dated transactions are not allowed.");
        }
        if (transaction.getType() != category.getTransactionType()) {
            throw new IllegalArgumentException("Category type must match the transaction type.");
        }
    }

    private static void validateSupportedStandardFlow(Transaction transaction, Category category) {
        if (transaction.getRole() != TransactionRole.STANDARD) {
            throw new IllegalArgumentException("Only standard transactions are supported in this transaction slice.");
        }
        if (transaction.getType() == TransactionType.INCOME
                && SAVINGS_INTEREST_CATEGORY_ID.equals(category.getId())) {
            throw new IllegalArgumentException("Savings Interest requires its dedicated transaction flow.");
        }
    }
}

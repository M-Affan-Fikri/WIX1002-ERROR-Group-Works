package com.errorocc8.smartsttudentbudgettracker.advisor.integration;

/**
 * Typed evidence payloads for {@code EvidenceItem}.
 *
 * <p>Every item carries exactly one payload matching its
 * {@link EvidenceFamily}, carrying the actual information the owning
 * feature supplied — numbers, identifiers, relationships, flags and period
 * information — without reinterpreting or recalculating any owner-owned
 * financial value (WP06-02B design requirement A). Payload-family match
 * is enforced by {@code EvidenceItem} validation.</p>
 *
 * <p>Nullability is meaningful and preserved: a {@code null} numeric
 * field means "not supplied / not applicable to this item", never zero.
 * {@code MISSING}/{@code UNAVAILABLE} distinctions live in the item's
 * {@link SourceAvailability}, not in fabricated numeric defaults.</p>
 */
public interface EvidencePayload {

    /** F2 monthly budget for one category: absent (MISSING) vs RM0 (Zero
     * Spending Budget) are distinct facts. {@code plannedAmount} is null
     * only when the source row does not exist. */
    record MonthlyBudgetPayload(
            String budgetRecordId,
            String budgetPeriodId,
            String categoryId,
            java.math.BigDecimal plannedAmount,
            boolean zeroSpendingBudget) implements EvidencePayload {
    }

    /** F2 income allocation for one category: target and actual remain
     * distinct fields (F2 spec §20.8). Null fields mean no allocation row. */
    record IncomeAllocationPayload(
            String allocationRecordId,
            String budgetPeriodId,
            String categoryId,
            java.math.BigDecimal target,
            java.math.BigDecimal actual,
            java.math.BigDecimal overAllocated) implements EvidencePayload {
    }

    /** F2 utilisation for one category-month, consumed verbatim — never
     * recalculated. {@code utilisationPercent} is null when no positive
     * budget exists. Numeric fields are null when underlying data is
     * incomplete (payload then travels with {@code UNAVAILABLE}). */
    record BudgetUtilisationPayload(
            String budgetPeriodId,
            String categoryId,
            java.math.BigDecimal monthlyBudget,
            java.math.BigDecimal netExpenses,
            java.math.BigDecimal utilisationPercent,
            java.math.BigDecimal remainingBudget,
            java.math.BigDecimal budgetExcess,
            java.math.BigDecimal excessRefund,
            boolean unbudgeted,
            boolean zeroSpendingBudget) implements EvidencePayload {
    }

    /** F2 aggregate Budget Utilisation Ratio, consumed verbatim
     * (Contracts §6.3 — F3 must not recompute). {@code bur} is null when
     * the ratio is not computable (zero aggregate budget / no eligible
     * categories). */
    record AggregateBurPayload(
            String budgetPeriodId,
            java.math.BigDecimal bur) implements EvidencePayload {
    }

    /** F2 budget category identity and relationships. */
    record BudgetCategoryPayload(
            String categoryId,
            String name,
            String parentId,
            boolean parentCategory,
            boolean active,
            Integer priorityRank) implements EvidencePayload {
    }

    /** Result of resolving one transaction category against the F2 mapping
     * for a date. {@code mappedBudgetCategoryId} is null when unmapped
     * (Unassigned Expenses, BR-20) — never a fabricated mapping. */
    record CategoryMappingPayload(
            String transactionCategoryId,
            java.time.LocalDate resolutionDate,
            String mappedBudgetCategoryId) implements EvidencePayload {
    }

    /** Budget-alert context. The F2 alert contract is currently untrusted
     * (WP06-01 C1: acknowledged alerts are returned); compliant retrievers
     * must not supply this payload until the owner confirms the fix. */
    record AlertPayload(
            String alertId,
            String budgetPeriodId) implements EvidencePayload {
    }

    /** Items that carry no payload body: e.g. a required family the
     * boundary could not serve, represented with its availability and an
     * explanatory reason. The presence of this item discloses that the
     * family was requested and not fulfilled. */
    record NoPayload(String reason) implements EvidencePayload {
    }
}

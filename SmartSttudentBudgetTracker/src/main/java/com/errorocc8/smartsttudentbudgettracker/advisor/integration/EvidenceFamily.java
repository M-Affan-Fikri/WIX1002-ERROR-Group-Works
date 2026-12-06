package com.errorocc8.smartsttudentbudgettracker.advisor.integration;

/**
 * Evidence families Feature 3 may request from a retriever.
 *
 * <p>Families follow the approved data groups in
 * CROSS_FEATURE_DATA_CONTRACTS §6.2. There is deliberately no
 * "everything" family: requests must name the minimum evidence an
 * operation needs (Contracts §5.2).</p>
 *
 * <ul>
 *   <li>{@code MONTHLY_BUDGETS}, {@code INCOME_ALLOCATIONS},
 *       {@code BUDGET_UTILISATION} and {@code AGGREGATE_BUR} are F2
 *       period-scoped families and require the F2 budget-period
 *       identifier on the request.</li>
 *   <li>{@code BUDGET_CATEGORIES} is <strong>not</strong> F2
 *       period-scoped: F2's {@code getActiveBudgetCategories()} takes no
 *       period argument and returns the currently active budget
 *       categories regardless of period, matching
 *       {@link #isF2PeriodScoped()}.</li>
 *   <li>{@code CATEGORY_MAPPINGS} resolves transaction categories to
 *       budget categories for explicit query inputs.</li>
 *   <li>{@code BUDGET_ALERTS} is part of the vocabulary but its
 *       underlying F2 contract is currently untrusted (WP06-01 C1);
 *       a compliant retriever must disclose it as a retrieval issue
 *       rather than return unverified alert evidence.</li>
 * </ul>
 */
public enum EvidenceFamily {
    MONTHLY_BUDGETS,
    INCOME_ALLOCATIONS,
    BUDGET_UTILISATION,
    AGGREGATE_BUR,
    BUDGET_CATEGORIES,
    CATEGORY_MAPPINGS,
    BUDGET_ALERTS;

    /** @return whether this family is scoped to a single F2 budget period:
     *         true for MONTHLY_BUDGETS, INCOME_ALLOCATIONS,
     *         BUDGET_UTILISATION and AGGREGATE_BUR; false for
     *         BUDGET_CATEGORIES (F2's {@code getActiveBudgetCategories()}
     *         API is not period-scoped), CATEGORY_MAPPINGS and
     *         BUDGET_ALERTS. */
    public boolean isF2PeriodScoped() {
        return this == MONTHLY_BUDGETS || this == INCOME_ALLOCATIONS
                || this == BUDGET_UTILISATION || this == AGGREGATE_BUR;
    }
}

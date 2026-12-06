package com.errorocc8.smartsttudentbudgettracker.advisor.integration;

import java.time.YearMonth;

/**
 * One retrieved evidence fact with its provenance, availability and typed
 * payload.
 *
 * <p>The payload type must match the family (B-01): each family accepts
 * exactly one factual payload type from {@link EvidencePayload}, plus
 * {@link EvidencePayload.NoPayload} for any family when the evidence is
 * not available. The {@link SourceAvailability} is the retrieval-level
 * truth for this item; a null numeric inside a payload never means zero,
 * and {@code UNAVAILABLE} items carry their reason in the payload's
 * {@code NoPayload} or in the paired {@code RetrievalIssue}.</p>
 *
 * @param family the evidence family this item belongs to
 * @param availability source availability observed at the boundary
 * @param provenance owner, entity type, entity id, revision id and
 *        lifecycle status at capture; entity fields may be null when the
 *        source boundary exposes no identity for this item
 * @param period the single F2 budget period (as {@code YearMonth}) this
 *        item was retrieved for; null for non-period-scoped families
 * @param payload the typed fact
 */
public record EvidenceItem(
        EvidenceFamily family,
        SourceAvailability availability,
        EvidenceProvenance provenance,
        YearMonth period,
        EvidencePayload payload) {

    public EvidenceItem {
        if (family == null || availability == null || provenance == null
                || payload == null) {
            throw new IllegalArgumentException(
                    "family, availability, provenance and payload are required.");
        }
        validatePayloadMatchesFamily(family, payload);
        if (payload instanceof EvidencePayload.NoPayload
                && availability == SourceAvailability.AVAILABLE) {
            throw new IllegalArgumentException(
                    "An AVAILABLE item must carry a factual payload.");
        }
        if (!(payload instanceof EvidencePayload.NoPayload)
                && availability != SourceAvailability.AVAILABLE) {
            throw new IllegalArgumentException(
                    "A factual payload is only carried by an AVAILABLE item; "
                    + "non-available items must disclose their reason via "
                    + "NoPayload.");
        }
        if (period == null && family.isF2PeriodScoped()) {
            throw new IllegalArgumentException(
                    "Period-scoped families require a non-null period.");
        }
        if (period != null && !family.isF2PeriodScoped()) {
            throw new IllegalArgumentException(
                    "Non-period-scoped families must not carry a period.");
        }
    }

    /**
     * B-01: each family accepts exactly its own factual payload type (or
     * {@link EvidencePayload.NoPayload} for any family when evidence is
     * unavailable). Every mismatched combination is rejected.
     */
    private static void validatePayloadMatchesFamily(EvidenceFamily family,
            EvidencePayload payload) {
        if (payload instanceof EvidencePayload.NoPayload) {
            return;
        }
        boolean matches = switch (family) {
            case MONTHLY_BUDGETS ->
                payload instanceof EvidencePayload.MonthlyBudgetPayload;
            case INCOME_ALLOCATIONS ->
                payload instanceof EvidencePayload.IncomeAllocationPayload;
            case BUDGET_UTILISATION ->
                payload instanceof EvidencePayload.BudgetUtilisationPayload;
            case AGGREGATE_BUR ->
                payload instanceof EvidencePayload.AggregateBurPayload;
            case BUDGET_CATEGORIES ->
                payload instanceof EvidencePayload.BudgetCategoryPayload;
            case CATEGORY_MAPPINGS ->
                payload instanceof EvidencePayload.CategoryMappingPayload;
            case BUDGET_ALERTS ->
                payload instanceof EvidencePayload.AlertPayload;
        };
        if (!matches) {
            throw new IllegalArgumentException(
                    "Payload " + payload.getClass().getSimpleName()
                    + " does not match evidence family " + family + ".");
        }
    }

    /** Convenience accessor for the capture-time revision id. */
    public String revisionId() {
        return provenance.revisionId();
    }
}

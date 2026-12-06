# WP06-02B Implementation Report — F3 Retrieval Contract Foundation
**Task:** WP06-02B · **Status:** COMPLETE, NOT self-accepted · **Branch:** `feat/f3-core-foundation`
**Deliverable location:** `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-02B_IMPLEMENTATION_REPORT.md`

---

## 1. Files Created and Modified

**As corrected by WP06-02B-CR-01: 10 production + 1 test. No pre-existing project file was modified; four WP06-02B files were corrected in place by CR-01 (see the CR-01 report).**

Production, all in `src/main/java/com/errorocc8/smartsttudentbudgettracker/advisor/integration/`:

| File | Type | Purpose |
|---|---|---|
| `package-info.java` | doc | Boundary rules + documented revision-persistence limitation (see §5) |
| `EvidenceFamily.java` | enum (7 values) | Evidence families with `isF2PeriodScoped()` |
| `SourceAvailability.java` | enum (6 values) | Retrieval-level availability incl. `UNAVAILABLE`, separate from `AvailabilityStatus` |
| `EvidenceProvenance.java` | record | Owner, entity type, entity id, revision id, lifecycle status — validated (owner F1/F2; lifecycle CURRENT/SOURCE_MODIFIED/SOURCE_DELETED; identity all-or-nothing) |
| `EvidencePayload.java` | interface + 8 nested records | Typed payloads: MonthlyBudget, IncomeAllocation, BudgetUtilisation, AggregateBur, BudgetCategory, CategoryMapping, Alert, NoPayload |
| `EvidenceItem.java` | record | One fact: family + availability + provenance + period + typed payload, with family/payload compatibility + invariant validation |
| `RetrievalIssue.java` | record | Retrieval-level failure with mandatory non-blank reason |
| `EvidenceRequest.java` | record | Minimum-families request with F2 period id + typed mapping queries, validated at construction, defensively copied |
| `CategoryMappingQuery.java` | record (CR-01) | Typed mapping query: transaction category id + its own resolution date |
| `Feature3EvidenceRetriever.java` | interface | The single `retrieve(EvidenceRequest)` contract |
| `EvidenceResult.java` | record | Items + issues result with defensive copies and `represents(family)` |

Test: `src/test/.../advisor/integration/Wp0602BRetrievalContractTest.java` (47 tests after CR-01).

## 2. Implemented Signatures (post CR-01)

```java
public interface Feature3EvidenceRetriever {
    EvidenceResult retrieve(EvidenceRequest request);
}

public record EvidenceRequest(EvidenceFamily[] requiredFamilies, DataPeriod period,
        String f2BudgetPeriodId, CategoryMappingQuery[] mappingQueries)
        // defensive copies in and out (B-02)

public record CategoryMappingQuery(String transactionCategoryId,
        LocalDate resolutionDate)

public record EvidenceResult(EvidenceItem[] items, RetrievalIssue[] issues)
        // defensive copies; represents(family)

public record EvidenceItem(EvidenceFamily family, SourceAvailability availability,
        EvidenceProvenance provenance, YearMonth period, EvidencePayload payload)
        // invariants: AVAILABLE ⇔ factual payload; payload type matches
        // family (B-01); period ⇔ isF2PeriodScoped()

public record EvidenceProvenance(String ownerFeature, String entityType,
        String entityId, String revisionId, String lifecycleStatus)
        // validated: owner F1/F2; lifecycle 3-value vocabulary; identity
        // all-or-nothing (B-04)

public record RetrievalIssue(EvidenceFamily family, String reason)
```

Typed payloads (all nested in `EvidencePayload`, plain records): `MonthlyBudgetPayload(budgetRecordId, budgetPeriodId, categoryId, plannedAmount, zeroSpendingBudget)`, `IncomeAllocationPayload(allocationRecordId, budgetPeriodId, categoryId, target, actual, overAllocated)`, `BudgetUtilisationPayload(budgetPeriodId, categoryId, monthlyBudget, netExpenses, utilisationPercent, remainingBudget, budgetExcess, excessRefund, unbudgeted, zeroSpendingBudget)`, `AggregateBurPayload(budgetPeriodId, bur)`, `BudgetCategoryPayload(categoryId, name, parentId, parentCategory, active, priorityRank)`, `CategoryMappingPayload(transactionCategoryId, resolutionDate, mappedBudgetCategoryId)`, `AlertPayload(alertId, budgetPeriodId)`, `NoPayload(reason)`.

## 3. How the Four WP06-02A Design Weaknesses Were Addressed

**A — Structured evidence:** `BigDecimal[]` + free-text `retrievalDetail` is gone. Every family has a typed record payload carrying identifiers, relationships (parentId, parentCategory, priorityRank), flags (zeroSpendingBudget, unbudgeted, active), period info and numerics, all verbatim from F2. The only remaining free-text field is `NoPayload(reason)` — used strictly to explain an absence (MISSING/UNAVAILABLE/STALE/INSUFFICIENT), never to carry facts. No owner-owned calculation is recomputed; `AggregateBurPayload.bur` and `BudgetUtilisationPayload` fields are consumed as supplied.

**B — Revision and provenance:** `EvidenceProvenance` carries owner + entity type + entity id + revision id + lifecycle status (CURRENT/SOURCE_MODIFIED/SOURCE_DELETED vocabulary constants shared with `SourceReference`). **WP04 persistence limitation, documented not bypassed:** the WP04 `AssessmentSnapshot` schema stores `SourceReference` identity/lifecycle only — no revision IDs. Since modifying the WP04 schema requires separate approval, the package-info documents the limitation: revision capture is valid within one application run; across restarts, "currentness unproven" applies. PROPOSED F3-compatible solution for owner review (not implemented): a new F3-owned TXT record (e.g. `f3_evidence_revisions.txt`) mapping (ownerFeature, entityType, entityId) → captured revision id per snapshot, persisted by the future EvidenceAssembler — no WP04 schema change needed.

**C — Category mapping (superseded by CR-01 B-03):** `EvidenceRequest` now carries typed `CategoryMappingQuery(transactionCategoryId, resolutionDate)` entries — the actual inputs of F2's `resolveBudgetCategory(transactionCategoryId, LocalDate)`. Each transaction category id has its own actual resolution date; dates are never defaulted to the first day of a month and never inferred from the `DataPeriod`. Request construction **rejects** a `CATEGORY_MAPPINGS` request with no queries or with null entries. No new mapping API invented, and F2 is untouched.

**D — Entity identity:** `EvidenceProvenance` keeps entityType and entityId as separate fields; the entity-type vocabulary is owner-confirmed at adapter construction ("CategoryBudget"/"IncomeAllocation"/"BudgetCategory"). Entity type is never inferred from identifier shape.

**E — Period handling (added during review):** `EvidenceRequest` carries both the F3 `DataPeriod` and the explicit `f2BudgetPeriodId`; a multi-month F3 period never silently implies one F2 period (test `multiMonthDataPeriodDoesNotCollapseIntoOneF2PeriodAssumption`). Families match F2's real period semantics — including a correction made during testing: `BUDGET_CATEGORIES` is **not** period-scoped, because F2's `getActiveBudgetCategories()` takes no period argument.

## 4. F1/F2 Contract Compatibility Evidence

- No F1/F2 file was read at runtime or referenced from production code; this package defines only the F3 contract. The F2 adapter (PROPOSAL-labelled) is consumed only in WP06-02C, and the package-info names that dependency explicitly per the contract-following principle.
- `SourceAvailability` mirrors F2's `SourceStatus` vocabulary exactly (AVAILABLE, MISSING, INSUFFICIENT, STALE, UNAVAILABLE, NOT_APPLICABLE) — verified against `F2ReadAdapter.java` on `origin/main`.
- `AlertPayload` exists in the vocabulary but is documented as not suppliable while WP06-01 C1 (acknowledged-alerts defect) is open; tests pin that the fixture retriever discloses `BUDGET_ALERTS` as a RetrievalIssue rather than fabricating evidence.
- Payload field names were chosen to mirror F2 DTO fields (`plannedAmount`, `zeroSpendingBudget`, `target`, `actual`, `overAllocated`, `utilisationPercent`, `bur`, `priorityRank`, `mappedBudgetCategoryId`) — no reinterpretation.

## 5. WP02/WP04 Compatibility Assessment

- **WP02 unchanged:** `AvailabilityStatus` untouched (constraint honoured — the new `SourceAvailability` is a separate retrieval-level enum); `SourceReference` constants reused via `EvidenceProvenance.LIFECYCLE_*`; `DataPeriod` reused as the domain period type. No WP02 class was modified.
- **WP04 unchanged:** no repository, coordinator, snapshot, or codec file touched. The revision-persistence gap is documented (§3 B) with a PROPOSED solution awaiting owner approval.
- **WP05 respected:** no new exception classes; retrieval-level conditions are values (`RetrievalIssue`/`SourceAvailability`), not exceptions; `StateIntegrityException` is named in the interface javadoc for fail-closed boundary states only.

## 6. Test Results (exact)

**Focused:** `Wp0602BRetrievalContractTest` — **35 tests, 0 failures, 0 errors, 0 skipped.** Coverage per §5 of the authorisation: valid requests (4), invalid/incomplete requests (7), typed payload integrity incl. missing-vs-zero, target≠actual, verbatim BUR/utilisation, relationships, unmapped-null (8), `EvidenceItem` invariants (5), provenance + lifecycle vocabulary (3), retrieval issues + result defensive copies + family representation (5), fixture retriever discloses unserved family (1), read-only interface reflection check (1), no-Collections source scan (1), multi-month period rule (1).

**Full suite (after `target/` purge + `clean test`):** **BUILD SUCCESS — 340 tests, 0 failures, 0 errors, 0 skipped** (was 305; +35). WP-02/03/04/05 regression: all 305 prior tests unchanged and passing.

**Compliance:** zero Java Collections usages in `advisor/` production (grep over all collection types: no matches). Plain arrays with exact-size copies throughout; defensive `clone()` on result arrays.

## 7. Known Limitations and Unresolved Dependencies

1. **WP06-01 Q1** — F2 adapter contract freeze still pending; WP06-02C (the `F2EvidenceAdapter` implementation) must not start before sign-off.
2. **WP06-01 Q2** — alert defect; `AlertPayload` present but contract-suppressed (disclosed as RetrievalIssue).
3. **WP06-01 Q5** — revision coverage; null revision ID semantics remain "currentness unproven".
4. **Revision persistence across restarts** — PROPOSED `f3_evidence_revisions.txt`-style F3-owned record needs owner approval (§3 B).
5. ~~Ownership note on the mapping date conversion~~ — **resolved by CR-01 B-03:** mapping queries now carry a per-query `LocalDate` directly; no YearMonth-to-LocalDate conversion exists any more.
6. Empty pre-existing placeholder dirs `advisor/integration/feature1/` and `feature2/` (not created by me, kept as found) — candidate homes for WP06-02C/03 adapters or removal.
7. No implementation of `F2EvidenceAdapter`, `EvidenceAssembler`, `AdvisoryFacade`, `AdvisoryOperationOutcome`, or action execution, per the execution boundary.

## 8. Readiness Verdict for WP06-02C

**READY WITH CONDITIONS.** The contract is complete, tested (35/35) and integrated (full suite 340/340). WP06-02C (F2EvidenceAdapter over `F2ReadAdapter`) can begin once **WP06-01 Q1 (joint contract freeze)** is obtained — that is the only gating condition; Q2/Q5 influence content (alerts, staleness claims) but not the adapter's skeleton.

---
*Stopped at the WP06-02B execution boundary. WP-02B is not declared accepted. No commits, pushes, or branch operations performed; all pre-existing working-tree items preserved (staged `INTEGRATION_ACCEPTANCE_CRITERIA.md`, untracked reports and `advisor/package-info.java`).*

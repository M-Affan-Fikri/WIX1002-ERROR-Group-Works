# WP06-02A — Evidence Retrieval Technical Design Report
**Feature:** Feature 3 — Financial Advisor · **Task:** READ-ONLY technical design for `Feature3EvidenceRetriever` + `F2EvidenceAdapter`
**Prepared for:** Khairul — Feature 3 Owner · **Verdict: READY WITH CONDITIONS**
**Everything marked PROPOSED below requires owner approval before WP06-02 implementation. The F2 adapter remains PROPOSAL-labelled until WP06-01 joint sign-off.**

---

## 1. Executive Summary

The design proposes a **single-method, requirement-driven retrieval contract** (`Feature3EvidenceRetriever.retrieve(EvidenceRequest)`) rather than a family of per-domain methods. The request carries an explicit evidence-requirement set; the response is a plain array of `EvidenceItem` records, each carrying owner, stable source ID, source status, revision ID, captured values, period and retrieval detail. This shape satisfies ARCHITECTURE §4.3 ("retrieval over the agreed contracts", interface PROPOSED), the minimum-retrieval rule (Contracts §5.2), and the WP05 propagation contract, while exposing nothing of F2's internals and no mutation path.

`F2EvidenceAdapter` maps each `F2ReadAdapter` method to `EvidenceItem`s 1:1 with **no recomputation** of F2-owned metrics (BUR and utilisation are consumed verbatim). Poll-based revision verification is the correctness mechanism; `UNAVAILABLE` is preserved as a retrieval-state with reason, mapped to evidence-status MISSING/INSUFFICIENT only inside `AssessmentInput` construction, never to zero. Alert context is omitted until the WP06-01 C1 defect is corrected. Verdict is conditional on the WP06-01 open items (Q1 freeze, Q2 alerts, Q5 revision coverage) — none require design changes, only confirmation.

## 2. Source Inspection and Provenance

| Source | Location / version | Read directly (not inferred) |
|---|---|---|
| `FEATURE_3_ARCHITECTURE.md` §4.3, §5, §8 (D1–D13) | v1.0 APPROVED, working tree | ✓ §4.3: interface PROPOSED, signatures TBD per contracts §12, PENDING_CONFIRMATION with Amzar/Fawwaz; §8 table names every evidence family and its unresolved contract question |
| `CROSS_FEATURE_DATA_CONTRACTS.md` §§5–8, §11–12 | v1.0 APPROVED | ✓ §12 defers all Java DTO/interface definitions; §8 status separation; §11 failure table |
| `FEATURE_3_FINANCIAL_ADVISOR.md` §16.2, §19 | v1.0 APPROVED | ✓ 12-step processing sequence; minimum retrieval; missing ≠ zero |
| `AssessmentInput` + Builder | `advisor/domain/assessment/AssessmentInput.java` (560 lines) | ✓ 19 evidence slots, each `BigDecimal value + AvailabilityStatus` defaulting to MISSING; `sources(SourceReference[])`; `build()` throws `IllegalArgumentException` on invariant violation (all-or-nothing) |
| `SourceReference` | `advisor/domain/assessment/SourceReference.java` | ✓ ctor `(String sourceId, String ownerFeature, String sourceStatus)`; owner restricted to `"F1"`/`"F2"`; status restricted to CURRENT/SOURCE_MODIFIED/SOURCE_DELETED |
| `AvailabilityStatus` | `advisor/domain/common/AvailabilityStatus.java` | ✓ AVAILABLE, MISSING, INSUFFICIENT, NOT_APPLICABLE, STALE — no UNAVAILABLE value |
| WP04 snapshot machinery | `advisor/storage/persistence/AssessmentSnapshot.java`, `RelevantValues.java`; coordinator/repositories | ✓ append-only snapshots, D-6 transitions, immutable captured values |
| WP05 contract | `advisor/package-info.java` (untracked, preserved) + `AdvisoryValidationException`/`StateIntegrityException` (committed `2b8b51d`) | ✓ propagation rules; two authorised exception→status mappings |
| `F2ReadAdapter` + `DefaultF2ReadAdapter` | `origin/main` @ `6cf038e` (read via `git show`; PROPOSAL-labelled) | ✓ full source re-read for this task; 11 methods, 6 records, SourceStatus enum |
| `F2F3IntegrationBoundaryTest` | `origin/main` | ✓ 9 pinned behaviours |
| WP06-01 report | working tree | ✓ verdicts C1–C3, D-1..D-6, Q1–Q6 carried into this design |

Working tree preserved: staged `INTEGRATION_ACCEPTANCE_CRITERIA.md` correction, untracked `package-info.java` and three report files — untouched. No Git operations performed.

## 3. PROPOSED `Feature3EvidenceRetriever` Contract

**Package:** `com.errorocc8.smartsttudentbudgettracker.advisor.integration` (existing empty package, matching ARCHITECTURE §4.3 naming).

```java
/** F3-owned retrieval abstraction. Implementations: F2EvidenceAdapter (WP06-02),
 *  F1EvidenceAdapter (WP06-03), test fixture adapters. No implementation may
 *  expose another feature's service or store types, or permit mutation. */
public interface Feature3EvidenceRetriever {

    /** Retrieves exactly the evidence families named in the request. */
    EvidenceResult retrieve(EvidenceRequest request);
}
```

**Supporting types (PROPOSED, same package, plain records):**

```java
/** Which evidence families an operation needs. No "fetch everything" exists. */
public record EvidenceRequest(EvidenceFamily[] requiredFamilies, DataPeriod period) { }

public enum EvidenceFamily {
    MONTHLY_BUDGETS, INCOME_ALLOCATIONS, BUDGET_UTILISATION, AGGREGATE_BUR,
    ACTIVE_BUDGET_CATEGORIES, CATEGORY_MAPPING, BUDGET_ALERTS, SOURCE_REVISIONS
}

/** Outcome of one retrieval: items plus per-family retrieval state. */
public record EvidenceResult(EvidenceItem[] items, RetrievalIssue[] issues) { }

/** Retrieval-level problem, distinct from domain status and from exception. */
public record RetrievalIssue(EvidenceFamily family, String reason) { }

/** One retrieved fact with full provenance. Values are captured verbatim. */
public record EvidenceItem(
        EvidenceFamily family,
        String ownerFeature,          // "F2" (later "F1") — validated by SourceReference
        String sourceEntityId,        // stable F2 record id; null only when the
                                      // F2 fact itself has no row (MISSING/UNAVAILABLE)
        String sourceStatus,          // F2 SourceStatus name, preserved verbatim
        String revisionId,            // may be null — semantics per F2 confirmation (Q5)
        BigDecimal[] values,          // captured values in family-defined slot order;
                                      // empty array when none captured
        DataPeriod period,            // relevant period (single month per item)
        String retrievalDetail) { }   // human-readable reason for non-AVAILABLE states
```

**Contract rules (each traceable):**

1. `retrieve` returns every family requested, one or more items per family — an unavailable family is represented by a `RetrievalIssue` and/or a non-AVAILABLE `EvidenceItem`, **never by absence of the family** (Contracts §7.3 step 4; the caller must be able to see that a required family was not retrieved).
2. No method signature exposes `BudgetPlannerService`, any `budgetplanner.*` store, or any F2 DTO type — the adapter translates at its boundary (IA §6.3).
3. No mutation: the interface has no write-shaped method; adapters are constructed over read-only seams only (pinned by the WP06-02 test matrix).
4. Failure separation: a **retrieval failure** (family cannot be fetched: unknown period, adapter-level problem) is a `RetrievalIssue`; a **domain status** (budget missing, insufficient months) is a non-AVAILABLE `EvidenceItem` source status; **exceptions** are reserved for state-integrity faults per §6. Retrieval failures are never disguised as evidence values.
5. Arrays are exact-size; zero items is a valid result for an empty-but-valid family; no Collections anywhere (WIX1002 §4.2).
6. Every `EvidenceItem` is convertible to a `SourceReference` (owner + entity ID + CURRENT status at capture time) and slot-ordered values for `AssessmentInput.Builder`.

**Deliberately rejected shapes:** per-family methods (`getMonthlyBudgets(...)` etc.) on the F3 interface — they would mirror F2's surface 1:1 and duplicate it once F1 joins, multiplying signatures; a generic `fetchEverything()` — violates minimum retrieval (Contracts §5.2). The single request/response shape keeps F1 and F2 adapters uniform under one interface (ARCHITECTURE §4.3 polymorphism note).

## 4. PROPOSED Evidence Representation and Provenance Mapping

| EvidenceItem field | Maps into F3 structure | Rule |
|---|---|---|
| `ownerFeature` | `SourceReference.ownerFeature` ("F2") | WP-02 constructor validates; F3 never claims another owner's records |
| `sourceEntityId` | `SourceReference.sourceId` | Stable F2 ID (`F2BUD-…`, `F2ALC-…`); null entity IDs (MISSING rows) do **not** become SourceReferences — provenance is recorded at family level via the period item instead |
| `sourceStatus` (F2 vocabulary) | Drives `AvailabilityStatus` on the Builder slot (mapping §6) | Source status itself is **not** stored into `SourceReference.sourceStatus` — that field means CURRENT/SOURCE_MODIFIED/SOURCE_DELETED lifecycle, set to CURRENT at capture and transitioned by D-6 later (WP04) |
| `revisionId` | Held alongside the snapshot reference in the assembler's capture set (WP06-04, not in WP-04 records) | Snapshot persistence stores SourceReferences; revision IDs live in the assembler's in-memory capture for poll re-verification (WP04 contract unmodified) |
| `values[]` | Builder slots, e.g. `aggregateEligibleMonthlyBudgets(value, status)` | Slot order per family is fixed and documented in the adapter; no value is ever defaulted |
| `period` | `DataPeriod` (WP04) for snapshot; single-month `YearMonth`-scoped | F2 periods are `YYYY-MM` strings → converted to `DataPeriod(firstOfMonth, lastOfMonth)` by the adapter |
| `retrievalDetail` | Disclosure text on outcome objects (WP06-05) | Preserves the "why", satisfying "unavailable never silently zero" |

No existing value object is duplicated: `EvidenceItem` is a **transport** record (F2 vocabulary), while `SourceReference`/`AssessmentInput` remain the **domain** aggregates (WP-02 contract unchanged).

## 5. F2-to-F3 Mapping Matrix (PROPOSED `F2EvidenceAdapter`)

Construction: `new F2EvidenceAdapter(F2ReadAdapter f2)` — holds the interface only, never `BudgetPlannerService`. The adapter performs **no arithmetic** on F2-owned numbers; every value passes through verbatim.

| # | F2 method | F2 source status | F3 destination | Provenance | Revision retrieval | Missing / insufficient / stale / unavailable handling | Open dependency |
|---|---|---|---|---|---|---|---|
| 1 | `getMonthlyBudgets(periodId)` | AVAILABLE (row), MISSING (unbudgeted), UNAVAILABLE (unknown period) | `MONTHLY_BUDGETS` items; one per row, values = `[plannedAmount]`; `zeroSpendingBudget` encoded as a second slot or a retrievalDetail flag (PROPOSED: values `[plannedAmount, zeroSpending?1:0]`) | budgetRecordId → sourceEntityId | `getLatestRevisionId("CategoryBudget", budgetRecordId)` per row | MISSING rows carried with null value + detail "Unbudgeted — not zero"; UNAVAILABLE period → RetrievalIssue, no fabricated rows | Q1 (contract freeze) |
| 2 | `getMonthlyBudget(periodId, categoryId)` | as above | single-item variant of #1 | as above | as above | as above | Q1 |
| 3 | `getIncomeAllocations(periodId)` | AVAILABLE / MISSING | `INCOME_ALLOCATIONS`; values = `[target, actual, overAllocated]` — order fixed, **target ≠ actual preserved** | allocationRecordId | `getLatestRevisionId("IncomeAllocation", allocationRecordId)` | MISSING row → null values + detail | Q1 |
| 4 | `getUtilisation(periodId, categoryId)` | AVAILABLE / UNAVAILABLE (dataComplete=false) | `BUDGET_UTILISATION`; values = `[monthlyBudget, netExpenses, utilisationPercent, remainingBudget, budgetExcess, excessRefund]`; unbudgeted/zeroSpending flags in trailing slots | period+category composite (no record ID on UtilisationInfo — sourceEntityId null, detail carries period+category) | `getLatestRevisionId("CategoryBudget", budgetRecordId)` from #1/#2 when available | UNAVAILABLE → RetrievalIssue + null-value item with detail "F1 evidence incomplete"; never treated as complete | Q1; utilisation Percent nullability per F2 spec §14.9 |
| 5 | `getAggregateBUR(periodId)` | AVAILABLE / INSUFFICIENT | `AGGREGATE_BUR`; values = `[bur]` **consumed verbatim — never recalculated** (Contracts §6.3) | period-scoped; sourceEntityId null | Period-level: no per-record revision — staleness via constituent budget revisions (#1) | null+INSUFFICIENT → non-AVAILABLE item, detail "zero aggregate budget / no eligible categories" | Q1; D4 BOF gap (ARCHITECTURE §8) untouched here |
| 6 | `getActiveBudgetCategories()` | AVAILABLE | `ACTIVE_BUDGET_CATEGORIES`; non-numeric fields (name, parentId, parent/child, priorityRank) in retrievalDetail or fixed slots (PROPOSED: values `[priorityRank or null]`, strings in detail) | categoryId | `getLatestRevisionId("BudgetCategory", categoryId)` | Deactivated/deleted categories absent from result (L5) — assembler records family-level coverage, not per-category statuses | Q1 |
| 7 | `resolveBudgetCategory(transactionCategoryId, date)` | AVAILABLE / not-expressible | `CATEGORY_MAPPING`; values empty; detail = resolved budget category ID or "unmapped (BR-20)" | mapping is date-windowed; no record ID exposed → sourceEntityId null | `getLatestRevisionId("CategoryMapping", mappingId)` — **not derivable through the boundary** (the interface returns only the resolved category string) → mapping staleness verified at family level only | null result preserved as unmapped, never fabricated | Q1; possible Q6 enhancement (expose mapping ID) |
| 8 | `getTriggeredAlertIds(periodId)` | — | **NOT MAPPED in WP06-02** (see §8) | — | — | Omitted: `BUDGET_ALERTS` requests yield a RetrievalIssue "alert contract unverified (WP06-01 C1)" until Fawwaz confirms Q2 | **Q2 gating** |
| 9 | `getLatestRevisionId(entityType, entityId)` | — | `SOURCE_REVISIONS` family; values empty; sourceEntityId = entityId; detail = entityType + latest revision ID or "null = no recorded change" | per entity | this IS the revision query | null handled per confirmed F2 semantics — **no invented meaning** | **Q5 gating for completeness claims** |
| 10 | `addChangeListener` | — | **Not consumed in WP06-02.** Poll-based verification is the correctness mechanism (§7); listener registration is deferred to a later increment if Q3 agrees push is wanted | — | — | — | Q3 |

Aggregate slots into `AssessmentInput.Builder` from this adapter: `aggregateEligibleMonthlyBudgets` (from #5 or aggregate of #1 per Contracts §6.3 — F2's own aggregate is authoritative), `overrunCategoryMonths` / `eligibleBudgetedCategoryMonths` (from #4 set — **D4 BOF "eligible complete category-month" definition is BLOCKED**; until defined, these slots stay at their default MISSING status, which truthfully yields BOF INSUFFICIENT_DATA rather than a wrong score).

## 6. Status and Exception Propagation

Five categories, never collapsed (WP05 contract; Contracts §8):

| Category | Carrier in this design | Example |
|---|---|---|
| 1. Source status | `EvidenceItem.sourceStatus` (F2 vocabulary, verbatim) + later `SourceReference` lifecycle (CURRENT/…) | F2 `MISSING` budget |
| 2. Retrieval/processing status | `RetrievalIssue` + `retrievalDetail` | unknown period; alert contract unverified |
| 3. Domain assessment status | `AvailabilityStatus` / `DomainStatus` on Builder slots and results | `INSUFFICIENT_DATA` BOF |
| 4. Operation outcome | WP06-05 `AdvisoryOperationOutcome` (out of scope here) | computed-not-persisted |
| 5. Exception | WP05 exception set only — **no new exception classes introduced** (constraint honoured) | `StateIntegrityException` |

**`UNAVAILABLE` analysis (required):** F2's `SourceStatus.UNAVAILABLE` (unknown period; incomplete utilisation data) has no `AvailabilityStatus` equivalent. Design rule: `UNAVAILABLE` **remains a retrieval-state**, carried in `sourceStatus` verbatim with `retrievalDetail` preserving the reason. Conversion to an `AvailabilityStatus` happens exactly once, at `AssessmentInput` construction, under the WP05-authorised mapping: retrieval-unreachable evidence → `MISSING` (never-known) or `INSUFFICIENT` (known-incomplete), chosen per family and documented in the adapter; the reason string survives in the outcome disclosure. It is **never** mapped to `AVAILABLE`, never to zero, never silently dropped (Contracts §11; WIX1002 §5.6). RECOMMENDATION: do not extend `AvailabilityStatus` with an `UNAVAILABLE` value — that would alter the approved WP-02 vocabulary for a transport-level distinction; owner to confirm.

**Exception behaviour:** the adapter catches nothing except what it must translate at the seam. F2 exceptions are all unchecked `BudgetPlannerException` subtypes — since the adapter calls only read methods that on `origin/main` throw none for read paths (fail-closed guards are on write paths; `requireReady`-style guards live in F1), the expected behaviour is return-value-based statuses. If an F2 runtime exception nonetheless escapes a read, the adapter lets it propagate **unchanged** to the application layer rather than swallowing it (WP05 rule: exceptions keep identity). `StateIntegrityException` and existing `IllegalStateException` from WP04 persistence paths are untouched — WP04 exception contracts are **not** migrated (constraint; WP05 decision). No `AdvisoryValidationException` is raised inside the retriever; it belongs to the façade boundary for external input.

## 7. Revision and Staleness Design (poll-based correctness)

1. **Capture:** every AVAILABLE `EvidenceItem` with a non-null `sourceEntityId` gets a `getLatestRevisionId(entityType, entityId)` query at capture time; the (entityType, entityId, revisionId) triple is retained by the assembler (WP06-04).
2. **Verify:** at currentness-check time (before a new assessment, before relying on a stored snapshot), re-query each triple; a **changed, non-null** latest revision ⇒ captured evidence is stale ⇒ F3 marks the corresponding SourceReference `SOURCE_MODIFIED` via the existing WP04 D-6 transition machinery; the assessment re-fetches or excludes per FA-AC-04.
3. **Null semantics:** `null = no change recorded since capture (still current)` **only if** Fawwaz confirms that every relevant F2 mutation appends a revision (WP06-01 Q5). Until confirmed, null is treated as "currentness unproven", not "current": the design therefore treats Q5 as a **completeness condition** — no claim of full staleness protection is made before confirmation, and snapshots assessed under unproven currentness are disclosed as such.
4. **Notifications best-effort only:** `addChangeListener` is not consumed for correctness (WP06-01 C2 — zero production call sites). If Q3 later agrees push delivery, it becomes an optimisation that can only trigger *earlier* re-verification, never substitute for the poll.
5. **N+1 analysis:** verifying N captured entities costs N `getLatestRevisionId` calls, each an append-order scan of F2's revision store (O(R) per call ⇒ O(N·R) worst case). At student-project scale (N ≈ tens, R ≈ hundreds) this is microseconds-to-milliseconds and **acceptable**; it is also the only mechanism that does not require F2 changes. Documented limitation, not a defect; a per-row revisionId on F2 DTOs (WP06-01 Q6b) would reduce it but expands the frozen contract — deferred.

## 8. Alert Handling (per WP06-01 C1)

- `getTriggeredAlertIds` is **not consumed** by WP06-02: the implementation currently returns acknowledged alerts contrary to its Javadoc, and F3 has no boundary-respecting way to filter. A `BUDGET_ALERTS` entry in an `EvidenceRequest` therefore produces `RetrievalIssue("BUDGET_ALERTS", "Alert contract unverified — WP06-01 Q2 pending")` and zero alert items. Alert-derived insight context is **omitted, truthfully disclosed as unavailable** — never approximated, never sourced from F2 stores directly (boundary discipline).
- **Exact future consumption point:** once Fawwaz confirms and ships the one-line fix (only `Status.NEW` returned) and Khairul signs the contract, `F2EvidenceAdapter` gains the mapping in row 8 of §5: alert IDs → `BUDGET_ALERTS` items (`sourceEntityId` = alert ID, values empty, detail = "unacknowledged alert"), consumed by WP06-04/WP-07 insight composition. The interface shape (`EvidenceFamily.BUDGET_ALERTS`) exists from day one, so enabling it is a mapping addition, not a contract change.

## 9. `AssessmentInput` Construction Flow (WP06-04 preview, constraints honoured)

1. Operation specifies its `EvidenceRequest` (minimum families per ARCHITECTURE §8 D1–D4).
2. `retrieve` returns items + issues; assembler validates: every required family is represented (items or a disclosed issue) — an unrepresented family aborts before building (Contracts §7.3).
3. Per-item currentness poll (§7); stale items either re-fetched or downgraded to `STALE` evidence status.
4. Builder slots filled **only** from verbatim captured values with the mapped `AvailabilityStatus`; slots with no trustworthy evidence remain at Builder default `MISSING` — no defaults fabricated (spec §19.1; Contracts §5.3).
5. `build()` executes WP-02's all-or-nothing invariant validation. A failure means **no** `AssessmentInput` object exists — nothing partial can reach scoring or persistence.
6. Only after a valid `AssessmentInput` exists does the WP04 coordinator create the snapshot (source references, captured values, period). Existing WP02/WP04 public contracts are reused unmodified; the assembler is new code behind them.

## 10. Test Design Matrix (not implemented)

| # | Test | Expected outcome | Contract protected |
|---|---|---|---|
| T1 | F2 budget row absent → `MONTHLY_BUDGETS` item with null value, source status MISSING | Value null; downstream Builder slot `MISSING`, never 0.00 | Contracts §6.4; BR-06 |
| T2 | Explicit RM0 budget (`zeroSpendingBudget`) → AVAILABLE item with 0.00 + zero-flag slot set | Distinguishable from T1 in both status and flag | F2 spec §12.1 vs §12.2; scenario3 |
| T3 | `INCOME_ALLOCATIONS` item exposes `[target, actual, overAllocated]` | Three distinct slots, order fixed | F2 spec §20.8 |
| T4 | Aggregate BUR consumed verbatim | Adapter output equals F2 `getAggregateBUR` value bit-for-bit; adapter contains no BUR arithmetic (source inspection test) | Contracts §6.3 |
| T5 | `getUtilisation` with `dataComplete=false` | `UNAVAILABLE` source status preserved, numerics null, RetrievalIssue or detail present | F2 spec §14.9; §7.3 step 4 |
| T6 | `resolveBudgetCategory` returns null (unmapped) | Item detail "unmapped", no fabricated category | BR-20; supporting test parity |
| T7 | Unknown period on #1/#2/#5 | RetrievalIssue with reason; no items presented as valid | §7.3 step 4; §11 |
| T8 | Revision ID changed since capture | Evidence marked stale; `SOURCE_MODIFIED` transition via WP04 mechanism | Contracts §8.5; FA-AC-04 |
| T9 | Revision ID unchanged | Evidence remains current; no spurious stale marking | §6.5 |
| T10 | Revision ID null (pre-Q5-confirmation mode) | Treated "currentness unproven" per confirmed semantics — test pins whatever F2 confirms; no invented meaning | Q5 |
| T11 | `BUDGET_ALERTS` requested | RetrievalIssue "unverified contract"; zero alert items | WP06-01 C1 policy |
| T12 | Retrieval/validation failure mid-assembly | No `AssessmentInput` instance; no snapshot; no in-memory state change | §6.4/6.5 atomicity; WP-02 builder |
| T13 | Reflection over `F2EvidenceAdapter` public surface | No set/mutate/save method; holds `F2ReadAdapter` interface only, never `BudgetPlannerService` | IA §6.3; scenario7 parity |
| T14 | Source scan of adapter package | No `java.util` collection types; exact-size arrays only | WIX1002 §4.2 |

All tests JUnit 5, following existing advisor test conventions; fixture adapter implements `Feature3EvidenceRetriever` for orchestration tests (ARCHITECTURE §4.3 polymorphism note).

## 11. Unresolved Dependencies and Owner Decisions

| # | Dependency | Blocks | Owner |
|---|---|---|---|
| U1 | **WP06-01 Q1** — joint contract freeze of `F2ReadAdapter` | WP06-02 implementation start | Fawwaz + Khairul |
| U2 | **WP06-01 Q2** — alert fix or approved omission policy | Alert-derived insights only (design already omits) | Fawwaz; Khairul approves omission |
| U3 | **WP06-01 Q3** — poll-vs-push currentness agreement | None (poll is the design); affects C2 resolution | Fawwaz + Khairul |
| U4 | **WP06-01 Q5** — revision coverage per F2 mutation incl. DELETE | Strength of staleness claims; T10 pinning | Fawwaz |
| U5 | Shared `id_counters.txt` schema conflict (D-3) | F3 ID allocation alongside F2 writes — not this retrieval design, but WP06-04 snapshot capture consumes F3 IDs | Cross-owner |
| U6 | `AvailabilityStatus` extension question (§6): keep vocabulary as-is (RECOMMENDATION) vs add UNAVAILABLE | WP06-02 mapping implementation | Khairul |
| U7 | BOF "eligible complete category-month" definition (ARCHITECTURE §8 D4, BLOCKED) | `overrunCategoryMonths`/`eligibleBudgetedCategoryMonths` slots stay MISSING → BOF INSUFFICIENT_DATA until resolved | Fawwaz + Khairul |
| U8 | Slot-encoding choice for `MonthlyBudgetInfo.zeroSpendingBudget` and `CategoryInfo` strings (§5 rows 1/6: numeric slot vs retrievalDetail) | Minor; fix at WP06-02 start | Khairul |

## 12. Implementation Readiness Verdict

**READY WITH CONDITIONS.** The contract, mapping matrix, propagation rules, staleness mechanism, alert policy and construction flow are fully specified against inspected sources; no design change is required by any open dependency. Conditions: U1 (contract freeze) gates implementation start; U4 gates staleness-completeness claims; U6/U8 are owner picks that take minutes once approved. WP06-02 implementation may begin immediately after U1 sign-off.

---
*Read-only design task complete. No Java source, tests, or approved documents created or modified (this report only); working tree preserved; no Git operations. Stopping per the stop condition — WP06-02 implementation, WP06-03 and WP06-04 not begun.*

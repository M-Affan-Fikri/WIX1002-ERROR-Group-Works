# WP06-01 — F2 Adapter Joint Review Report
**Task Type:** READ-ONLY technical contract review · **Review target:** F2-F3 read-only adapter on `origin/main`
**Prepared for:** Khairul — Feature 3 Owner · **Verdict: ACCEPTABLE WITH CONDITIONS**

---

## 1. Executive Verdict

Feature 3 can safely consume `F2ReadAdapter` **after specified conditions are resolved**. The adapter's core semantics are sound and contract-aligned: explicit source statuses on every record, absent-budget ≠ zero-budget, target ≠ actual, read-only-by-construction, provenance on every fact, and a revision-ID staleness mechanism. No material incompatibility was found that prevents adoption.

Three conditions must be resolved before WP06-02 compiles F3 against it:

- **C1 (defect):** `getTriggeredAlertIds` returns all alerts for a period, including acknowledged ones — contradicts its own Javadoc. Smallest correction is one status filter line, owned by Fawwaz.
- **C2 (inert mechanism):** `notifySourceChange` is never invoked by any F2 service on `origin/main` — change notifications are wired in tests only. F3's staleness detection would silently never fire in production.
- **C3 (proposal status):** the interface is explicitly PROPOSAL-labelled; adoption requires Fawwaz's sign-off on the frozen signatures plus the six review questions in §8.

Additionally, four **accept-as-documented** behaviours (order instability, single listener, missing period-listing method, revision-ID-only granularity) need explicit F3-side handling decisions rather than F2 changes.

## 2. Repository and Source Provenance

| Item | Value |
|---|---|
| Branch during review | `feat/f3-core-foundation` @ `2b8b51d` (unchanged; no branch/merge/pull actions) |
| Review source ref | `origin/main` @ `6cf038e` (read-only via `git show origin/main:...`; nothing merged) |
| `F2ReadAdapter.java` | `src/main/java/com/errorocc8/smartsttudentbudgettracker/budgetplanner/integration/F2ReadAdapter.java` (178 lines) — introduced `8777f01`, present in `6cf038e` |
| `DefaultF2ReadAdapter.java` | same package (216 lines) — introduced `8777f01`, present in `6cf038e` |
| Tests | `src/test/java/.../budgetplanner/F2F3IntegrationBoundaryTest.java` (259 lines, 9 tests: scenario1–8 + supporting) |
| Consumer evidence | `getTriggeredAlertIds` and `addChangeListener` have **no callers anywhere in `origin/main` source** (`git grep` across the tree returned zero hits outside the adapter and its test) — the F2-side notification hook `notifySourceChange(...)` likewise has zero production call sites; the only invocation is the test itself (`F2F3IntegrationBoundaryTest` line 186). |
| Working tree preserved | Yes — the pre-existing owner items (`INTEGRATION_ACCEPTANCE_CRITERIA.md` staged correction, untracked `advisor/package-info.java`, TP-01/TP-01A reports) and the three deleted-in-worktree service files flagged at review start were left untouched. |

**Classifications used below:** APPROVED = normative text in approved docs; EXISTING = F2 implementation as found; PROPOSED = self-labelled proposal awaiting joint review; RECOMMENDATION = my analysis requiring owner approval.

## 3. Adapter Method Inventory (12 methods + 1 internal hook)

All array-returning methods return exact-size plain arrays (no Collections), consistent with project constraints. All statuses come from `F2ReadAdapter.SourceStatus { AVAILABLE, MISSING, INSUFFICIENT, STALE, UNAVAILABLE, NOT_APPLICABLE }`.

| # | Method | Returns | Empty/missing behaviour | Ordering | Revision info | Exceptions |
|---|---|---|---|---|---|---|
| 1 | `getMonthlyBudgets(String periodId)` | `MonthlyBudgetInfo[]` | One row **per active child category** — absent budgets appear as `MISSING` rows with `plannedAmount == null`, never fabricated RM0 | Active-children iteration order = F2 store append order, **not priority rank** — unspecified/unstable | None on rows (use method 10) | None; unknown period handled as UNAVAILABLE |
| 2 | `getMonthlyBudget(periodId, categoryId)` | `MonthlyBudgetInfo` | Unknown period → `UNAVAILABLE` (budgetRecordId null); no budget row → `MISSING`; explicit RM0 → `AVAILABLE` + `zeroSpendingBudget=true` | n/a | None | None |
| 3 | `getIncomeAllocations(periodId)` | `IncomeAllocationInfo[]` | Same active-children shape; absent allocation → `MISSING` row (all amounts null) | Active-children store order | None | None |
| 4 | `getIncomeAllocation(periodId, categoryId)` | `IncomeAllocationInfo` | Absent → `MISSING` with null target/actual/overAllocated | n/a | None | None |
| 5 | `getUtilisation(periodId, categoryId)` | `UtilisationInfo` | `dataComplete=false` → `UNAVAILABLE` with null numerics; `utilisationPercent` null for zero/unbudgeted | n/a | None | None |
| 6 | `getAggregateBUR(periodId)` | `AggregateBURInfo` | Zero aggregate budget / no eligible categories → `bur=null`, `INSUFFICIENT` — never silent zero | n/a | None | None |
| 7 | `getActiveBudgetCategories()` | `CategoryInfo[]` | Filters to `active` only (parents+children); inactive/deleted categories are absent, not status-flagged | Store order | None | None |
| 8 | `resolveBudgetCategory(transactionCategoryId, date)` | `String` or null | Unmapped → null (never fabricated) | n/a | None | None |
| 9 | `getTriggeredAlertIds(periodId)` | `String[]` | **DEFECT — see §5** | Store order | Alert id only | NPE-risk noted in §5.3 |
| 10 | `getLatestRevisionId(entityType, entityId)` | `String` or null | null = "no change recorded since capture (still current)" | Append-order scan, last match wins | This IS the revision mechanism | None |
| 11 | `addChangeListener(Consumer<ChangeNotification>)` | void | Single-listener slot; later registration silently replaces earlier | n/a | Via notifications | None |
| 12 | *(internal, not on interface)* `notifySourceChange(...)` | void | No-op when no listener | Monotonic `sequence` | Carries revisionId | None |

**Entity-type vocabulary** for methods 10/11 (from `BudgetPlannerService.entityTypeOf`, verified): `"CategoryBudget"`, `"IncomeAllocation"`, `"BudgetCategory"` (fallback: class simple name).

## 4. Feature 3 Contract Compatibility Matrix

| Adapter element | F3 approved requirement | Verdict | Basis |
|---|---|---|---|
| `SourceStatus` enum | Availability vocabulary incl. MISSING ≠ zero (Contracts §2.4, §6.4; F3 BR-06) | **Compatible** | Values map 1:1 onto F3 `AvailabilityStatus` except `UNAVAILABLE` (see D-2) |
| `MonthlyBudgetInfo` | §6.2 Monthly Budgets; absent ≠ zero | **Compatible** | `plannedAmount null + MISSING` vs `AVAILABLE + zeroSpendingBudget` preserves §12.1/§12.2 distinction; pinned by scenario3 test |
| `IncomeAllocationInfo` | §6.2; spec §20.8 target/actual distinct | **Compatible** | Separate fields; `overAllocated` precomputed |
| `UtilisationInfo` | §6.2 Budget Utilisation — F3 must not recompute | **Compatible** | Uses F2's authoritative `computeUtilisation`; incomplete data surfaced explicitly |
| `AggregateBURInfo` | §6.3 BUR definition; F3 dependency D3 | **Compatible** | Delegates to F2's approved calculation; null+INSUFFICIENT preserves "not computable" |
| `CategoryInfo` | §6.2 Budget Categories | **Compatible** | Provenance-stamped; priorityRank child-only |
| `resolveBudgetCategory` | §6.2 Category Mappings | **Compatible** | Historical validity windows honoured; null = Unassigned (BR-20) |
| Read-only discipline | IA §3.3, §6.3; Contracts §13.5 | **Compatible** | Wraps service only; no setters/stores; pinned by scenario7 reflection test |
| Source vs processing status | Contracts §8 | **Compatible** | Reports source status only, by explicit design |
| Snapshot provenance | Contracts §10.2; F3 §19.3 | **Compatible** | Stable record/period/category IDs + revision IDs feed F3 `SourceReference` and WP-04 snapshots |
| **`getTriggeredAlertIds`** | §6.2 Budget Monitoring | **Defective — C1** | Implementation ignores `BudgetAlert.Status`; acknowledged alerts leak through |
| **Change notification** | §6.5 revision traceability; F3 currentness reassessment | **Incomplete — C2** | Extension point exists; nothing fires it in production |
| **Missing method: period listing** | §6.2 "Income Allocation Plans" | **Gap — D-4** | No way to enumerate `BudgetPeriod`s through the boundary; F3 must be handed a periodId by its caller (GUI), which may be acceptable — needs decision |
| **Granularity: revision per record only** | §7.3 step 6 stale/modified detection | **Adequate with care — D-5** | Whole-period/whole-store changes must be detected per-record; F3 snapshots capture per-entity revision IDs (WP-04 already does) |

## 5. Triggered-Alert Defect Investigation (C1)

1. **Actual behaviour:** `DefaultF2ReadAdapter.getTriggeredAlertIds` iterates `service.getAlerts().all()` and returns every alert whose `budgetPeriodId` matches — **including `ACKNOWLEDGED` alerts**.
2. **Documented intent:** interface Javadoc — "Triggered (unacknowledged) alert ids for a period, for F3 insight context." `BudgetAlert` has `enum Status { NEW, ACKNOWLEDGED }` with `acknowledge()` (model line 12/60), so the intended filter is implementable and is clearly what F2 intended.
3. **Does F3 need only unacknowledged?** RECOMMENDATION: yes — F3 insights must not repeatedly report already-acknowledged budget warnings (F3 §18.1: acknowledged insights are terminal states; recurrence requires a new InsightID). A fresh "BUR exceeded" advisory derived from an acknowledged alert would be duplicate noise and could mislead the FHS-context display.
4. **Impact if uncorrected:** moderate, not blocking: F3 could post-filter by re-querying — but the boundary exposes no alert-status read, so F3 **cannot** filter itself without either (a) an F2 fix, or (b) leaking F2 internals. Any F3 workaround would violate boundary discipline. It does not corrupt assessment math (alerts are context-only for insights), so it is a condition, not a blocker.
5. **Smallest correction and ownership:** in `DefaultF2ReadAdapter.getTriggeredAlertIds`, add `if (a.getStatus() == BudgetAlert.Status.NEW)` to the existing filter (or `!= ACKNOWLEDGED`); one line, plus one test asserting acknowledged alerts are excluded. **Owned and approved by Fawwaz** (F2 code); F3 owner sign-off on the behaviour contract. `BudgetAlertStore` presumably needs no change since alerts are only ever appended with NEW status — Fawwaz confirms. **Not implemented here.**

Secondary defect risk found while investigating: `a.getBudgetPeriodId()` is dereferenced without a null guard inside the loop; if any alert can be constructed without a period, this throws NPE. Fawwaz to confirm alerts are always period-scoped (§8 Q4).

## 6. Data Integrity and Lifecycle Assessment

**Provided by the adapter (sufficient):**
- Unavailable vs valid-zero: fully covered (`MISSING` row vs `AVAILABLE` + `zeroSpendingBudget=true`; null BUR vs computed BUR; null utilisation percent for zero/unbudgeted). This is the adapter's strongest property and is test-pinned (scenario2, scenario3, scenario4).
- Stale/changed source data: per-entity via `getLatestRevisionId` comparison against snapshot-captured revision IDs — maps directly onto F3's D-6 SOURCE_MODIFIED transitions (WP-04) and Contracts §8.5 (captured values never rewritten; status flips instead).
- Deleted records: `BudgetRevision.ChangeType.DELETE` creates a revision row, so `getLatestRevisionId` changes even for a deleted entity — detectable. **Caveat:** the revision exists only if F2 records deletions as revisions for that entity type; verified for `FinancialRecord` subtypes via `ChangeGroup.add`. Fawwaz confirms DELETE coverage per entity type (§8 Q5).
- Incomplete ≠ complete: `UtilisationInfo.dataComplete=false` → `UNAVAILABLE`; `AggregateBURInfo` null+INSUFFICIENT.

**Not provided (F3 must handle or request):**
- **L1 — No notifications fire in production (C2).** The adapter's staleness design assumes push; reality is pull-only. F3's reliable staleness check must therefore be *poll at assessment time* (`getLatestRevisionId` re-query), treating listener delivery as best-effort enhancement. RECOMMENDATION: design WP06-02/EvidenceAssembler to poll; do not depend on `addChangeListener` for correctness.
- **L2 — No row-level revision IDs inside returned records.** Arrays from methods 1/3/7 carry no revision column; F3 must issue method-10 calls per entity to detect staleness (N+1 pattern; acceptable at student-project scale; alternative: F2 adds revisionId to DTOs — optional enhancement, §8 Q3).
- **L3 — No period listing (D-4).** F3 cannot discover periods; caller must supply periodId.
- **L4 — Ordering unspecified.** Methods 1/3/7 return store order, not priority rank; F3 must sort itself via `CategoryInfo.priorityRank` when priority order matters (e.g. advisory presentation). Do not assume stability of store order across loads.
- **L5 — Active-only filtering hides lifecycle.** Deactivated/deleted categories vanish from methods 1/3/7 results rather than appearing with a status; historical snapshots referencing them must tolerate the absence (F3 WP-04 snapshots already keep captured values — compatible).
- **L6 — No deletion tombstones for entities never revised.** Only revision-tracked entities are detectable as changed (see Q5).

## 7. Discrepancy Register

| # | Finding | Severity | Resolution owner |
|---|---|---|---|
| C1 | `getTriggeredAlertIds` ignores acknowledgement status (defect vs own Javadoc) | Medium | Fawwaz (one-line fix + test) |
| C2 | `notifySourceChange` never invoked by F2 services — notifications inert in production | High (for push design) / Low (if F3 polls) | Fawwaz (wire hook) or Khairul (accept poll-based design) |
| C3 | Interface + implementation are PROPOSAL-labelled; not an approved contract | Governance | Fawwaz + Khairul joint sign-off |
| D-1 | `UNAVAILABLE` source status has no direct F3 `AvailabilityStatus` equivalent | Low | Khairul — map to MISSING/INSUFFICIENT with reason preserved (WP-05 authorised mapping); no F2 change |
| D-2 | Missing period-listing method on the boundary | Low | Fawwaz (add method) or Khairul (caller supplies periodId) |
| D-3 | Row-level revision IDs absent from DTOs (N+1 staleness queries) | Low | Fawwaz (optional enhancement) or Khairul (accept N+1) |
| D-4 | DTO array ordering unspecified (store order, not priority) | Low | Khairul — F3 sorts via priorityRank; note contract |
| D-5 | `getTriggeredAlertIds` NPE risk if an alert lacks a period | Low | Fawwaz confirm invariant |
| D-6 | Single-listener `addChangeListener` silently replaces prior listener | Low | Fawwaz (multi-listener) or Khairul (single F3 consumer documented) |

## 8. Questions Requiring F2 Owner (Fawwaz) Confirmation

*Prepared for the joint review. Nothing herein is agreed or approved by Fawwaz yet; each question states method, observed vs expected behaviour, why it matters to F3, proposed resolution, and approver.*

**Q1 — Freeze the adapter contract (C3).** *Involved:* `F2ReadAdapter` (all 11 public methods + 6 records + enum). *Observed:* PROPOSAL-labelled. *Expected:* approved frozen contract for F3 to compile against. *Why:* WP06-02 builds F3's `Feature3EvidenceRetriever` directly on these signatures; churn after that is costly. *Proposed resolution:* joint review of this report; Fawwaz promotes the interface to agreed status (or amends it per Q2–Q6); Khairul approves the frozen shape. *Approver:* Fawwaz + Khairul.

**Q2 — Alert filtering fix (C1).** *Involved:* `getTriggeredAlertIds(String)`. *Observed:* all alerts returned incl. acknowledged. *Expected:* only `Status.NEW` alerts, per the method's own Javadoc. *Why:* F3 insights must not regenerate advisories from acknowledged alerts (F3 §18.1); F3 cannot filter without breaking the boundary. *Proposed resolution:* Fawwaz adds the status filter + regression test; alert semantics remain F2-owned. *Approver:* Fawwaz (code), Khairul (contract).

**Q3 — Notification wiring reality (C2).** *Involved:* `notifySourceChange` hook + `addChangeListener`. *Observed:* zero production call sites on `origin/main`; notifications fire only in the boundary test. *Expected (F3):* either F2 services call the hook after successful source changes, or F3 relies on poll-based `getLatestRevisionId` checks. *Why:* determines whether F3 currentness reassessment is push- or pull-driven; F3 §16.2 step on currentness and Contracts §6.5 depend on a working mechanism. *Proposed resolution:* agree poll-based as the guaranteed mechanism (F3-owned, no F2 change) with the hook as best-effort; or Fawwaz wires the hook into his service write paths. *Approver:* Fawwaz + Khairul.

**Q4 — Alert invariants.** *Involved:* `getTriggeredAlertIds` loop (`a.getBudgetPeriodId().equals(...)`). *Observed:* no null guard. *Expected:* confirmation that every persisted `BudgetAlert` has a non-null `budgetPeriodId`. *Why:* an NPE inside a read-only boundary violates the "reads never fail unexpectedly" expectation F3 will rely on. *Proposed resolution:* Fawwaz confirms the invariant or adds a guard. *Approver:* Fawwaz.

**Q5 — Revision coverage per entity type.** *Involved:* `getLatestRevisionId(entityType, entityId)`. *Observed:* entity types `CategoryBudget` / `IncomeAllocation` / `BudgetCategory` confirmed via `ChangeGroup.entityTypeOf`. *Expected:* confirmation that every F2 mutation of these types (incl. DELETE and RESTORE) appends a revision, so null-vs-changed comparison is reliable; and whether budget-period mutations (activate/close) are tracked under some entity type. *Why:* this is F3's sole staleness signal for F2 evidence; gaps mean silent undetected modification. *Proposed resolution:* Fawwaz enumerates the covered mutation set; F3 documents any uncovered ones as undetectable. *Approver:* Fawwaz.

**Q6 — Optional boundary enhancements.** *Involved:* (a) period-listing method (D-2); (b) per-row revisionId on `MonthlyBudgetInfo`/`IncomeAllocationInfo` (D-3); (c) multi-listener support (D-6). *Observed:* none exist. *Expected:* decision whether now, later, or never. *Why:* each reduces F3-side workaround complexity but expands the frozen contract. *Proposed resolution:* decide at the joint review; default RECOMMENDATION — (a) defer (caller supplies period), (b) defer (accept N+1), (c) document single-consumer assumption. *Approver:* Fawwaz + Khairul.

## 9. Recommended Resolution per Finding (F3-side, for owner approval)

1. **Adopt the adapter as F3's F2 dependency** after Q1 sign-off — do not build an alternative F2 read path; duplicating it would create a second truth surface.
2. **Poll-based staleness:** F3's evidence assembler re-queries `getLatestRevisionId` for every captured reference at assessment time; treat notifications as enhancement only. This removes C2 as a blocker even if Fawwaz does not wire the hook.
3. **Alert context:** treat `getTriggeredAlertIds` output as unacknowledged-only *after* Q2 is fixed; until then, F3 omits alert-derived insight context rather than consuming over-broad data (truthful omission beats false context).
4. **`UNAVAILABLE` mapping (D-1):** F3 maps it per the WP-05 propagation contract — retrieval-state, preserved as reason, evidence treated as missing/insufficient; never zero, never success.
5. **Ordering (D-4):** F3 sorts `CategoryInfo[]` by `priorityRank` where order matters; never rely on store order.
6. **Two-of-four threshold:** this report and all F3 analysis use the owner-corrected two-of-four FHS eligibility rule (F3 spec §3.5; Contracts §7.4). The stale three-of-four wording is not referenced anywhere in F3 work.

## 10. Readiness Verdict and Remaining Blockers

**ACCEPTABLE WITH CONDITIONS.** No material contract incompatibility; the adapter is contract-aligned, read-only, and well-tested. Conditions before WP06-02 implementation begins:
1. Q1 joint sign-off freezing the contract (gating).
2. Q2 alert fix or F3-side omission decision (gating for insight features only).
3. Q3 poll-vs-push agreement (gating for currentness design; the poll recommendation removes the hard dependency).
4. Khairul's approval of F3-side resolutions 1–5 above.

**Non-blockers carried forward:** D-1..D-6 mapping/granularity decisions; the previously flagged working-tree state (staged IA-F123-08 correction; untracked `package-info.java`; the deleted-in-worktree `AIHelper.java`/`AIServiceException.java`/`AIHelperTest.java`/F2 design doc observed at review start — owner attention required, untouched by this review).

---
*Read-only review complete. No source, test, or approved-document files modified; working tree preserved; no Git actions. Stopping per the stop condition — WP06-02 not begun.*

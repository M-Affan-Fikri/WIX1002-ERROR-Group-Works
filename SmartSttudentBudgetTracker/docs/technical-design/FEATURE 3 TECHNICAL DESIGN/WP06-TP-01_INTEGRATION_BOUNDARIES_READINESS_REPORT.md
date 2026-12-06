# WP06-TP-01 — Integration Boundaries Readiness Report
**Feature:** Feature 3 — Financial Advisor · **Work Package:** WP-06 · **Task:** READ-ONLY technical planning
**Prepared for:** Khairul — Feature 3 Owner · **Status:** Awaiting owner review. Nothing implemented; no approved document edited.

---

## 0. Git and Repository Context (required initial report)

| Item | Value |
|---|---|
| Current branch | `feat/f3-core-foundation` (authorised workstream; no branch created/switched) |
| HEAD | `2b8b51d feat(f3): establish validation and exception foundation` |
| Working tree | One untracked file: `advisor/package-info.java` (WP05-02 propagation contract). Preserved untouched. |
| WP-05 commit status | `AdvisoryValidationException`, `StateIntegrityException` and `Wp05ExceptionContractTest` are **committed** in `2b8b51d`. **`package-info.java` is NOT committed** — owner action needed. |
| F1/F2 currency | Local `main` = `origin/main` = `6cf038e`. The F3 branch forked at `158f67d`; `main` carries 29 later commits including Feature 2's backend (PR #23, Fawwaz) and `8777f01 feat(budget-planner): add F2-F3 read-only boundary`. **F1/F2 latest code is NOT on the F3 branch** and was inspected read-only via `git show main:<path>`. Not merged, per instruction. |

**Document inventory (all read from working tree unless noted):**

| Document | Version/Status | Path | Notes |
|---|---|---|---|
| FEATURE_3_FINANCIAL_ADVISOR.md | v1.0 APPROVED | `docs/specifications/` | functional baseline |
| FEATURE_3_ARCHITECTURE.md | v1.0 APPROVED | `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/` | `Feature3EvidenceRetriever` PROPOSED (§4.3) |
| CROSS_FEATURE_DATA_CONTRACTS.md | v1.0 APPROVED | `docs/integration/` | §5/§6/§7 read scope; §9 action contract; §12 defers all DTOs |
| INTEGRATION_ARCHITECTURE.md | v1.0 APPROVED | `docs/integration/` | §3 ownership, §6 exchange restrictions, §11 shared persistence |
| FEATURE_1_FINANCIAL_TRACKER.md | v1.0 APPROVED | `docs/specifications/` | §22.7 debt cross-feature rules |
| FEATURE_2_BUDGET_PLANNER.md | v1.0 APPROVED | `docs/specifications/` | §18 F1 integration; no F3-facing export API defined |
| INTEGRATION_ACCEPTANCE_CRITERIA.md | APPROVED (contains the stale 3-of-4 wording — §5 of this report) | `docs/integration/` | IA-F23-01..08 cited by F2's adapter |
| SHARED_ID_COUNTER_CONTRACT_DRAFT.md | **DRAFT — not approved** | `docs/technical-design/` (on `main`; absent from F3 branch's docs view) | F1's proposal; 8 open questions |

---

## 1. Existing Integration Inventory (WP06-A)

Classification legend: **IV** = IMPLEMENTED AND VERIFIED (tested) · **INV** = implemented, not integration-verified · **PI** = partially implemented · **NI** = not implemented · **BXD** = blocked by external dependency.

| # | Item | Status | Evidence |
|---|---|---|---|
| A1 | F3 domain model + evidence carriers (`AssessmentInput`, `MetricResult`, `MnriResult`, `SourceReference`, results) | **IV** | WP-02, 117 tests; committed `03f9a3b` |
| A2 | F3 persistence/transaction foundation (codec, repositories, coordinator, WAL, IdCounterManager) | **IV** | WP-04, 178 tests across 10 classes; committed `14d8b15` |
| A3 | F3 exception foundation (`AdvisoryValidationException`, `StateIntegrityException`, propagation contract) | **IV** (15 tests) | `2b8b51d`; package-info untracked |
| A4 | F3-side retrieval interface (`Feature3EvidenceRetriever`) | **NI** | Named PROPOSED in ARCHITECTURE §4.3; signatures TBD per Contracts §12. No Java interface exists. |
| A5 | F1 read adapter for F3 | **NI** | No F1→F3 adapter anywhere. F1 has no outbound integration interface at all (its `F1ReadAdapter` in budgetplanner is F2's inbound adapter). |
| A6 | F2 read adapter for F3 (`F2ReadAdapter` + `DefaultF2ReadAdapter`) | **INV** — exists on `main`, PROPOSAL-labelled, pending joint review | `budgetplanner/integration/F2ReadAdapter.java`, `DefaultF2ReadAdapter.java`; 9 pinned behaviours in `F2F3IntegrationBoundaryTest` (scenario1–8 + supporting). 259 lines. |
| A7 | F2 change notification → F3 | **PI** | `addChangeListener(Consumer<ChangeNotification>)` exists but single-listener, dispatch mechanism "TBD"; `notifySourceChange` hook exists F2-internally. |
| A8 | `AssessmentInput` construction pathway from live F1/F2 data | **NI** | Builder exists and is validated (WP-02) but no code feeds it from adapters. |
| A9 | Shared ID counter interplay (F3 `IdCounterManager` ↔ F2 `IdCounterRepository` ↔ F1 draft) | **BXD** | Same file `data/id_counters.txt`; **three incompatible schemas coexist**: F2 rows `key|value|timestamp` with `#FORMAT=budgetplanner-txt` header; F1 draft proposes per-prefix `TXN`-style 4-digit; F3 `IdCounterManager` implements WP04-02D `#ID_COUNTERS|schemaVersion=1` + `name|lastUsedValue`. F3 prefixes `F3ASM`/`F3SNP` registered locally; F2 uses keys `category_counter`, `period_counter`, etc. F2's `nextId(entityKey, prefix)` is fail-closed on duplicate keys — **cross-schema read of the same file will fail closed on first contact**. This is the single largest integration blocker. |
| A10 | AIHelper boundary | **IV** | `service/AIHelper.ask(String)` throws checked `AIServiceException` (16 throw sites); 5 tests. Application-layer catch/fallback belongs to WP-06 orchestration — not yet present. |
| A11 | Cross-feature action boundary (ActionRequest, ResponseCode, ExecutionStatus) | **NI** (deferred WP-07 per owner decision) | Contracts §9 defines 8 minimum fields, exact classes TBD. |
| A12 | F3 persistence of snapshots carrying F1/F2 provenance | **IV** | WP-04 `AssessmentSnapshot`/`RelevantValues` encode SourceReferences and per-source statuses; D-6 transition machinery live in coordinator. |
| A13 | Cross-feature file boundary discipline | **IV** | F3 writes only `f3_*` files; verified by design and tests. |

---

## 2. Feature 1 Read Boundary (WP06-B)

F1 exposes services directly; there is **no integration-facing API** — F3 would read F1 service/store objects, which Contracts §6.3 forbids ("do not assume a consumer can access another feature's internal implementation"). Everything below is therefore **feasible but needs an adapter over existing public service methods** — no F1 changes are strictly required for reads.

### Data availability matrix (verified against `main` source, exact signatures)

| F3 evidence need (Contracts §5.2) | Exists? | F1 API (on `main`) | Gaps/risks |
|---|---|---|---|
| Income/expense transactions | Yes | `TransactionService.getAll() : Transaction[]`, `findById(String)`; `Transaction` = record(id `TXN-\d{4,}`, date LocalDate, description, amount BigDecimal(2dp), type INCOME/EXPENSE, categoryId, paymentMethod, notes, role STANDARD/REFUND/SAVINGS_INTEREST, relatedTransactionId) | Physical delete: `TransactionService.delete(id, confirmed)` removes rows — snapshot provenance must tolerate dangling IDs (F3 snapshots already keep captured values, satisfying Contracts §8.5). No lastModified per transaction → F3 cannot detect transaction modification by revision; only detectable via balance/recompute or F1 cooperation. **Requires owner/Amzar input** (see D-register). |
| Available balance | Yes | `AccountBookService.currentAvailableBalance(Transaction[])` and overload with `FinancialAdjustment[]`; base in `OpeningBalanceService.getOpeningBalance()` | Current-position value (as-of now), not historical — fine for ETIR/ESC context; must be stamped with as-of timestamp in snapshot. |
| Savings & liquid emergency savings | Yes | `SavingsService.getEmergencyBalance()`, `getUnallocatedBalance()`, `getTotalActualSavings()`, `getTargets()`, `getMovements()` | `SavingsMovement` records carry **no IDs** → cannot be SourceReferenced individually; reference at family level. `TransactionRole.SAVINGS_INTEREST` is unhandled in `FinancialSummaryService.calculate` (throws) — F3 must not call that method on unfiltered data. |
| Debt accounts | Yes | `DebtAccountService.getAll() : DebtAccount[]` record(id, category, accountName, notes, status OPEN/CLOSED/ARCHIVED, baselineOutstanding, currentOutstanding, balanceContext, createdDate, lastUpdatedDate) | No aggregate API; F3 sums. CLOSED exclusion per F1 spec §22.7. `balanceContext` is free text (BNPL balance basis still BLOCKED per ARCHITECTURE §7). |
| Outstanding debt | Partial | Only per-account `currentOutstanding()`; **no aggregate read** | F3 aggregation must exclude non-OPEN accounts; ODTI partial-calculation prohibition applies (Contracts §5.3). |
| Monthly commitments | Partial | `DebtCommitmentService.getAll()` record(id, debtAccountId, amount, **frequency: free String**, dueDate nullable, effectiveFrom, effectiveTo) | Frequency parsing must be robust (likely "MONTHLY"/text); no delete API (edit only); dueDate optional → PAS DPD needs cooperation. |
| Payment allocations | Yes | `DebtPaymentAllocationService.getAll()` record(id, transactionId, debtAccountId, installmentId, amount) | Dangling `transactionId` possible after physical deletes. |
| Subscriptions | Yes | `SubscriptionService.getAll()` record(id, name, expectedAmount, **frequency: free String**, nextRenewalDate, status ACTIVE/PAUSED/CANCELLED, notes, trialEndDate, trialAutoRenewConfirmed, lastConfirmedDate) | No days-overdue concept in F1 (only forward `reminders(today, leadDays)`); F3 computes DPD itself per ARCHITECTURE §7. |
| DPD evidence | Partial | Due dates exist on commitments/subscription renewals; payment dates come via allocations→transactions | PAS evidence-completeness attestation is `PENDING_CONFIRMATION` (ARCHITECTURE §7). |
| Source identity | Yes for most | Stable String IDs; uniqueness store-enforced | `SavingsMovement` id-less; F1 ID *formats* not regex-enforced outside TXN; shared counter registry unapproved (A9). |
| Source lifecycle (modified/deleted) | **Weak** | Only DebtAccount.lastUpdatedDate, Subscription.lastConfirmedDate | **No F1 revision history, no change notifications, no per-record modification tracking for transactions.** Contracts §5.2 "Source Changes" group and §23.1 "F3: mark affected evidence/snapshot status" have **no implementation**. This is the biggest F1-side gap. |
| Read safety | Yes | All reads are copy-out and write-free once service is loaded; but every service has a `requireReady()` guard — F3 must consume already-initialised services, never call `loadExisting()`/`initializeEmpty()` (those write files). | |

**Owner confirmations required (F1/Amzar):** transaction modification tracking (or explicit waiver); frequency-string vocabulary; whether F1 will adopt the shared counter contract; PAS category-evidence coverage definition (BLOCKED item).

## 3. Feature 2 Read Boundary (WP06-C)

F2 has already built the F3 boundary — **`F2ReadAdapter` on `main` is the intended seam** and covers nearly the whole Contracts §6.2 list:

| Contracts §6.2 group | Adapter coverage | Notes |
|---|---|---|
| Income Allocation Plans | BudgetPeriod via `getMonthlyBudgets/getIncomeAllocations(periodId)`; period status DRAFT/ACTIVE/CLOSED in model | No direct "list periods" method on adapter — may need one. |
| Income Allocations | `getIncomeAllocations(periodId)` → `IncomeAllocationInfo(allocationRecordId, budgetPeriodId, categoryId, target, actual, overAllocated, SourceStatus)` | target vs actual kept distinct (spec §20.8). |
| Monthly Budgets | `getMonthlyBudgets(periodId)`, `getMonthlyBudget(periodId, categoryId)` → `MonthlyBudgetInfo(..., plannedAmount null=Unbudgeted, zeroSpendingBudget, SourceStatus)` | Absent budget → MISSING, not zero (Contracts §6.4) — verified by scenario3 test. |
| Budget Categories | `getActiveBudgetCategories()` → `CategoryInfo(id, name, parentId, parentCategory, active, priorityRank, status)` | |
| Category Mappings | `resolveBudgetCategory(transactionCategoryId, date)` (null = unmapped, never fabricated) | Mapping list itself not exposed; add if PAS/BOF needs it. |
| Budget Utilisation | `getUtilisation(periodId, categoryId)` → `UtilisationInfo` (monthlyBudget, netExpenses, utilisationPercent null-safe, remaining, excess, refund, unbudgeted, zeroSpending, status) | `dataComplete=false` → UNAVAILABLE. |
| Budget Monitoring | `getTriggeredAlertIds(periodId)` | **Mismatch found:** javadoc says unacknowledged alerts; implementation returns *all* alerts for the period. F2-side fix needed (Fawwaz) or F3 filters via `BudgetAlertStore` — but the latter violates boundary discipline. **Owner coordination item.** |
| Priority Ranking | `getPriorityRanking()` (active children by priorityRank) | |
| Revision History / staleness | `getLatestRevisionId(entityType, entityId)`; `addChangeListener(Consumer<ChangeNotification>)` | This is F2's staleness signal — F3 snapshots must capture revision IDs to detect SOURCE_MODIFIED. |

F2 remains authoritative: adapter is read-only (reflection-pinned by `scenario7_adapterIsReadOnly_noMutationPath`), BUR comes from F2's own `computeAggregateBUR` (scenario2), F3 must never recompute it. Adapter is explicitly **PROPOSAL status, not an approved final contract** — adopting it as F3's actual dependency requires joint sign-off (Fawwaz + Khairul).

---

## 4. Combined Evidence Assembly (WP06-D)

Design that satisfies Contracts §7.3's 8-step validation without inventing a cross-feature transaction:

1. **Minimum retrieval per operation** — the retriever accepts a required-evidence specification (which indicators/domains are being assessed) and fetches only the families in Contracts §5.2/§6.2 that those indicators need (ARCHITECTURE §8 dependency table D1–D13). No "fetch everything" call.
2. **Per-item provenance** — every retrieved item is immediately paired with a `SourceReference` (owner F1/F2, stable ID, CURRENT) plus F2's revision ID where applicable. F3's existing `SourceReference`/`AssessmentInput` already carry this.
3. **Source status vs processing status** — adapter-reported `SourceStatus` (AVAILABLE/MISSING/…) is source state; F3's own processing/coverage statuses (`DomainStatus`, `FhsStatus`) stay separate, per Contracts §8 and the WP-05 package-info contract. F2's adapter deliberately reports source status only — matches.
4. **Missing vs insufficient vs unavailable** — map adapter statuses directly onto `AvailabilityStatus` (`MISSING`, `INSUFFICIENT`, `STALE`, `NOT_APPLICABLE`); `UNAVAILABLE` (service/data unreachable) is not an `AvailabilityStatus` value — it must surface as retrieval failure → evidence treated as MISSING/INSUFFICIENT per WP-05's single authorised mapping, with the reason preserved, never as zero (WP-05 propagation contract; Contracts §11).
5. **Stale/modified evidence** — F3 re-queries `getLatestRevisionId` per captured reference at assessment time; a changed revision ID ⇒ STALE source → excluded until revalidated (FA-AC-04). F1-side modifications have no detection mechanism today (see §2) — **open dependency**.
6. **Data-period alignment** — F1 is `YearMonth`-based; F3's `DataPeriod` (start/end LocalDate, WP-04) must be derived per assessment with explicit alignment rules: which months are "eligible months" per indicator (spec §3.3 six-observation rules). No overlap validation exists yet — PROPOSED in the retriever.
7. **Atomic construction** — `AssessmentInput.Builder` is all-or-nothing (WP-02 validation); a single failed field prevents construction. Assembly therefore either produces a complete, valid `AssessmentInput` or nothing — no partial publish. Existing mechanism, reuse as-is.
8. **Historical snapshots & currentness** — WP-04 machinery already handles this: snapshot capture is append-only, source changes flip SourceStatus via D-6 transitions, `RelevantValues` immutable. Assessment-after-source-change = new snapshot + status update on the old one (Contracts §6.5, §8.5). No new code needed — needs only the retriever feeding real values.

No global cross-feature transaction is assumed anywhere (IA §11.3).

## 5. Cross-Feature Action Boundary (WP06-E)

Contracts §9/F3 §17 define the request contract (8 minimum fields), the owner-side validation duty (§9.3: 9 validation steps, "An invalid or stale request must not be executed"), ResponseCode/ExecutionStatus vocabularies (§9.4), idempotency (§9.5), unknown-execution (§9.6).

**What F3 can implement independently (WP-07 scope):** ActionRequest representation with the 8 fields; proposal generation; impact summary composition from F3's own data; expected-state capture (from F3's own snapshot + revision IDs); confirmation gating; STALE_STATE_CONFLICT detection against its captured expected state; UNKNOWN handling discipline ("query original ActionID", never report success); ResponseCode/ExecutionStatus enums (owner deferred to WP-07 — confirmed still correct, no WP-06 dependency found).

**What requires owner-feature cooperation:** owner-side final validation and execution — **F1 and F2 have no inbound action-request API at all today.** F2's `DefaultF2ReadAdapter` explicitly holds no mutation path; F1 has nothing. Executing any Tracker/Planner action (F3 §6.1) needs Amzar and Fawwaz to expose owner-validated request endpoints. F3 must never mutate F1/F2 records directly — this is enforced by the adapters' design and must stay so.

**Feasibility verdict:** the F3-side contract is implementable now; end-to-end action execution is **BLOCKED BY EXTERNAL DEPENDENCY** until owner-feature APIs exist. WP-07 should build the F3-side contract against interfaces the other owners agree to fill.

## 6. Error and Operation Outcome Boundary (WP06-F)

Actual production throw sites (verified WP-05 inventory + this inspection):

| Exception | Throw sites | Required application-boundary handling |
|---|---|---|
| `AdvisoryValidationException` | None yet (WP-06 façade will raise it for external input) | Catch at façade → validation-error result |
| `StateIntegrityException` | None yet | Catch at façade → not-successful outcome, recovery guidance |
| `IllegalArgumentException` | All WP-02/WP-04 value-object constructors; F1 model constructors | Wrap only for external input (WP05 decision 6); internal invariants propagate |
| `IllegalStateException` | F1 services' `requireReady()` guards; F3 fail-closed paths | Distinguish F1 "not ready" (integration setup error) from F3 integrity |
| `PersistenceFormatException` | Codec + F3 repositories (checked) | Application layer catch → disclosed not-persisted outcome |
| `IOException` | F3 repositories/journal; F1 file stores (checked) | Same; F1-side IOExceptions during retrieval → evidence status per authorised mapping |
| `AIServiceException` | `AIHelper` (16 sites, checked) | Application layer only → disclosed non-AI fallback; computation unaffected (CF-10) |
| F2 `budgetplanner/exception/*` | All unchecked, rooted at `BudgetPlannerException` | Adapter must translate to source-status/evidence outcomes; never leak F2 exception types across the boundary |

**Category separation (must not collapse):** 1. Domain status (`AvailabilityStatus`, `DomainStatus`, `FhsStatus`) · 2. Source status (`SourceReference` CURRENT/SOURCE_MODIFIED/SOURCE_DELETED + adapter `SourceStatus`) · 3. Processing status (F3's own currentness of dependent processing — no enum yet; **WP-06 decision point**) · 4. Operation outcome (result-carrier semantics) · 5. Execution status (`PENDING/SUCCESS/FAILED/CANCELLED/UNKNOWN`, WP-07) · 6. Exceptions (transport mechanism only).

**`AdvisoryOperationOutcome` (deferred from WP-05) — recommendation:** minimum responsibilities: (a) carry one of the ten WP-05 distinction outcomes; (b) carry the produced artifact(s) if any (e.g. assessment result) plus explicit persistence disposition (`PERSISTED` / `COMPUTED_NOT_PERSISTED` / `NOT_PRODUCED`) per ARCHITECTURE §9.3; (c) carry reason strings from domain statuses; (d) never express success beyond what the backend verified. Recommend implementing it in WP-06 alongside the façade. `ResponseCode`/`ExecutionStatus` stay deferred to WP-07 — no WP-06 dependency found that forces a change.

## 7. Discrepancy Register

| # | Discrepancy | Evidence | Disposition |
|---|---|---|---|
| D-1 | **FHS eligibility threshold**: `docs/integration/INTEGRATION_ACCEPTANCE_CRITERIA.md:242` (IA-F123-08) says "at least three eligible domains are required"; F3 spec §3.5 and Contracts §7.4 (line 391) both say **at least two of four** (PROVISIONAL at 2–3, ASSESSED at 4). | Exact quotes captured; verified only that one file carries the stale threshold. | Per instruction: F3 functional baseline = **2-of-4**. PROPOSED controlled correction of IA-F123-08 wording in INTEGRATION_ACCEPTANCE_CRITERIA.md via document change control — not edited by me. |
| D-2 | F2 `getTriggeredAlertIds` returns ALL alerts; javadoc promises unacknowledged only. | `DefaultF2ReadAdapter` + `F2ReadAdapter` javadoc. | F2-side fix (Fawwaz) or F3 filters; needs coordination. |
| D-3 | Three incompatible `id_counters.txt` schemas (F2 live code vs F1 draft vs F3 WP04-02D implementation). | See A9. | Owner-level coordination; F3 fail-closed protects until resolved. |
| D-4 | F2 adapter header convention `#FORMAT=budgetplanner-txt`/`#FIELDS` vs F3 `#ENTITY|schemaVersion=n` codec. | TxtFile/TxtEscaper vs TxtRecordCodec. | Harmless (different files), but blocks any future shared codec; note in registry. |
| D-5 | F1 has no source-change/revision tracking for transactions, commitments, allocations; Contracts §5.2 "Source Changes" and F1 §23.1 dependency on it are unimplemented. | F1 service/store inspection. | Requires Amzar decision or explicit F3 waiver (weaker staleness detection for F1 evidence). |
| D-6 | `F2ReadAdapter`/`DefaultF2ReadAdapter` are PROPOSAL-labelled, not an approved final contract. | Javadoc. | Joint review (Fawwaz + Khairul) before F3 compiles against it. |
| D-7 | F1 `FinancialSummaryService.calculate` throws on SAVINGS_INTEREST transactions. | Quoted source. | F3 must not use that method on unfiltered data; use raw transaction arrays. |
| D-8 | Untracked `advisor/package-info.java` (WP05-02 deliverable missing from commit `2b8b51d`). | git status. | Owner: commit it. |

## 8. Proposed WP-06 Implementation Breakdown (PROPOSED — none authorised)

**WP06-01 — F2 adapter adoption contract.** Objective: jointly review Fawwaz's `F2ReadAdapter` (D-2, D-6) and freeze the F3-facing signatures. Dependency: Fawwaz/Khairul. Reusable: the whole adapter. Tests: extend `F2F3IntegrationBoundaryTest` patterns; add F3-side contract tests (MISSING-not-zero, UNAVAILABLE mapping, revision-ID staleness). Risk: interface churn.

**WP06-02 — `Feature3EvidenceRetriever` interface + F2 implementation.** Objective: the ARCHITECTURE §4.3 PROPOSED interface, implemented over `F2ReadAdapter`; each result item carries `SourceReference` + source status + revision ID. Files: `advisor/integration/` (interface + `F2EvidenceAdapter`). Tests: mapping table tests incl. UNAVAILABLE→evidence-status, null-BUR, unmapped category. Dependencies: WP06-01. No Collections; plain arrays.

**WP06-03 — F1 evidence adapter.** Objective: read-only adapter over existing F1 public services (`TransactionService`, `AccountBookService`, `SavingsService`, `DebtAccountService`, `DebtCommitmentService`, `DebtPaymentAllocationService`, `SubscriptionService`) returning evidence records with `SourceReference`s. No F1 code changes; aggregates (outstanding debt, commitments) computed in adapter with explicit account-status handling. Files: `advisor/integration/F1EvidenceAdapter` (+ thin DTO records in same package, mirroring F2's record style). Tests: aggregation correctness, CLOSED exclusion, missing/insufficient mapping, dangling-reference tolerance, savings-interest filtering. Dependencies: Amzar confirmations (D-5, frequency vocabulary) — **can start against current code with documented assumptions**.

**WP06-04 — Evidence assembly + `AssessmentInput` pipeline.** Objective: minimum-retrieval specification, per-§7.3 validation steps, period alignment, stale detection via revision IDs (F2) and best-effort for F1, atomic `AssessmentInput` construction; snapshot capture via existing WP-04 coordinator. Files: `advisor/application/EvidenceAssembler` (PROPOSED) reusing WP-02 builder + WP-04 coordinator unchanged. Tests: sufficiency propagation, staleness exclusion, atomicity (failed assembly leaves no state), snapshot currentness.

**WP06-05 — `AdvisoryFacade` + `AdvisoryOperationOutcome`.** Objective: presentation boundary implementing WP-05 propagation contract; outcome carrier with persistence-disposition semantics (§6 of this report). Files: `advisor/application/` + `advisor/service` (or per ARCHITECTURE naming). Tests: no-false-success matrix, AI fallback disclosure, computed-but-not-persisted, all ten outcome distinctions. Dependencies: WP06-04; AIHelper unchanged.

**WP06-06 — Verification & closure.** Full suite, compliance greps, regression WP-02..05, report.

Cross-cutting: reuse only; no Collections; no new exception types beyond WP-05's; three status groups never collapsed.

## 9. Risk & Dependency Register (top items)

1. **Shared counter schema (D-3)** — highest severity; F3 fail-closed today, but F3 ID allocation cannot run alongside F2/F1 writes until one schema/registry is approved.
2. **F1 staleness blind spot (D-5)** — snapshot SOURCE_MODIFIED detection is incomplete for F1 evidence without Amzar's mechanism.
3. **F2 adapter proposal status (D-6)** — compiling F3 against it before joint review creates churn risk.
4. F2 `saveAll` is explicitly non-atomic across files — F3 staleness checks must not assume F2 multi-file consistency.
5. BNPL ODTI balance basis and PAS evidence-completeness remain BLOCKED per ARCHITECTURE §7 — debt domain may be PROVISIONAL/INSUFFICIENT_DATA in first integration increment.
6. F1 services require initialisation before reads; F3 must consume ready services only.

## 10. Owner Decisions Required

1. Approve 2-of-4 as baseline **and** authorise the document-correction request for IA-F123-08 (D-1).
2. Commit the untracked `advisor/package-info.java` (D-8).
3. Joint-review decision on adopting `F2ReadAdapter` as the frozen F3 dependency (with Fawwaz), incl. the alert-filtering mismatch (D-2).
4. F1 coordination scope (with Amzar): source-change tracking, frequency vocabularies, counter contract (D-3, D-5).
5. Confirm WP-06 sub-package decomposition (§8) and that `AdvisoryOperationOutcome` lands in WP06-05 while ResponseCode/ExecutionStatus stay deferred to WP-07.
6. Confirm whether F3 may read F1 aggregates by summing raw arrays (vs requesting aggregate APIs from Amzar).

## 11. Readiness Verdict

**READY WITH CONDITIONS.** Domain, persistence, exception and status foundations are complete and verified; F2's read boundary already exists on `main`; F1 reads are feasible over existing public services without F1 changes. Conditions: (a) the six owner decisions above — especially the F2 adapter joint review and counter-schema coordination; (b) acceptance that debt-domain completeness and F1 modification-detection have known external gaps that WP-06 will handle truthfully (INSUFFICIENT_DATA / degraded staleness detection) rather than mask.

---
*Prepared read-only. No source, test, or approved-document files were created or modified. F1/F2 code inspected via `git show main:` without merging. Stopping here per the stop condition — awaiting review before any WP-06 implementation.*

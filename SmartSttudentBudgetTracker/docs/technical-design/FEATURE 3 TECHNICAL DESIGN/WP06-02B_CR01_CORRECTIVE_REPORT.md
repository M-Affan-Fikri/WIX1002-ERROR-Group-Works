# WP06-02B-CR-01 / CR-02 Corrective Report — Retrieval Contract Corrective Reviews
**Tasks:** WP06-02B-CR-01 and WP06-02B-CR-02 · **Status:** CORRECTIONS COMPLETE, NOT self-accepted · **Branch:** `feat/f3-core-foundation` (no Git operations performed)

---

## 1. Corrections Applied (B-01 … B-05)

### B-01 — Family/payload compatibility enforcement (`EvidenceItem.java`)
`EvidenceItem` compact constructor now validates the family↔payload pairing via `validatePayloadMatchesFamily` (an exhaustive `switch` over all 7 families): each family accepts exactly its own factual payload type (MONTHLY_BUDGETS→MonthlyBudgetPayload, INCOME_ALLOCATIONS→IncomeAllocationPayload, BUDGET_UTILISATION→BudgetUtilisationPayload, AGGREGATE_BUR→AggregateBurPayload, BUDGET_CATEGORIES→BudgetCategoryPayload, CATEGORY_MAPPINGS→CategoryMappingPayload, BUDGET_ALERTS→AlertPayload); `NoPayload` remains valid for **every** family; every mismatched combination is rejected with an `IllegalArgumentException` naming the offending payload type and family. No new exception types.

### B-02 — `EvidenceRequest` defensive copies (`EvidenceRequest.java`)
`requiredFamilies` and `mappingQueries` are cloned in the compact constructor (after validation) and every accessor returns `clone()`. External mutation of the arrays passed into the constructor or returned from accessors cannot alter a constructed request.

### B-03 — Typed mapping queries (`CategoryMappingQuery.java` new; `EvidenceRequest.java` rewritten)
Replaced `String[] mappingQueryTransactionCategoryIds` + `YearMonth mappingQueryDate` with `CategoryMappingQuery(String transactionCategoryId, LocalDate resolutionDate)` — a validated record (non-blank id, non-null date) carried as an exact-size `CategoryMappingQuery[]`. Each transaction category id carries its own actual resolution date; **no first-of-month defaulting, no date inference from `DataPeriod`**; the F2 `resolveBudgetCategory(transactionCategoryId, date)` contract is preserved verbatim; requests with `CATEGORY_MAPPINGS` but empty/null/invalid queries are rejected. When the family is not requested, queries are normalised to an empty array.

### B-04 — `EvidenceProvenance` validation (`EvidenceProvenance.java`)
Compact constructor now enforces: `ownerFeature` ∈ {"F1","F2"}; `lifecycleStatus` ∈ {CURRENT, SOURCE_MODIFIED, SOURCE_DELETED}; **identity consistency** — `entityType` and `entityId` must both be present (non-blank) or both null (source exposes no stable identity); a half-filled identity is rejected; nothing is fabricated. `revisionId` remains nullable where the source exposes no revision. `LIFECYCLE_*` constants unchanged.

### B-05 — Documentation reconciliation
- Stale "sealed" Javadoc in `EvidenceItem.java:9` replaced with the B-01 wording (family-accepts-exactly-one payload type + NoPayload for any family). No other "sealed" references remained in the package (verified by grep).
- `WP06-02B_IMPLEMENTATION_REPORT.md` updated to the actual final tree: `EvidenceResult.java` now listed in the inventory (10 production files + 1 test), signatures section rewritten post-CR-01, weakness-C section superseded by the B-03 description, and limitation #5 (YearMonth→LocalDate mapping-date conversion note) marked resolved by B-03.

## 2. Changed-File Inventory (exact)

**Modified (4):**
- `src/main/java/.../advisor/integration/EvidenceItem.java` (B-01, B-05)
- `src/main/java/.../advisor/integration/EvidenceRequest.java` (B-02, B-03)
- `src/main/java/.../advisor/integration/EvidenceProvenance.java` (B-04)
- `src/test/java/.../advisor/integration/Wp0602BRetrievalContractTest.java` (regression tests; reworked to the new APIs)

**Created (2):**
- `src/main/java/.../advisor/integration/CategoryMappingQuery.java` (B-03)
- `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-02B_CR01_CORRECTIVE_REPORT.md` (this report)

**Documentation edited (1):** `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-02B_IMPLEMENTATION_REPORT.md` (B-05 — internal working report, not an approved specification).

No F1, F2, WP02, WP04, or WP05 file was touched. Pre-existing owner working-tree items (staged `INTEGRATION_ACCEPTANCE_CRITERIA.md`, untracked reports, `advisor/package-info.java`) preserved.

## 3. Regression Tests Added

- **B-01:** `allValidFamilyPayloadMappingsAccepted` (all 7 valid pairings), `representativeInvalidFamilyPayloadMappingsRejected` (7 rejected mismatches), `noPayloadRemainsValidForEveryFamily` (NoPayload legal for every family).
- **B-02:** `externalFamilyMutationCannotAlterConstructedRequest`, `externalMappingQueryMutationCannotAlterConstructedRequest` (constructor-input and accessor-output mutation both proven ineffective; copies not same instance).
- **B-03:** `mappingQueryRequiresTransactionCategoryId`, `mappingQueryRequiresResolutionDate`, `mappingRequestRequiresQueriesWhenFamilyRequested`, `mappingRequestRejectsNullQueryEntries`, `mappingQueriesCarryIndividualActualDatesWithinSameMonth` (different dates in the same month), `mappingDateIsNotDefaultedToFirstOfMonth`, `mappingDateIsNotInferredFromDataPeriod`, `mappingQueriesIgnoredWhenFamilyNotRequested`.
- **B-04:** `provenanceRejectsInvalidOwnerFeature`, `provenanceRejectsInvalidLifecycleStatus`, `provenanceRejectsHalfFilledIdentity`, `provenanceAllowsIdentitylessAndBlankTypeWithNullIdOnly` (plus revision-id-null case), existing provenance-preservation tests retained.
- All 35 pre-CR-01 tests retained and updated to the new request/provenance APIs where their target behaviour was unchanged (e.g. provenance fixtures now satisfy B-04 rules; the alert item in the valid-mappings test carries no period, matching `isF2PeriodScoped()`).

## 4. Verification Results (exact)

- **Focused:** `Wp0602BRetrievalContractTest` — **47 tests, 0 failures, 0 errors, 0 skipped** (35 before CR-01; +12 net).
- **Full suite** (after `target/` purge + `mvnw clean test`): **BUILD SUCCESS — 352 tests, 0 failures, 0 errors, 0 skipped** (340 before CR-01; +12). WP-02/03/04/05 and the 35 prior WP06-02B tests all pass unchanged in outcome.
- **Java Collections compliance:** grep over `advisor/` production for all collection types (ArrayList/LinkedList/HashMap/HashSet/TreeMap/LinkedHashMap and `new` forms) — **no matches** (exit 1). Plain exact-size arrays with explicit cloning only.
- Two corrective fixes were made during the CR run itself: the production normalisation of ignored mapping queries (now empty array, matching the documented contract) and a test-side period/`BUDGET_ALERTS` correction — both disclosed above; neither weakens a contract.

## 5. Constraints Honouring

- F2 untouched (`resolveBudgetCategory` contract preserved; no F1/F2 code modified).
- WP02/WP04/WP05 untouched: no `AvailabilityStatus`, snapshot, repository, or exception change.
- No new exception classes; all rejections are existing `IllegalArgumentException` semantics at record construction.
- No WP06-02C implementation started.

## 6. Remaining Limitations (unchanged unless noted)

1. WP06-01 Q1 (F2 adapter freeze) still gates WP06-02C.
2. WP06-01 Q2 (alerts) — `AlertPayload` type exists and is family-validated, but compliant retrievers must not supply it until Q2 is resolved.
3. WP06-01 Q5 (revision coverage) — null revision semantics remain "currentness unproven".
4. Revision persistence across restarts — PROPOSED F3-owned revision-capture record still awaits owner approval (WP06-02B report §3 B).
5. ~~YearMonth→LocalDate mapping-date conversion~~ — resolved by B-03.

---
*Corrective work complete. Stopping per the stop condition — WP06-02B-CR-01 is not declared accepted. Awaiting owner review.*

---
---

# WP06-02B-CR-02 — Final Contract Consistency Corrections (addendum)

## C-01 — Strict `EvidenceProvenance` identity validation

`EvidenceProvenance` compact constructor now enforces the exact invariant: `entityType` and `entityId` must both be **non-null and non-blank**, or both be **exactly null**. Rejected states (each verified by a regression test): blank type + null id; null type + blank id; both blank strings; any half-filled identity. No value is silently normalised or discarded — a supplied blank string fails validation and remains untouched by construction. `revisionId` remains nullable (pinned by test).

Test replacement: the CR-01 test that permitted a blank entity type with null id (`provenanceAllowsIdentitylessAndBlankTypeWithNullIdOnly`) was replaced by `provenanceAllowsIdentitylessOnlyWhenBothStrictlyNull`; new tests: `provenanceRejectsBlankTypeWithNullId`, `provenanceRejectsNullTypeWithBlankId`, `provenanceRejectsBothBlankStrings`, `provenanceDoesNotNormaliseSuppliedBlankValues`, `provenanceRetainsNullableRevisionId`. `provenanceRejectsHalfFilledIdentity` retained and extended.

## C-02 — `EvidenceFamily` documentation correction

Class Javadoc corrected so the documentation agrees with `isF2PeriodScoped()` and F2's actual `getActiveBudgetCategories()` API: `BUDGET_CATEGORIES` is explicitly documented as **NOT** F2 period-scoped. Method implementation unchanged. The `isF2PeriodScoped()` Javadoc now names the exact true/false partitions.

## CR-02 Verification Results (exact)

- **Focused:** `Wp0602BRetrievalContractTest` — **52 tests, 0 failures, 0 errors, 0 skipped** (47 before CR-02; +5 net).
- **Full suite** (after `target/` purge + `mvnw clean test`): **BUILD SUCCESS — 357 tests, 0 failures, 0 errors, 0 skipped**.
- **Java Collections compliance:** grep over `advisor/` production — **no matches** (exit 1).

## Final File Inventory (cumulative CR-01 + CR-02)

**Modified (5):**
- `src/main/java/.../advisor/integration/EvidenceItem.java` (CR-01: B-01, B-05)
- `src/main/java/.../advisor/integration/EvidenceRequest.java` (CR-01: B-02, B-03)
- `src/main/java/.../advisor/integration/EvidenceProvenance.java` (CR-01: B-04; CR-02: C-01)
- `src/main/java/.../advisor/integration/EvidenceFamily.java` (CR-02: C-02 — Javadoc only; implementation unchanged)
- `src/test/java/.../advisor/integration/Wp0602BRetrievalContractTest.java` (CR-01 + CR-02 regression tests)

**Created (2):**
- `src/main/java/.../advisor/integration/CategoryMappingQuery.java` (CR-01: B-03)
- `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-02B_CR01_CORRECTIVE_REPORT.md` (this report, updated with the CR-02 addendum)

**Documentation edited (1):** `docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-02B_IMPLEMENTATION_REPORT.md` (CR-01: B-05 — internal working report, not an approved specification).

No F1, F2, WP02, WP04 or WP05 file was touched. WP06-02C not started. No Git operations performed. Constraints honoured; stopping per the stop condition — CR-02 is not declared accepted; awaiting owner review.

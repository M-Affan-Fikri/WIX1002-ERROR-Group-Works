# Feature 1 Transaction Management — Technical Design Proposal

| Metadata | Details |
|---|---|
| Project | Smart Student Budget Tracker |
| Feature owner | Amzar — Feature 1 |
| Document version | v0.1 |
| Status | DRAFT — proposal for review |
| Scope | Initial Transaction Management design |

## 1. Purpose and status

This document proposes a first technical design for the Transaction Management foundation. It translates the approved Feature 1 functional rules into a candidate Java and TXT design. It is not an approved implementation contract. Class names, file schemas, array sizing and write-recovery details below remain proposals until Amzar and any affected owners approve them.

The first implementation slice should cover creating, viewing, editing and deleting ordinary Income and Expense transactions, including backend validation, category references, stable IDs and persistence. Refunds, Savings Interest, summaries, Account Book calculations, Quick-Add and cross-feature notifications should use this foundation but remain separate implementation slices with their own approved rules.

## 2. Authority and constraints

The design follows the current approved Feature 1 specification and project-wide rules:

- Java is authoritative for transaction validation, financial state and calculations.
- Transaction types are `INCOME` and `EXPENSE`. Refunds and Savings Interest are Income with separate roles and must not be treated as ordinary Income.
- Required fields are transaction ID, date, description, amount, type and category. Payment method and notes are optional.
- Amounts are positive, use `BigDecimal`, and are stored as MYR to two decimal places using the approved input-storage `HALF_UP` rounding. Values must not be constructed from `double`.
- Dates use ISO `YYYY-MM-DD`; historical and current dates are allowed, future dates are rejected by the backend.
- IDs use the `TXN-0001` format, remain stable on edit, are never reused after deletion, and the next-ID counter is persisted independently of the number of stored transactions.
- Object storage uses plain Java arrays with separate integer counters. Java Collections are not used as object storage.
- Persistent records use UTF-8 TXT files and must reload after restart. Shared project conventions require headers, a schema version, an entity type, pipe-delimited records, escaping, explicit null/empty distinction and rejection of unsupported schema versions.
- Multi-record or multi-file operations must be all-or-nothing. Corrupt data must not be silently overwritten.
- Transaction deletion requires user confirmation. The backend still validates all changes. General transaction edits/deletions do not require an audit log under the current specification.

## 3. Proposed logical design

These are responsibility labels, not approved Java class names or method signatures.

| Responsibility | Proposed behaviour |
|---|---|
| Transaction record | Holds the transaction fields and any approved special-role reference data. IDs and category references remain stable. |
| Transaction service | Validates requests and coordinates add, edit and delete operations. It is the backend entry point for the transaction use cases. |
| Transaction store | Keeps transaction objects in a plain array and tracks the number of occupied entries with a separate integer counter. It supports lookup by transaction ID. |
| Category service/store | Supplies standard and custom categories compatible with the selected transaction type. Used custom categories are archived/deactivated instead of destructively deleted. |
| TXT persistence component | Loads and saves transaction records and the shared ID counter, validates file headers and records, and reports recoverable or invalid data explicitly. |

The final package layout, class names, visibility, and method signatures should be recorded in an approved technical design before implementation. The transaction store should expose validated records to other features through approved interfaces; other features must not edit the transaction TXT file directly.

## 4. Transaction record proposal

| Field | Proposed representation | Rule |
|---|---|---|
| Transaction ID | Text | System generated; `TXN-` plus a zero-padded sequential number. |
| Date | `LocalDate` in memory; ISO text in storage | Required; not later than the current date. |
| Description | Text | Required; blank-only input is invalid. |
| Amount | `BigDecimal` in memory; canonical two-decimal text in storage | Required; greater than zero; rounded using `HALF_UP` at input-storage. |
| Type | A constrained value representing `INCOME` or `EXPENSE` | Required; drives category validation. |
| Category reference | Stable category ID or other approved stable reference | Required; category must exist, be active, and match the transaction type. |
| Payment method | Optional constrained value | Descriptive only; blank and “Prefer Not to Say” remain distinct. |
| Notes | Optional text | Empty and null are distinct in persistence. |
| Transaction role | Proposed constrained value | Needed to distinguish regular Income from `REFUND` and Savings Interest under their approved rules. Exact representation is open. |
| Related record references | Optional stable IDs | Used only where an approved special transaction role requires them; never inferred from description text. |

Editing preserves the ID. Deletion removes the record from the active transaction set but must not lower or rewind the next-ID counter. The selected array capacity and growth policy are open design decisions (see Section 8).

## 5. Proposed operation flow

### 5.1 Add

1. Receive a transaction request from the application layer.
2. Validate required fields, amount, date, type, category and any role-specific rules.
3. Obtain the next ID without reusing a previously allocated ID.
4. Prepare the new transaction and the updated transaction/counter persistence state.
5. Persist the operation using the approved all-or-nothing write procedure.
6. Only after persistence succeeds, expose the new transaction as saved and notify the owning feature logic that the source record changed.

If validation or persistence fails, do not report success or leave a partial transaction/counter update.

### 5.2 Edit

1. Find the transaction by ID; reject an unknown ID.
2. Validate the complete proposed replacement, including constraints from linked records.
3. Preserve the existing ID.
4. Persist the change all-or-nothing; publish the updated record only after successful persistence.
5. Recalculate affected Feature 1 values and notify dependent feature owners through approved contracts. A downstream failure must not undo a successfully persisted Feature 1 source edit.

### 5.3 Delete

1. The application obtains user confirmation before requesting deletion.
2. The backend finds the record and checks linked-record restrictions, including Refund links.
3. Persist deletion and any related state atomically; do not reuse the deleted ID.
4. Recalculate affected Feature 1 values and notify dependent feature owners through approved contracts.

## 6. Proposed persistence boundary

The candidate files are `transactions.txt` for Feature 1 transaction records and the project-wide `id_counters.txt` for the next transaction ID. These names are proposals and must be checked against the current shared file inventory before implementation.

Each TXT file should follow the project header convention and identify its format, schema version and entity type. Transaction rows should be UTF-8, one record per line, pipe-delimited, and escaped according to the approved serialization convention. Loading must validate the header, supported schema version, field count, enums, IDs, dates, amounts and category references before making records available.

On startup, valid records are loaded into arrays with separate counters. If a file is missing or invalid, use the approved backup/recovery process; preserve corrupted files, report failure, and ask before creating a new empty file. Do not silently interpret missing data as zero or as an empty valid history.

The exact header, field order, escaping/null markers, backup naming and recovery mechanism are not established by this proposal. They must be agreed with the owners of the shared ID-counter file and any persistence services before code relies on them.

## 7. Validation responsibilities

The Java backend must independently enforce at least:

- Required ID, date, description, amount, type and category values.
- A valid `INCOME`/`EXPENSE` type and a category compatible with that type.
- Positive amount and approved two-decimal `HALF_UP` storage rounding.
- ISO date validity and rejection of future dates.
- Unique ID allocation and preservation of the ID on edit.
- Stable category references; standard categories cannot be removed, and used custom categories cannot be destructively deleted.
- Special-role constraints for Refund and Savings Interest when those slices are implemented.
- Linked-record restrictions before edits/deletes.
- No successful result if source persistence fails.

Frontend checks may improve usability but do not replace backend validation.

## 8. Open decisions for review

The functional rules do not settle these implementation details. Keep them open until approved:

1. **Array capacity:** initial capacity and growth policy, while retaining plain arrays and an accurate separate count.
2. **Category reference design:** category IDs, storage ownership, standard-category seeding, and how category archives remain resolvable for historical transactions.
3. **Shared ID counter contract:** exact `id_counters.txt` schema and coordination so all feature owners safely update the shared file.
4. **Atomic persistence:** the concrete all-or-nothing procedure for updating `transactions.txt` together with `id_counters.txt`, including interruption/recovery behaviour.
5. **Transaction roles:** exact stored representation and record links for Refund and Savings Interest, in coordination with their feature designs.
6. **Change notifications:** the approved Feature 1 interface/event shape for dependent recalculation, with Feature 2 and Feature 3 owners.
7. **File names and serialization details:** confirm the project-wide inventory, header format, escaping rules and null marker before writing files.

No unresolved choice in this section should be silently converted into an approved API, schema or business rule.

## 9. Proposed first implementation boundary

After the open decisions required for the first slice are reviewed, implement ordinary Income/Expense add, lookup/list, edit and delete with backend validation, category references, ID allocation and TXT reload. Keep Refunds, Savings Interest allocation, Quick-Add, summaries, Account Book, GUI work and dependent-feature integration outside that first slice unless separately scheduled with their owners.

Acceptance evidence should later cover valid and invalid adds, amount rounding and boundaries, future dates, stable and non-reused IDs, edit/delete rules, category status/type checks, save-and-reload, corrupted/unsupported files, and persistence failure without partial state. Tests are not included in this draft and have not been run.

## 10. Review and approval

This proposal should be reviewed by Amzar as Feature 1 owner. Decisions affecting the shared ID counter or cross-feature notifications require coordination with Khairul and/or the other affected feature owner. Once reviewed, update this document to record the approved choices before implementation depends on them.

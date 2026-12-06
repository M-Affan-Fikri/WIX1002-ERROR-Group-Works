# WP06-TP-01A — Repository Currency & Documentation Delta Report
**Task Type:** READ-ONLY verification follow-up to WP06-TP-01 · **Branch:** `feat/f3-core-foundation`
**Prepared for:** Khairul — Feature 3 Owner. No file created or modified except this report; working tree preserved exactly as found.

---

## 1. Updated Git Context

| Item | Value |
|---|---|
| Current branch | `feat/f3-core-foundation` (unchanged) |
| HEAD | `2b8b51d feat(f3): establish validation and exception foundation` |
| `git fetch origin` | Executed (no output — no new refs fetched) |
| Working tree (preserved, untouched) | 1 modified + 2 untracked: |
| | `M docs/integration/INTEGRATION_ACCEPTANCE_CRITERIA.md` — **owner's uncommitted D-1 correction** (see §3) |
| | `?? docs/technical-design/FEATURE 3 TECHNICAL DESIGN/WP06-TP-01_INTEGRATION_BOUNDARIES_READINESS_REPORT.md` (WP06-TP-01 deliverable) |
| | `?? src/main/java/.../advisor/package-info.java` (WP05-02 deliverable) |

## 2. Branch Comparison (exact hashes)

| Ref | Commit |
|---|---|
| Local `main` | `6cf038e` |
| `origin/main` | `6cf038e` |
| `feat/f3-core-foundation` | `2b8b51d` |

- **Commits on `origin/main` not in local `main`:** none — local main is current.
- **Commits on `origin/main` not in `feat/f3-core-foundation`:** 29 (unchanged from WP06-TP-01 — the fork-point delta). Latest and integration-relevant:
  - `6cf038e` Merge PR #23 (Fawwaz — budget-planner backend)
  - `8777f01` feat(budget-planner): add F2-F3 read-only boundary, test-source collections audit, counter first-run fix
  - `9f3ed15` Merge PR #19 (Amzar — F1 local work: debt, savings, subscriptions, adjustments, BNPL arrears)
- **F1/F2 implementation and the F2-F3 adapter ARE available on `origin/main`** (`budgetplanner/integration/{F1ReadAdapter,F2ReadAdapter,DefaultF2ReadAdapter}.java`, confirmed via `git show origin/main:` reads).
- **No new integration-related commits since `6cf038e`** — `origin/main` has advanced zero commits beyond what WP06-TP-01 inspected. Every WP06-TP-01 F1/F2 finding remains verified current; none have changed.

## 3. Acceptance Criteria Correction (IA-F123-08 / D-1)

| Check | Result |
|---|---|
| Committed version (`HEAD` and `origin/main`, line 242) | `...at least three eligible domains are required` — stale threshold still in the committed baseline |
| Owner correction | **PRESENT in the working tree as an uncommitted modification**: line 242 changed to `...at least two eligible domains are required` |
| Diff scope | Exactly 1 insertion / 1 deletion — only IA-F123-08; no other line touched |
| Other three-domain remnants in the file | **None** — grep of the committed document finds no other occurrence of the old threshold (the only "three" hits are unrelated wording) |
| File status | Tracked, modified-uncommitted; last commit touching it: `e40194d feat: initialise Smart Student Budget Tracker project` |
| Correction commit | **None exists** — the correction is not yet committed or pushed |

**Action for owner (unchanged files preserved; I did not touch the document):** commit the one-line correction through document change control. Note: this is now the only uncommitted tracked change in the tree and should be committed separately from F3 code work to keep the history clean. One incidental observation: the file will show an LF→CRLF normalisation warning when next touched (pre-existing line-ending state, not introduced by the correction).

## 4. WP-05 Commit Completeness

`advisor/package-info.java` **remains untracked** — `git ls-files` returns nothing for it; `git status` shows `??`. Not added or committed by me. It is now the second pending owner commit alongside the IA-F123-08 correction.

## 5. Revised Discrepancy Register (delta from WP06-TP-01 §7)

| # | Item | Status change |
|---|---|---|
| D-1 | IA-F123-08 3-of-4 threshold | **CHANGED:** owner correction drafted in working tree (two-of-four wording correct per F3 spec §3.5 / Contracts §7.4). Still **uncommitted** — discrepancy persists on `origin/main` until committed/pushed. |
| D-2 | F2 `getTriggeredAlertIds` returns all alerts vs unacknowledged-only javadoc | Unchanged — verified current on `origin/main`. |
| D-3 | Shared `id_counters.txt` schema incompatibility (F2 live 3-column/6-digit `F2*` vs F1 draft vs F3 WP04-02D) | Unchanged — verified current. `8777f01`'s "counter first-run fix" does not alter the cross-schema conflict. |
| D-4 | Header-format divergence (F2 `#FORMAT=budgetplanner-txt` vs F3 `#ENTITY|schemaVersion=n`) | Unchanged. |
| D-5 | F1 lacks source-change/revision tracking for transactions | Unchanged — verified current on `origin/main`. |
| D-6 | `F2ReadAdapter` PROPOSAL status, pending joint review | Unchanged — verified current. |
| D-7 | F1 `FinancialSummaryService.calculate` throws on SAVINGS_INTEREST | Unchanged. |
| D-8 | `advisor/package-info.java` untracked | Unchanged — still untracked. |

## 6. Updated WP06-TP-01 Findings — Summary

1. **Readiness verdict stands: READY WITH CONDITIONS.** No new remote commits alter any conclusion; the F2 adapter, F1 service surface, counter conflict, and action-boundary gaps are all as reported.
2. The only material delta is documentary: D-1 has moved from "propose a correction" to "correction drafted by owner, awaiting commit/push."
3. WP06-TP-01 §8 proposed decomposition (WP06-01…WP06-06) is unaffected; WP06-01 (joint F2 adapter review) remains the gating step.

## 7. Remaining Owner Decisions

All six WP06-TP-01 §10 decisions remain open, plus one new:

7. Commit and push the IA-F123-08 correction (currently uncommitted), and commit `advisor/package-info.java` — both are owner-side Git actions outside my authority.

---
*Read-only verification complete. No pull/merge/rebase/branch-switch/commit performed; working tree preserved. Stopping here per the stop condition.*

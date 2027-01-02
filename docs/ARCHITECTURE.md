# Architecture

Finora 1.0.0 is a single Android application module (`com.shawkikjoha.finora`, version code 7). It supports Android 8.0 and newer, targets API 37 and has no internet permission in the 1.0.0 release. The 1.1.0 branch isolates network requests in [the updater](UPDATES.md).

- **UI** · `MainActivity` applies the saved appearance and app lock before exposing the Compose screens. Home, Activity, Accounts, Insights and More share the ledger. Financial reports and Advanced analytics open from More → Your money.
- **Domain** · Kotlin code in `domain` validates postings, calculates balances and reconciles budgets and wealth. Display preferences do not change stored numbers or timestamps.
- **Storage** · Room owns ledger records. Preferences DataStore holds portable dashboard, savings and appearance settings. Device credentials and notification delivery state stay local.

## Portability and device protection

Version 1.0.0 retains Room schema 10. The [data inventory](M6-DATA.md) covers all 26 application tables and 14 preference keys or key families. Backup reads Room and the dashboard and savings stores under a consistent lock order. Restore validates the encrypted archive in an isolated database and two fresh stores, then atomically selects the new set through a private generation index. A fresh task drops old drafts and pending actions. CSV import rechecks the preview inside one database transaction. Linked postings require the full backup.

The lock gate surrounds navigation, including pending reminder taps. PIN verification and biometric enrollment stay on the device. A single inexact alarm follows the earliest eligible date or snooze. The local delivery journal tracks duplicates separately from portable rules. Appearance is a portable preference. The launcher uses [adaptive and monochrome artwork](../branding/README.md).

## Budgets, reports and Quick Add

Room schemas 8–10 add budgets, category limits and rollover settings. The receiving cycle controls carry. The timeline calculates adjacent cycles in date order from posted income and expenses. It uses integer poisha and wide intermediates. Corrections recalculate later balances. A repeating plan creates independent budget snapshots without posting ledger entries.

RoomWealthRepository captures both comparison windows and portfolio inputs in one read transaction. FinancialPeriod and StatementBook rebuild accounts, opening balances and signed principal movements outside that transaction. Transfers net to zero across accounts. Health estimates include their inputs and reject missing denominators. A zero-spending confirmation applies only to the displayed view. Chart data uses at most 31 date buckets. Privacy masking stops Home planning and Insights collection.

Quick Add stores named templates in the dashboard Preferences DataStore under quick-add-v1. Record creates a fresh ID and timestamp and uses the normal transactional validation, including reservations and principal protections. Undo targets that exact posted version. Editing or deleting a template never changes prior entries. Destructive confirmations use a one-second frame clock independent of animation scale. The button shade shows the hold duration. Partial holds do not survive dismissal or recreation.

Customize Home uses draggable handles for all sections, including hidden ones. Dragging near an edge scrolls the editor. The drop target accounts for wrapped labels. Releasing changes the draft, and Save writes the order and visibility to DataStore. TalkBack actions and the up and down keys on a focused handle provide alternatives.

## Wealth architecture

M4 adds [financial contracts and migration rules](M4-ARCHITECTURE.md). The M4 [Room schema 7](../app/schemas/com.shawkikjoha.finora.data.local.database.FinoraDatabase/7.json) retains the original ledger and adds 21 wealth tables. The debt, investment, metal, goal and wealth repositories share the same database transactions for reservations and ledger transfers.

### Upgrade and reconciliation

Version code 7 keeps the package and uses the complete Room migration chain from 1 through 10. All ten snapshots stay checked in. The [upgrade probes](M7-QA.md#m73-install-and-upgrade-results) compare stored ledger fields and historical preferences on disposable emulators. Existing accounts remain independent of new contracts. Recorded cash belongs to the ledger, including archived balances. Reservations and deposit principal describe balances already present there.

Insights adds outstanding receivables and attributable holding values to total funds, then subtracts outstanding principal owed. Missing valuations suppress total assets and net worth. Future interest, forecasts and unposted installments never enter current wealth. One read transaction captures the ledger and dated portfolio inputs. Historical replay then applies each eligible posting once and evaluates valuations at each cutoff on a background dispatcher. See [profiling notes](M4-PERFORMANCE.md).

## Local database

`FinoraApplication` owns a lazy, process-wide `FinoraDatabase`. Room opens the app-private `finora.db` on first use or the selected generation after restore. An empty install starts with no accounts or transactions. Categories are initialized on first use of the category repository. The Accounts screen reads balances and writes account metadata. The transaction repository is available through `FinoraApplication.transactions`. Home and Activity share a transaction entry form and a live read model.

| Table | Storage rules |
| --- | --- |
| `accounts` | Opening balance in poisha, BDT currency, account type and opening date as a local epoch day. Negative opening balances are allowed. |
| `categories` | Income or expense classification. Archiving hides a category from active lists while keeping it accessible by ID. |
| `transactions` | One row per entry. A transfer includes the sending account and a different receiving account. Other entries use a single account and may be uncategorized. |

Supply a stable ID per record and reuse it for retries. Inserts abort on duplicate IDs. The Kotlin entities check amount and transfer shape before writes. SQLite foreign keys require existing accounts, restrict deletion of referenced rows and match any category to the transaction kind. Treat the stored enum names as part of the schema. Changes to them need a data migration.

Use UTC epoch milliseconds for transaction, creation and edit times. History queries sort by event time and then ID, both descending. Report windows include the start and exclude the end, so a boundary entry appears in just one adjacent period. Use `withTransaction` for writes spanning multiple rows.

### Schema changes

The [version 1 snapshot](../app/schemas/com.shawkikjoha.finora.data.local.database.FinoraDatabase/1.json) is the first database format. M1 had no database to migrate. For future versions, increment the version, add an explicit migration or a reviewed Room auto-migration, keep every historical JSON file and commit the new generated schema. Test the upgrade with existing records before merging. Missing migrations must fail without wiping data.

### Verification

Run `./gradlew :app:testDebugUnitTest :app:lintDebug` for local checks. Run `./gradlew :app:connectedDebugAndroidTest` with a connected emulator or device to exercise the actual SQLite implementation and existing UI tests. On Windows use `.\gradlew.bat` in PowerShell. Database tests use isolated in-memory databases or temporary files. The account and category editor tests use a dedicated in-memory Room instance.

## Financial domain

`Bdt` stores signed 64-bit poisha. Use `parseOrNull` for plain decimal input (Latin or Bengali digits, optional sign, up to two fractional digits), `decimal()` for editing and `format()` for display. Input with separators, currency symbols, excessive precision or overflow is rejected. Entry amounts must be positive. The entry kind determines the direction.

`ledger.snapshot()` reads the three tables within one Room transaction. The projection omits descriptions, names and notes. Call `summary()` on a worker thread for all-time balances. The first calculation builds reusable account totals for that snapshot. Use a fresh snapshot after a committed change. A snapshot includes all posted rows, with no monthly or as-of filter.

- Opening balances affect account totals only. Transfers subtract from the source and add to the destination once, including transfers back from savings.
- Available funds cover active cash, bank, mobile wallet and other accounts. Active savings and deposit accounts form the savings total. Archived balances appear separately. The combined total includes all three groups.
- Negative balances are allowed and exposed through `negativeAccountIds`. Wide integer accumulators keep the result independent of row order. Out-of-range final balances or totals throw `ArithmeticException` instead of wrapping.
- `previewNew(entry, zone)` validates and calculates a proposed addition without saving it. It raises `LedgerViolation` with a typed reason for invalid entries. New postings require active accounts open on the local transaction date in the supplied zone. Categories are optional for income and expenses, must match the kind and must be active. Transfers cannot be categorized.
- Existing entries survive archiving. We do not recheck historic dates against a different device time zone. Snapshot previews are advisory. The transaction repository validates against a fresh snapshot in the same database transaction as the write.

## Account management

The Accounts tab observes Room invalidations. Each refresh reads the account list, categories and posted transactions together in a database transaction. The shared Kotlin ledger calculates all displayed balances. An edit to the opening balance changes the starting point and leaves the transaction history intact.

- The editor holds a stable submission ID and draft in an activity-scoped ViewModel during rotation. Saving checks the original account against the latest stored row to reject stale updates.
- Names must be distinct across active and archived accounts after trimming and case-insensitive comparison. The name limit is 60 characters and the optional notes limit is 500.
- The opening date defaults to today. It cannot be in the future or be moved beyond the first posting on either side of a transfer. The calendar picker converts UTC midnight directly to an epoch day.
- Delete account is available from the card menu and account details, including archived accounts. The confirmation shows the opening balance that will be removed. A one-second hold permanently removes an unused account. Transactions on either side of a transfer, goal preferences and allocations, deposit and loan records, and Quick Add references prevent deletion. The repository rechecks links and stale edits inside the Room transaction, recomputes the remaining ledger and clears the matching savings profile. Previously exported files remain unchanged.
- Archiving preserves the balance and history. Restore before editing. Every write rechecks the ledger totals inside the same transaction and rolls back on overflow.
- A missing custom icon follows the account type. A missing custom color follows the Material theme.

## Category management

The first observation or save inserts 8 income and 12 expense categories if the table is empty. The check and inserts share one Room transaction. Existing lists, including a fully archived list, are left intact. Starter names are editable stored data. Icons use stable string keys with a label icon as fallback. A null color follows the Material theme.

- A category keeps its ID and kind. Renaming updates the displayed label for historical transactions without rewriting ledger entries.
- Trimmed names must contain 1–60 characters without controls. Each kind reserves names case-insensitively across active and archived rows. The same name can belong to both groups.
- Saving and archiving compare the original with the stored row inside a transaction. Restore archived categories before editing them. There is no permanent delete action.
- For new entries, show only active categories of the matching kind. Transfers have no category.

## Transaction operations

`TransactionRepository` uses `LedgerEntry` for financial fields. A `PostedTransaction` adds an optional description and creation and update timestamps. `find` reads one record. `observeAll`, `observeForAccount` and `observeBetween` emit newest-first history, including archived references. Both participants see the same transfer ID.

- **Create** — Allocate an ID once per submission and keep it for retries. Reusing a posted ID raises `DUPLICATE_ID`. Read the existing record with `find` before treating a retry as successful. Distinct submissions can have identical details.
- **Update** — Pass the complete original and the replacement entry with the same ID. `previewEdit` calculates the final ledger by substituting the replacement once. It checks both accounts, category compatibility and final totals. A description-only edit can retain archived references. Financial changes require active references. An unchanged posting time keeps its original opening-date eligibility for retained accounts, even after a time zone change.
- **Delete** — Pass the original version. The repository recomputes the remaining ledger before commit. Overflow rolls back the deletion. A transfer is removed from both accounts together.
- **Undo** — A confirmed deletion returns a single-use in-memory action. The snackbar offers it for up to ten seconds. Restoration compares both account records and the linked category against their deletion-time versions, checks the original ID is free and validates the full restored ledger in one Room transaction. It preserves creation time and posting time, advances the version, and never persists deleted history outside the ledger.
- **Conflicts** — Updates and deletes compare the complete stored row, including timestamps, within a Room transaction. A missing or changed original raises `ENTRY_CHANGED`. A no-op keeps the previous timestamp. Each real edit preserves creation time and advances update time by at least one millisecond.
- **Input** — Use positive integer poisha. New or retimed entries cannot be in the future because every posting contributes to current balances. Blank descriptions become null after trimming. Descriptions are limited to 500 characters. Omitting the description on update preserves it and passing null clears it.

Rejected writes raise `LedgerViolation` with a typed reason, including `OVERFLOW` when the result cannot be represented. Database errors and coroutine cancellation propagate. The full ledger is scanned for write validation. No parallel balance cache or schema migration is required.

## Balances and transaction entry

Home and Activity collect a single `FinanceOverview` from `TransactionRepository.observeOverview()`. Each invalidation reads the accounts, initialized categories and ordered postings in one Room transaction. Both the overview and Accounts use the same ledger calculation. History includes archived references. Home starts with this month’s cash flow and the five most recent rows across all dates. Activity lists the entire history. Both lists open details with the full description, posting time, creation and modification times. Edit keeps the selected version for conflict detection. Duplicate pre-fills an independent draft with a new ID and the current time. Both require Save. Delete previews account balances and requires confirmation.

The editor holds a stable submission ID in a ViewModel, accepts Bengali or Latin decimal digits and requires a positive amount. A single active account is preselected. Switching types clears incompatible selections. The editor warns about negative balances and the repository validates inputs again before commit. New drafts use the local date and time when opened. Both fields are editable. An unchanged timestamp retains its original millisecond and offset, including during daylight saving overlaps. A copied archived reference requires an explicit active replacement or clearing an optional category. Scheduled transactions are excluded. Each refresh reads history in batches and retains the full overview in memory.

## Privacy
No account or backend is required. System automatic backup is disabled and backup/extraction rules exclude application data. Users can [back up and restore](RELEASE-1.0.0.md#upgrade-and-recovery) through Settings. ZIP contents are encrypted. Exported CSV is plaintext. App lock controls UI access and does not encrypt Room. Do not include real financial data in source control or test fixtures.

## Activity search and filters

Activity keeps the applied query and any uncommitted filter choices in the finance ViewModel. The app owns the list position across tab changes and configuration changes. Search text and filters are not persisted to Room. Home always uses the original unfiltered overview.

- Search uses Unicode normalization, case folding, Bengali digit conversion and ungrouped amounts. All terms must match the same posting, possibly across fields. Account names on both sides of a transfer are included.
- Selected accounts form a union, as do selected categories. Other conditions intersect. Account status and account ID must match the same participant. An archived reference is searchable. Transfers are neither categorized nor uncategorized.
- Date limits are inclusive local days. Weeks start on the device locale’s first weekday. Rolling ranges include today. Chronological sorts group by date. Amount sorts span the full result set, breaking ties by newest posting time then descending ID.
- Matching income minus expenses gives net cash flow. Each transfer contributes once to separate turnover, which can exceed a signed 64-bit balance. A search shows the match count below the search field.
- Indexing, filtering and sorting run off the UI thread. The index belongs to a single committed overview and local calendar. Text is normalized on first search. A new snapshot or calendar change replaces the index. The list renders only visible rows.

## Account details and history

Both active and archived cards open details. Edit and status changes have explicit controls. Archive and restore always require confirmation. Active accounts can start an income, expense or transfer draft with the selected account prefilled. The repository checks archive status again at commit.

- Details use the account and postings from one committed finance overview. Each transfer is outgoing on its source and incoming on its destination. Separate totals preserve the distinction between transfers and cash flow.
- Running balances use the opening amount and every posting in ascending time and ID order. They use wide integer poisha because a historical balance or total transfer volume can exceed the final balance storage range. Filtering leaves each posting’s original balance intact. Amount sorts omit the running balance.
- Account history restricts the source rows before applying its own search and filters. Clearing filters stays within that account. The main Activity query remains independent. Tapping a posting opens the shared transaction details.
- Sort by name or balance, optionally within account type. Hiding zeros only affects visible rows. Counts and total funds include hidden accounts. These display options last for the current app session.

## Smart Home dashboard

Home derives the original cards from one committed finance overview. The optional wealth cards share a current snapshot from RoomWealthRepository. The selected period applies to cash flow, category spending and the daily chart. Balances, active account previews and the newest 3, 5 or 10 transactions span the full ledger. Opening balances and transfers never count as income or spending. Account previews open details. The quick actions preselect the posting type, with a general Add transaction button available when the shortcuts are hidden.

Dates use the device time zone. Partial months compare through the same day of the previous month, capped at its end. Completed months compare in full. Year to date compares through the same date last year. All time has no previous period. Cash flow ratio is net cash flow divided by income, reported to one decimal place or shown as unavailable for zero income. The top five expense categories include uncategorized entries, and the rest are combined. The chart shows up to seven days ending on the last date in scope. Tap a bar for its exact value.

The dashboard DataStore holds layout, default period, recent count and shared Home and Insights amount visibility. Savings profiles and the monthly target use a separate store. The current period selection is temporary. Resetting the layout preserves the visibility choice. Home waits for settings before rendering amounts. Hidden mode masks balances, account previews and recent amounts, omits transaction descriptions and suppresses financial charts. Insights also stops collecting wealth data while masked. Other tabs and detail screens still show the underlying records.

### Transaction entry and projected balances (M3.6)

The editor normalizes a leading decimal point before parsing Latin and Bangla digits into exact poisha. It previews changes on a background dispatcher using the committed overview and the same ledger rules as Save. Edits replace one posting and show every affected account, including accounts removed from a transfer. Copies use a new draft ID. A changed posting invalidates the preview. Room checks the current ledger again when saving.

Category search uses active categories of the matching type and promotes up to three distinct recently used categories. Explicitly saving a category is independent of posting the draft. Category history matches stable IDs across renames and archival.

### Performance and accessibility (M3.7)

Room reads the overview in ordered batches of 512 using the existing timestamp and ID index. All pages share one transaction. The overview still retains the full history for reporting and reconciliation. Activity defers date grouping until first use. Category history and ledger projections run off the main thread. A ledger snapshot validates its baseline once and copies account totals for each projection, reversing the original entry before applying edits. Intermediate values remain wide until final overflow checks.

Android saved state retains the transaction draft, its initial form and the original edit version. Recovery never issues a write. The submission ID remains stable across recreation. To bound saved state, malformed drafts over 1,024 amount characters or 4,096 description characters are excluded.

#### Device verification

The [M14 results](M7-QA.md#samsung-m14-performance-results) distinguish Android first display from the owner's observed time to a usable balance. Use the [device protocol](M7-QA.md#samsung-m14-test-protocol) with disposable data for regression testing.

## Automatic backups

Starting in M8.3, Home offers optional setup. Use **More → Settings → Backup → Automatic backups** to choose a writable subfolder and keep a separate copy of the passphrase. Enabling or saving the schedule writes a verified backup immediately. Back up now forces a new copy. Disabling releases folder access and removes the local wrapping key. Existing archives remain readable with their original passphrases.

A persisted Android JobScheduler job checks the deadline every six hours, subject to power management. The next check is measured from a successful run, including an unchanged check, in local calendar days (1, 3 or 7) or one calendar month. Short months clamp to their final day. After repeated failures Finora posts a private status alert if permitted.

The device-only schedule, folder grant, Android Keystore-wrapped secret and file journal stay outside the ZIP. No broad storage permission is needed. A chosen provider may sync files. The job can run while app lock protects the UI.

The automatic writer shares the manual ZIP format and serializes with manual backup and restore activation. It compares the payload digests without the timestamped manifest. Only recorded document URIs with matching names and verified contents are eligible for rotation. A third file can exist during verification or until an interrupted deletion succeeds. The next run reconciles the journal before writing again. Incomplete or externally changed files may require manual cleanup. Previous folders and files from other installations are outside the active two-copy limit.

## Bulk transaction import

Open **Activity → Add transaction → Bulk import** before editing a transaction. When there are no active accounts, open Bulk import directly in Activity. The two template buttons save plain UTF-8 files. Replace the sample rows before importing. For a Finora export with 13 columns use **Settings → Import CSV**. Encrypted ZIP recovery remains separate.

```csv
date,type,amount,account,category,to_account,note
2025-01-01,income,30000,Bank,Salary,,January salary
2025-01-02,expense,150,Cash,Food,,Breakfast
2025-01-03,transfer,5000,Bank,,Cash,Withdrawal
```

The CSV header must contain all seven names exactly once. Quote commas and multiline notes, and double embedded quotes. JSON accepts an array of objects with the same names. Omit optional fields or use empty strings.

```json
[
  {"date":"2025-01-01","type":"income","amount":"30000","account":"Bank","category":"Salary","note":"January salary"},
  {"date":"2025-01-02","type":"expense","amount":"150","account":"Cash","category":"Food","note":"Breakfast"},
  {"date":"2025-01-03","type":"transfer","amount":"5000","account":"Bank","to_account":"Cash","note":"Withdrawal"}
]
```

- Required fields are `date` (YYYY-MM-DD, local day, through today), `type` (income, expense or transfer), `amount` (positive decimal with up to two fractional digits in the current base currency, no grouping or conversion) and `account`. JSON amounts may be numbers or strings. All other fields are strings.
- Transfers require a different `to_account` and no category. Other rows allow an optional `category` and no destination. Notes are optional up to 500 characters. Names are limited to 60 characters.
- Each file can contain up to 2,000 records, 200 distinct names and 2 MiB. Structural errors stop parsing. Correct row errors before confirming. Error downloads include row numbers and reasons.
- Review name matches, choose an active account or create one with a type and zero opening balance on its earliest imported date. New categories follow the transaction type. New records are created only on commit.
- Repeat detection compares local day, type, amount, mapped accounts, category and trimmed note against earlier rows and existing transactions. Even a different file format can match. Review intentional repeats individually.
- Choose a new destination and passphrase for a verified recovery ZIP. The app rechecks the preview and writes all records in one Room transaction. Undo from the summary before leaving. Undo is blocked if ledger data or portable preferences have changed. Keep the recovery ZIP for later recovery.

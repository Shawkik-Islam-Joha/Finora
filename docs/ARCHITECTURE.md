# Architecture

Finora starts with one Android application module and a small Compose UI layer. M1 uses saveable selection state for top-level navigation without introducing dependencies. Navigation Compose can be introduced when nested transaction flows require it.

M2.1 adds [Room storage](#local-database) under `data/local`. Later segments will add repositories, ledger rules and ViewModels with StateFlow. DataStore is planned for nonfinancial preferences.

## Local database

`FinoraApplication` owns a lazy, process-wide `FinoraDatabase`. Room opens the app-private `finora.db` on first use. An empty install has no accounts, categories or transactions. The M1 screens do not read or write the ledger yet.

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

Run `./gradlew :app:testDebugUnitTest :app:lintDebug` for local checks. Run `./gradlew :app:connectedDebugAndroidTest` with a connected emulator or device to exercise the actual SQLite implementation and existing UI tests. On Windows use `.\gradlew.bat` in PowerShell. Each database test opens a separate temporary file and removes it after the test.

## Ledger invariants (planned)
- Store currency amounts as integer minor units, never floating point.
- A transfer is a single atomic operation between two accounts, and is neither income nor expense.
- Opening balances are not income. Derive account balances from opening balances and ledger entries.
- Savings are account balances or designated allocations, not additional earned money.
- Gold inventory is a separate asset (weight and units), not cash available to spend.
- Use BDT initially, and avoid aggregating different currencies without conversion design.

## Privacy
No account or backend is required. System automatic backup is disabled and backup/extraction rules exclude application data. Manual backup and restore must be designed and tested before storing important financial data. Do not include real financial data in source control or test fixtures.

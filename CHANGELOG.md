# Changelog

## Unreleased (0.2.0-dev)

### M2.6 · Balances and UI integration

- Connect Home to available funds, savings, archived balances, combined funds and all-time income and expenses.
- Add a shared transaction form on Home and Activity with active accounts, compatible categories, a date and an optional description.
- Show the latest three entries on Home and read-only history in Activity. Include archived references and show transfers once.

### M2.5 · Transaction operations

- Add local repository operations to create, read, edit and delete income, expenses and transfers.
- Expose ordered history for the ledger, individual accounts and date ranges. A transfer appears once in the ledger and on both accounts.
- Protect against duplicate submissions, stale writes, invalid references and balance overflow. Verify edits and rollbacks with JVM and Android database tests.
- Transaction entry and Activity integration follow in M2.6.

### M2.4 · Category management

- Add More → Categories with eight income and twelve expense categories on first use.
- Create and edit categories with custom icons and colors. Archive and restore them without losing transaction links.
- Prevent duplicate names within each group and protect edits against conflicting writes.

### M2.3 · Account management
- Create and edit six account types with opening balances and dates, custom icons, colors and notes.
- Show current funds, available balances, savings and archived amounts in Accounts.
- Preserve history when archiving or restoring. Reject duplicate names, stale edits, invalid dates and balance overflow.
- Add account validation, Room integration and Compose interaction tests.

### M2.2 · Financial domain engine
- Parse and format BDT amounts and check arithmetic for overflow.
- Calculate income, expenses, account balances and total funds from a consistent Room snapshot.
- Preview a new entry, reject invalid references and report negative balances.
- Test the engine on the JVM and exercise edits and deletions through Room on Android.

### M2.1 · Database foundation
- Add Room storage for accounts, categories and transactions with a versioned schema.
- Store transfers as single rows with two account references. Keep archived accounts and categories available for historical records.
- Check schema changes and run database and navigation tests on an Android emulator in CI.
- Keep the existing UI until the management screens and ledger integration are ready.

## 0.1.0 foundation
- Native Material 3 navigation with five destinations and empty states.
- Wallpaper-based dynamic colors and light/dark green fallback palette.
- Automatic backup disabled; privacy-oriented backup and device-transfer rules.
- Project documentation and initial navigation tests.

No transaction storage, savings calculations or manual backups are implemented in this milestone.

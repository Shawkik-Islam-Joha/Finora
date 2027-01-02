# Changelog

## [1.0.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0) · First stable release · 2 January 2027

- Find Financial reports and Advanced analytics under **More → Your money**. Customize Home in Settings.
- Choose date order and a system, 12-hour or 24-hour clock in **Settings → Appearance**. Display changes preserve stored amounts and reminder schedules.
- Open a payment alert to snooze it for 15 minutes. Alerts can arrive late under battery restrictions.
- Save encrypted ZIP backups without the file picker crash. Select CSV exports even when a storage provider labels them differently. Check the preview before importing.
- Review large ledgers with faster deposit loading and improved chart accessibility.
- Distribute source and a production-signed APK. See [installation and recovery](docs/RELEASE-1.0.0.md).

## 0.9.0 · Backups, privacy and reminders

- Save manual AES-encrypted ZIP backups. Preview and verify a replacement, create a safety copy and recover after an interrupted restore.
- Export filtered transactions to unencrypted CSV. Review IDs, similar purchases, invalid rows and projected balances before importing supported transactions.
- Protect app access with a PIN and optional biometrics. Set up offline reminders with private alerts, snooze and lock-aware navigation.
- Find appearance, Home layout, notifications and app lock in Settings. Preview custom RGB, Dynamic and preset palettes. Drag to reorder Home and hold the shaded button to confirm destructive actions.
- Remove unused accounts while protecting linked records. Use full-width date and filter controls and the new adaptive wallet icon.
- Keep Room schema 10 and upgrade from v0.2.0–v0.5.0. See [release checks and recovery](docs/M6-QA.md) for the original measurements. See [1.0.0 results](docs/M7-QA.md) for device follow-up.

## 0.5.0 · Budgets, reports and Quick Add

- Create fixed or income-based monthly budgets with adjustable start dates, category limits, alerts, rollover, daily allowances and projections.
- Select dates and explore interactive charts. Compare periods, reconcile opening and closing funds and expand transactions in in-app reports.
- Review local financial health indicators, formulas and recording gaps. Enable eight optional planning cards on Home.
- Use the More grid to reach Savings, DPS & FDR, Goals and reusable Quick Add templates. Record manually with one tap and undo accidental entries.
- Find the match count under active searches in Activity. Hold the animated confirmation button to delete records. Discard remains a tap.
- Upgrade Room to schema 10 and retain existing ledger, wealth and Home data. See the [upgrade and QA guide](docs/M5-QA.md).

## 0.4.0 · Savings goals, DPS and net worth

- Create savings goals, reserve funds, move allocations between goals and track monthly progress.
- Track DPS installments and fixed deposits. Link existing transfers, record actual interest and fees, and review settlement or renewal.
- Record gold and other precious metals, investments, ownership shares, valuations, dividends and partial disposals.
- Separate money lent and borrowed, track installments and record principal, interest and fees independently.
- View current and historical net worth in Insights. Missing prices leave totals incomplete. Home and Insights share amount masking. Five optional Home cards start hidden.
- Search long choice lists, adjust durations with Bangla or Latin digits and review continuous progress bars and signed history charts.

**Upgrade** with the same signing key and package. Room migrates schema 1 to 7 without converting existing accounts into contracts. Keep the existing installation and use synthetic data. Manual backups and downgrade support are unavailable.

**Known limitations** include manual prices, history reconstructed from the current corrected ledger and slower historical refresh on stress datasets. See [device checks](docs/M4-QA.md) and [performance measurements](docs/M4-PERFORMANCE.md).

## 0.3.0 · Smart dashboard and transaction management

- Float Add actions above scrollable lists, tighten account filter spacing and remove the trailing dots from spending bars.
- Dismiss the keyboard and clear input focus before saving. One intermittent API 37.2 emulator crash after duplicate Save remains unconfirmed on retry.
- Customize Home, compare cash flow across periods, inspect daily and category spending and hide dashboard amounts.
- Open, edit, duplicate and delete transactions. Review the impact before deleting and use the temporary Undo action to restore an entry.
- Search, filter and sort Activity. Open an account for its running balance or a category for its history.
- Preview balances before saving, including both sides of transfers. Type mixed Bangla and Latin digits, search recent categories and create a category during entry.
- Improve repeated balance calculations, accessibility labels, chart targets, large-text navigation and Android draft recovery.

**Upgrading from v0.2.0** — The application ID and Room schema 1 are unchanged. Use an in-place update signed with the same key. Never uninstall or clear storage to resolve a signing conflict. Manual backups are still pending. See the [upgrade checklist](docs/M3-QA.md).

## 0.2.0 · Offline financial engine

Create local accounts, customize categories and record income, expenses and transfers. Home and Accounts show live balances in BDT. Activity shows read-only history. Use sample data until manual backup and restore are available.

### M2.7 · QA and release preparation

- Reconcile mixed postings, test exact BDT conversions and exercise concurrent writes against temporary Room databases.
- Verify persisted corrections, transfers, category labels and archived balances after reopening.
- Check activity recreation, automatic backup and Internet permission settings.
- Run the Android suite on APIs 26, 30 and 35 and check the optimized build on API 35.
- Fix an optimized-build startup crash caused by a Kotlin class losing package access. Keep a launch check for both light and dark modes.
- Display the build version in More.

### M2.6 · Balances and UI integration

- Connect Home to available funds, savings, archived balances, combined funds and all-time income and expenses.
- Add a shared transaction form on Home and Activity with active accounts, compatible categories, a date and an optional description.
- Show the latest three entries on Home and read-only history in Activity. Include archived references and show transfers once.

### M2.5 · Transaction operations

- Add local repository operations to create, read, edit and delete income, expenses and transfers.
- Expose ordered history for the ledger, individual accounts and date ranges. A transfer appears once in the ledger and on both accounts.
- Protect against duplicate submissions, stale writes, invalid references and balance overflow. Verify edits and rollbacks with JVM and Android database tests.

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

## 0.1.0 foundation
- Native Material 3 navigation with five destinations and empty states.
- Wallpaper-based dynamic colors and light/dark green fallback palette.
- Automatic backup disabled with exclusions for backup and device transfer.
- Project documentation and initial navigation tests.

No transaction storage, savings calculations or manual backups are implemented in this milestone.

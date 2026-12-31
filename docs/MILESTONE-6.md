# Milestone 6 · Privacy, data portability and reminders

**Target v0.9.0** · [Baseline v0.5.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.5.0) · [Roadmap](ROADMAP.md)

Keep Finora usable offline on Android 8.0 and later. Start with recoverable data before enabling app lock or bulk imports. Check an item only after implementation and verification. Record the relevant test, build or device result in the milestone PR.

## M6.1 · Data inventory and upgrade plan

See [Data inventory, compatibility rules and upgrade fixture](M6-DATA.md). [Android CI on 380d666](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52807757205) passed on API 26, 30 and 35, including optimized offline upgrade checks on API 35.

- [x] Map every Room schema 10 table and Preferences DataStore key to its backup, restore and CSV policy. Include linked postings, archived rows, budgets, recurring plans, goal reservations, valuations, Quick Add templates and Home settings.
- [x] Specify the [encrypted ZIP layout](M6-DATA.md#encrypted-zip-backup-v1), JSON restore sources, readable transaction CSV, stable IDs, format versions, integer poisha, date and time-zone rules, supported versions and handling of unknown fields. Separate portable user data from device credentials, pending jobs and temporary UI state.
- [x] Create a synthetic v0.5.0 fixture and independent expected balances, budget carry, holdings, debt, net worth and preferences. Include Bangla text, transfers, negative balances and missing prices.
- [x] Establish upgrade tests from schema 10 and retain earlier migration coverage. No destructive fallback. New locks and notifications default to off.

## M6.2 · Encrypted manual backup

[Android CI on fac1fdb](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52814176373) passed 110 JVM tests and 128 connected tests each on API 26, 30 and 35. The API 26 fixture passed independent 7-Zip extraction, wrong-password rejection, digest and CSV checks. Destination failures and low storage used simulated streams. Exercise the real Samsung picker, low storage and cancellation during M6.10.

- [x] Add **More → Your data → Backup** with a user-selected destination, passphrase confirmation and a clear warning that a lost passphrase cannot be recovered.
- [x] Write the five [ZIP v1 entries](M6-DATA.md#encrypted-zip-backup-v1) from one consistent Room and preferences snapshot. Encrypt every entry, including the manifest and full transaction CSV. Use a maintained library for authenticated encryption with password-based key derivation and fresh randomness. Keep the backup independent of the device and app PIN.
- [x] Exclude secrets, biometric keys and transient state. Keep Android automatic backup disabled. Never log records, file contents or credentials.
- [x] Reopen and verify the archive before reporting success. Test an independent AES ZIP reader with and without the passphrase. Reconcile CSV IDs and totals against JSON, including transfers, linked postings, Bangla, multiline notes, formula safety and empty data. Test cancellation, interrupted writes, unavailable destinations and low storage without damaging an earlier good backup.

## M6.3 · Safe restore and recovery

[Android CI on 0d452e9](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52822688119) passed on API 26, 30 and 35. Each emulator checked replacement, force-stop before confirmation, clean restore and reopen against the v0.5.0 fixture. API 35 restored in airplane mode. Fault injection covered database, both preference stores, reopen and the final switch. See [restore limits and recovery](M6-DATA.md#restore-and-recovery). Schema 10 contains no reminder rules or jobs. M6.8 owns schedule reconciliation when reminders ship.

- [x] Authenticate the manifest and every ZIP entry in isolation before touching live data. Enforce size limits and the exact entry list. Test duplicates, unsafe paths, missing or substituted files and plaintext entries. Restore from JSON only, never from the bundled CSV. Reject wrong passphrases, altered or truncated files, unsupported versions, broken links and invalid amounts.
- [x] Preview backup date, counts and totals. Explain replacement of local data, offer a safety backup and require a deliberate hold to replace. Cancel must leave everything unchanged.
- [x] Coordinate database and preferences replacement with rollback and recovery after process death. Keep device lock settings local. Refresh open screens and rebuild eligible reminders without duplicate posts.
- [x] Restore on a clean installation and over existing data. Reopen offline and compare the M6.1 fixture field by field, including links, reports, templates and balances. Test failure at each replacement stage.

## M6.4 · PIN and biometric app lock

[Android CI on db18398](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52844751826) passed on API 26, 30 and 35 with 112 JVM tests. Disposable installs exercised PIN setup, force-stop, secure windows, rotation, failed unlock, PIN fallback and background return from Backup. The tests check that protected controls are absent while locked. Biometric cancellation, enrollment invalidation and stale callbacks used simulated responses. See [device-only protection](M6-DATA.md#device-only-app-lock). M6.8 covers notification routes.

- [x] Add optional PIN setup, confirmation, change, disable and inactivity timeout. Require authentication to change protection. Document forgotten-PIN recovery before enrollment.
- [x] Use platform-backed credential protection, retry throttling and optional Android biometric authentication with PIN fallback. Never store a plaintext PIN.
- [x] Protect cold launch, background return, Recents previews, notification entry points and data operations. Preserve Home and Insights masking independently.
- [x] Test process death, rotation, timeout boundaries, failed attempts, biometric cancellation, enrollment changes and devices without biometric hardware. Confirm no financial content flashes before unlock.

## M6.5 · CSV export

[Android CI on 7085776](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52848634987) passed on API 26, 30 and 35. An independent Python CSV reader checked 10,004 rows from a 23-hour local day, two transfer directions, linked principal, quoting, Bangla and formula escaping. Exported income and spending matched the selected account’s period totals. Tests also covered rotation, header-only results, stale counts, occupied destinations and truncated writes. See [CSV filters and columns](M6-DATA.md#standalone-csv-export).

- [x] Add **More → Your data → Export CSV** with date and account filters, row count and a destination picker. Explain that CSV is readable and cannot restore the full app.
- [x] Reuse the M6.2 CSV writer for filtered exports. Document UTF-8 headers, stable IDs, timestamps, BDT decimals, account and category fields, notes and transfer destinations. Represent each transfer once. Identify linked principal separately.
- [x] Test Bangla, quotes, commas, multiline fields, spreadsheet formula safety, empty results and large exports. Reconcile exported totals with the selected ledger period.

## M6.6 · CSV import

[Android CI on 3fa2262](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52879771870) passed on API 26, 30 and 35 with 114 JVM tests. The [import tests](../app/src/androidTest/java/com/shawkikjoha/finora/CsvImportTest.kt) covered repeated imports, matching purchases, balance reservations, overflow, stale previews and rollback on the second insert. See [CSV import rules](M6-DATA.md#csv-import).

- [x] Support Finora’s documented transaction columns. Preview mappings, dates, accounts, categories and transfer pairs before saving. Flag unsupported linked records instead of converting them to ordinary income or expenses.
- [x] Reuse ledger validation. Report row numbers for malformed fields, overflow, missing or archived references, invalid transfers and conflicts. Detect repeated imports without silently dropping legitimate matching purchases.
- [x] Show the projected balance change and accepted, skipped and rejected counts. Require confirmation and apply accepted rows atomically. Cancel or failure must leave the ledger unchanged.
- [x] Round-trip supported entries through M6.5. Repeat the same import, simulate interruption and verify balances, budgets, reports and record counts after reopening.

## M6.7 · Local reminder rules

[Android CI on 37f42d0](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52904712450) passed on API 26, 30 and 35 with 119 JVM tests. [Rule tests](../app/src/test/java/com/shawkikjoha/finora/domain/RemindersTest.kt) cover calendar boundaries, time zones, lifecycle changes and portable validation. Emulator tests covered creation, pause, reopening, resume and encrypted backup staging. See [local reminder rules](M6-DATA.md#local-reminder-rules). See M6.8 for delivery.

- [x] Add **More → Reminders** for creating, editing, pausing, resuming and removing reminders. Support one-time and repeating dates, local time and a next-occurrence preview.
- [x] Cover standalone payment reminders, DPS installments, deposit maturities, debt due dates and goal deadlines. Define behavior for completed, archived, edited and deleted source records.
- [x] Test month-end clamping, leap days, daylight-saving changes, travel and missed occurrences. A reminder never creates a transaction or executes Quick Add.

## M6.8 · Android notifications and navigation

[Android CI on 83924bc](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52909261068) passed on API 26, 30 and 35 with 123 JVM tests. The [emulator fixture](../app/src/androidTest/java/com/shawkikjoha/finora/NotificationTest.kt) exercised private posting, snooze, dismissal, goal resolution, cancellation and cold and warm PIN-gated navigation. API 35 also checked permission denial and posting under Battery Saver in airplane mode. Tests advanced the scheduler clock and launched the notification intent directly. They did not measure real alarm latency. [Delivery tests](../app/src/test/java/com/shawkikjoha/finora/domain/DeliveryTest.kt) simulated missed dates, clock changes, restart state and stale records. The final item stays open for [Samsung M14 verification](M6-DATA.md#samsung-m14-verification).

- [x] Schedule locally using Android-supported background work. Explain timing limits, request notification permission only on opt-in where required and handle denied permission or disabled channels.
- [x] Use private notification text by default. Support snooze and dismiss. Route taps through app lock to the correct record with a safe fallback for missing records. Check cold and warm delivery while locked without exposing record details.
- [ ] Reconcile schedules after restart, reboot, time changes, edits and restore. Deduplicate deliveries and cancel obsolete work. Verify offline behavior and battery restrictions on emulators and a Samsung M14.

## M6.9 · App icon and Android launcher integration

[Android CI on 30f445d](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52911361788) passed on API 26, 30 and 35. The [launcher test](../app/src/androidTest/java/com/shawkikjoha/finora/LauncherIconTest.kt) verified the packaged icons and safe circle at 4× density. API 35 also confirmed matching monochrome coverage. Reviewed circle, rounded square, squircle and sample themed previews, plus 48, 96 and 192 pixel exports. See [editable artwork, previews and Play asset](../branding/README.md). Final launcher testing remains in M7.

- [x] Design an original Finora mark, review small-size legibility and contrast, and retain editable artwork.
- [x] Replace placeholder launcher resources with adaptive foreground and background layers, a monochrome layer for Android 13+ themed icons and suitable density and round-icon resources.
- [x] Verify manifest references, preview common launcher masks and prepare a 512×512 Play Store asset if needed. Keep final adaptive clipping, light/dark, themed and high-DPI release verification in M7.

## M6.10 · Integration, device QA and v0.9.0 release

[Release evidence and recovery guide](M6-QA.md) · [Android CI on 8745d03](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52930497397)

- [x] Check More navigation, accessible labels, large text, light/dark themes, keyboard handling and hold-to-delete. Keep Discard single-tap.
- [x] Exercise upgrade → backup → restore → import → report reconciliation with 20,005 synthetic entries. Measure elapsed time, memory and responsiveness. Verify no duplicate transactions or reminders after reopening.
- [x] Run JVM, lint, schema, migration and emulator tests on API 26, 30 and 35, including an optimized offline build on API 35.
- [x] Update version metadata, README, architecture, changelog, recovery instructions and QA evidence.
- [ ] Complete the [physical Samsung M14 checklist](M6-QA.md#pending-physical-checks) for TalkBack, ZIP and CSV picker flows, preview totals, safety backup, cancellation, hold-to-replace, fingerprint enrollment and fallback, Recents, transitions and reminders.

Track final PR checks, merge, main verification, tagging the tested commit, publishing [v0.9.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.9.0) and pruning merged milestone branches in [PR #6](https://github.com/Shawkik-Islam-Joha/Finora/pull/6).

## Scope boundaries

No PDF generation, printing or PDF export of transactions, statements or Insights. No cloud account, automatic remote sync or scheduled financial posting. CSV is for transaction portability. The encrypted ZIP contains the full portable dataset in JSON and a readable transaction CSV. Only JSON supplies restore records.

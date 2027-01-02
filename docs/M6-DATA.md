# Portable data and in-place upgrades

Finora 1.0.0 (version code 7) retains the v0.9.0 package, Room schema 10 and encrypted ZIP format v1. The following tables describe the current backup contract. [Upgrade and recovery](RELEASE-1.0.0.md#upgrade-and-recovery) covers signing changes. [M7.4](M7-QA.md#m74-backup-restore-and-csv-recovery) records the automated and device tests.

## Room inventory

Include every column and row of each table below in encrypted backups, including nulls and inactive history. Use the [schema 10 snapshot](../app/schemas/com.shawkikjoha.finora.data.local.database.FinoraDatabase/10.json) for exact columns, types, constraints and foreign keys. Restore original keys and references into an isolated database. Do not replay events as new postings.

| Table | Primary key | Restore rule | Transaction CSV |
|---|---|---|---|
| accounts | id | Keep opening balances, dates, types, styles and archives | Reference IDs and labels only |
| categories | id | Preserve kind, appearance and archived IDs including starter rows | Reference IDs and labels only |
| transactions | id | Keep posted time, revision times, notes and both transfer endpoints | One row per posting, subject to rules below |
| wealth_events | id | Keep event kind and time before applying event references | Exclude |
| wealth_links | transactionId | Preserve transaction ownership and role so linked actions remain protected | Linked flag and role only |
| goals | id | Keep target, preferred account, status and archive state | Exclude |
| goal_allocations | eventId, goalId, accountId | Preserve signed reservation deltas without counting them as cash | Exclude |
| deposit_plans | id | Retain institution, dates, deposit type and linked account | Exclude |
| deposit_installments | id | Keep each dated obligation separate from paid amounts | Exclude |
| deposit_payments | eventId, installmentId | Restore payment splits against the original installments | Exclude |
| deposit_terms | planId | Preserve funding, schedule, fees, renewal chain and closed state | Exclude |
| deposit_actions | eventId | Retain corrections and reversal flags | Exclude |
| loan_terms | loanId | Keep funded state, original amount, terms and archives | Exclude |
| loan_dues | loanId, number | Retain installment sequence and principal, interest and fee components | Exclude |
| loan_receipts | eventId | Keep write-offs distinct from cash receipts | Exclude |
| investment_entries | eventId | Preserve operation, ownership and price history | Exclude |
| metal_details | holdingId | Keep exact weight, stones, purity and units | Exclude |
| metal_prices | id | Retain dated shared prices and deductions | Exclude |
| holdings | id | Preserve asset class, name and unit | Exclude |
| asset_movements | eventId | Restore quantities, basis, fees and event order | Exclude |
| valuations | id | Keep every dated quote and leave missing prices absent | Exclude |
| counterparties | id | Retain identities even when names match | Exclude |
| loans | id | Retain direction, opening event, principal, dates and party | Exclude |
| repayments | eventId | Preserve component splits and loan references | Exclude |
| budgets | id | Keep cycle anchors, caps, rollover modes and paused templates separate from snapshots | Exclude |
| category_limits | budgetId, categoryId | Keep units relative to plan type and preserve both warning thresholds | Exclude |

## Preferences inventory

Include dashboard and savings preferences in encrypted backups only. Update preferences stay on this device and are excluded from backup and restore. Exclude all preferences from CSV. Preserve absent optional values, empty sets and explicit false values separately. For each savings suffix, use the entire account ID after the first colon.

| Store | Key | Type | Restore rule |
|---|---|---|---|
| updates | automatic | Boolean | Device only. Default on and preserve explicit opt-outs |
| updates | wifi-only | Boolean | Device only. Exclude from backups and restores |
| updates | notifications | Boolean | Device only. Exclude from backups and restores |
| updates | interval-days | Int | Device only. Default 7 days, with 1 and 30 days available |
| updates | last-check | Long | Device only. Exclude from backups and restores |
| updates | skip | String | Device only. Exclude from backups and restores |
| updates | later | Long | Device only. Exclude from backups and restores |
| updates | include-prereleases | Boolean | Device only. Default to stable releases on a new install |
| dashboard | order | String | Preserve ordered comma-separated Home section names |
| dashboard | disabled | String set | Keep hidden choices and default new optional cards to hidden |
| dashboard | recent | Int | Accept 3, 5 or 10 |
| dashboard | period | String | Validate the saved period enum |
| dashboard | month | String | Parse the custom year-month, required for CUSTOM |
| dashboard | masked | Boolean | Apply before displaying amounts |
| dashboard | quick-add-v1 | String set | Validate each JSON template and its unique ID, name, kind, decimal amount, source, destination, category and note. Keep archived references disabled for posting. Never execute a template on restore |
| dashboard | reminders-v1 | String set | Validate unique rule IDs, title, local time, recurrence, date or typed record reference and pause state. Exclude Android jobs and permissions |
| dashboard | appearance-v1 | String | Validate display mode, palette, 24-bit RGB and optional pure black, currency style, currency code, date format and clock preference. Dynamic uses the destination device wallpaper when supported. |
| savings | monthlyTarget | Long | Positive poisha when present |
| savings | institution:$id | String | Savings profile, at most 80 characters |
| savings | nickname:$id | String | Savings profile, at most 60 characters |
| savings | digits:$id | String | Empty or four digits, retain leading zeros |
| savings | rate:$id | String | Empty or validated decimal text, preserve precision |

## Encrypted ZIP backup v1

Create one passphrase-protected `.zip` from a single snapshot, independent of screen filters. Use a maintained library with interoperable authenticated AES-256 ZIP encryption for every entry, including the manifest and CSV. Reject legacy ZipCrypto and unencrypted entries. Use fresh randomness per entry. Keep names fixed and comments empty because ZIP metadata can be visible without the passphrase. Never put names, balances or other user data in archive metadata.

| Required root entry | Contents |
|---|---|
| `manifest.json` | Archive and payload versions, Room version, creation instant, source zone, row counts by table and preference counts by store. Bind the other four entries by name, uncompressed byte length and SHA-256 digest of each exact plaintext file inside this authenticated manifest. |
| `settings.json` | Both portable preference stores above, preserving types, dynamic keys, Quick Add and Home settings. |
| `transactions.json` | Every transactions row exactly once with all original fields, IDs, links by reference and timestamps. |
| `data.json` | The other 25 Room tables keyed by table name, including accounts, categories, wealth links, schedules, budgets and history. Include empty arrays. |
| `transactions.csv` | Human-readable UTF-8 view of all transactions, including linked postings. Use the CSV v1 columns below, one row per transaction ID, one row per transfer, proper quoting and spreadsheet formula protection. Include headers for an empty ledger. |

Use UTF-8 JSON. Read and write integer fields losslessly without floating-point conversion. Restore data exclusively from the three JSON data files after validating the manifest. The CSV is required for the reader and checked for integrity. Never import it during restore or use it to recover missing JSON. Standalone filtered CSV export and explicit CSV import are separate actions.

Stream entries without extracting arbitrary paths or leaving plaintext copies in shared storage. Enforce entry count, per-entry and total expanded size limits while reading. Reject missing, duplicate, extra, nested or unsafe names, links, mixed encryption, authentication failures and mismatched lengths, digests or counts. Verify the completed archive by reopening it before reporting success. Explain that extracting a file with a compatible ZIP reader leaves a readable copy outside Finora.

### Writer and compatibility notes

In **More → Settings → Your data → Backup**, enter the same passphrase twice and choose a new file. The minimum is 12 characters after trimming for the length check. Spaces are significant in the actual passphrase. Keep a separate copy of it. Finora has no recovery key. Use a reader with AES ZIP support such as 7-Zip. Only the contents are encrypted. File names, sizes and ZIP timestamps may be visible.

The [writer](../app/src/main/java/com/shawkikjoha/finora/backup/Backup.kt) uses Zip4j 2.11.6. Room serializes writers during the snapshot. Home, Quick Add and savings edits share a gate while both immutable preferences are read. The archive is streamed to private cache, reopened and authenticated against per-entry fingerprints, then copied to an empty document. Finora compares the saved bytes with that verified copy before reporting success. A provider must support reading the new file. A cancelled or failed write can leave a partial new document. Discard it and keep the previous verified ZIP.

- Manifest fields are `archiveVersion`, `payloadVersion`, `roomVersion`, `createdAt` (UTC instant), `zone`, `rows`, `preferences` and `files`. Each file record contains `bytes` and lowercase hexadecimal `sha256`.
- Each database JSON object maps table names to arrays of rows using schema column names and SQLite storage types. Boolean database columns remain integers. Settings map store names to key/value objects. Sets become arrays, and each Quick Add template stays a JSON string in its set.
- The CSV header is `id,timestamp,kind,amount_bdt,account_id,account,category_id,category,destination_id,destination,note,linked,role`. Data cells are quoted with doubled embedded quotes and CRLF row endings. Potential spreadsheet formulas get a leading apostrophe in CSV only. Use JSON for exact original text.

### Restore and recovery

Use **More → Settings → Your data → Restore** and choose the original Finora ZIP. Enter the backup passphrase. Review the source date, time zone and counts. Select **Show totals** to see funds, income and expenses. **Back up current data first** opens the backup flow. Save a separate file and keep its passphrase. Cancel to leave all current records active, or press and hold **Hold to replace data** for one second to switch to the verified backup. Finora returns to Home with fresh screens and no pending Undo. Restore replaces records and portable preferences together. It never merges transactions or executes Quick Add.

The [archive reader](../app/src/main/java/com/shawkikjoha/finora/backup/ArchiveReader.kt) accepts Finora v1 single-disk ZIPs with exactly five fixed entry names. It checks the central directory and local names, AES protection, entry authentication, lengths and hashes before loading records. Both the writer and reader enforce the following limits.

| Resource | Maximum |
|---|---:|
| ZIP on disk | 64 MiB |
| Total uncompressed contents | 128 MiB |
| Manifest | 64 KiB |
| Settings | 4 MiB |
| Each other entry | 64 MiB |
| Each table | 250,000 rows |

The reader caches the encrypted ZIP privately and loads JSON into a separate Room database and two preference files. SQLite enforces primary and foreign keys. The app reopens the staged files and checks preferences, ledger calculations, reservations, debt, deposit schedules, holdings, budget projections and wealth before offering confirmation. A verification failure leaves current data active. Check the passphrase, original ZIP, available space and app version before retrying.

A private [generation index](../app/src/main/java/com/shawkikjoha/finora/backup/Generation.kt) selects the three files as one set. Without an index the existing v0.5.0 files remain active. On confirmation, Finora syncs a temporary index then renames it atomically. If interrupted before the rename, startup uses the prior set. After the rename it uses the complete new set. Startup removes abandoned restore generations and retires the original files after a confirmed switch. Saved screens from an earlier dataset are discarded. This is process interruption recovery, not a user-facing undo feature. No device credentials, notification grants or OS jobs are restored. Reminder rules travel with the dashboard settings. After activation, the device rebuilds future alarms if alerts were already enabled here.

## Standalone CSV export

Open **More → Settings → Your data → Export CSV**. Choose **All time**, **This month** or **Custom**, then select all accounts or one account. Archived accounts remain available. Both dates are inclusive in the device time zone. The end boundary is the start of the following local day, so daylight-saving changes do not add or lose an hour.

Check the transaction count and choose a new file. The count excludes the header. An empty selection produces a header-only file. If the count changes while the picker is open, review the updated count and try again. The writer takes a consistent snapshot when the export starts. It checks that the destination is empty and verifies the saved bytes before reporting success. Discard incomplete files after cancellation or a storage error.

The standalone CSV is **private financial data** and is unencrypted. Anyone with file access can read amounts and notes even if Finora is locked or amounts are hidden in the app. Choose a trusted destination. Use **Backup** for full recovery. The CSV inside an encrypted backup always includes the entire ledger.

### Transaction columns

The two exports share the same UTF-8 writer and header order. Rows are sorted by posting time and then by stable transaction ID. Read with a CSV parser so quoted commas, double quotes, Bangla text and multiline notes remain intact. Import IDs into spreadsheets as text.

| Columns | Meaning |
|---|---|
| `id` | Stable transaction identifier. Each transaction appears once. |
| `timestamp` | ISO 8601 posting time with the local UTC offset at that instant. |
| `kind` | Stored transaction kind. Only `INCOME` and `EXPENSE` contribute to the corresponding cash flow totals. |
| `amount_bdt` | Positive BDT amount with two decimal places and no currency symbol or grouping. The kind determines direction. |
| `account_id`, `account` | Source account ID and current name. |
| `category_id`, `category` | Category ID and current name, empty when uncategorized. |
| `destination_id`, `destination` | Receiving account ID and name for a transfer. An account filter matches either endpoint without generating a second row. |
| `note` | Description with original line breaks and CSV escaping. |
| `linked`, `role` | Whether a wealth event owns the posting, and its role when present. Keep `PRINCIPAL` separate from ordinary income and expenses. |

Spreadsheet-sensitive fields receive a leading apostrophe, including formula prefixes after whitespace. Use the encrypted backup JSON for lossless original text. Account balances, settings, budgets, schedules and investment positions are outside the standalone export.

## Settings and themes

**More → Settings** groups Appearance, Base currency, Customize Home, notifications, App lock and data tools. Search by setting or keyword. **More → About** shows the installed version, privacy details and links to the project, releases, changelog and license.

**More → Settings → Appearance** previews System, Light and Dark with Dynamic, Forest, Mocha, Teal, Turquoise, Monochrome or Custom RGB. Dynamic follows the device palette starting on Android 12. Older versions use Forest. Custom RGB accepts each channel from 0 to 255 and displays the seed in hexadecimal. The app derives readable surface and foreground tones from the seed. Financial status colors and destructive warnings retain their meaning across palettes.

**Base currency** selects a symbol or short code for the entire ledger. Finora supports BDT, USD, EUR, GBP, INR, PKR, NPR, LKR, AED, SAR, MYR, SGD, AUD, CAD, CNY and THB. Values keep two decimal places with no exchange-rate conversion. The CSV field remains `amount_bdt`. Currency selection affects how values appear. Reports and exports preserve the same numeric values.

**Date and time** follow the system by default. Users can choose day-first, month-first, ISO or named-month dates and a 12-hour or 24-hour clock. Save appearance applies the preview. Reset to defaults restores System mode and Dynamic color, with system date and time formats.

The `appearance-v1` preference accepts the original mode, palette and RGB fields, five fields with pure black and currency style, or six with a currency code. A custom date or clock preference uses eight fields, adding date and clock settings after the currency code. Missing currency defaults to BDT. Restore validates the saved representation. Use 1.0.0 or newer to restore backups with the extended formats. Wallpaper, PIN, biometric enrollment and notification permissions stay on the device.

## Local reminder rules

**More → Reminders** saves rules and previews the next occurrence. Delivery is off until you enable it on this device. A reminder never posts a transaction, executes Quick Add or changes a balance.

| Rule | Eligible dates |
| --- | --- |
| Payment | Once, daily, weekly, monthly or yearly from the chosen start date |
| DPS installment | Each unpaid or partially paid installment on an open plan |
| Deposit maturity | Maturity of an open DPS or FDR |
| Debt due | Uncovered installments or the due date of an outstanding unscheduled debt |
| Goal deadline | Deadline of an active, unarchived goal below its target |

A link stores the record type and ID. Editing the record updates the dates and display name. Closing, archiving, completing or deleting a source leaves the rule available to edit or delete with no upcoming date. Reopening the same eligible record restores its future dates. A new record with a matching name never takes over the link. Pausing a rule suppresses its preview until resumed. Deleting a rule requires holding to confirm and leaves the source intact.

The first occurrence strictly after now wins. Missed occurrences are skipped, including on resume and restore. Monthly and yearly repeats clamp to the last valid day using the original anchor each time. A January 31 start returns to March 31 after February. A February 29 start returns to February 29 in leap years. Device local time follows travel. A daylight-saving gap shifts the occurrence forward by the gap. An overlap uses the earlier offset only.

The optional dashboard key **reminders-v1** holds a set of strings in settings.json. Each has eight pipe-separated fields in order — canonical UUID, local HH:mm, ISO start date or empty, cadence, paused boolean, kind, Base64 UTF-8 source ID or empty, and title (the remaining text, including any pipes). Linked dates come from the ledger. Restore rejects invalid fields and duplicate UUIDs. An older backup without the key restores an empty list. Older builds may reject an archive containing the new key.

## Reminder notifications

Turn alerts on in **More → Settings → Notifications**. Android 13 and later ask for permission only after you choose **Turn on**. A denial leaves the rules usable. Return to this control to open Android settings if the app or Reminders channel is blocked. Turning alerts off cancels pending work, snoozes and visible reminders on this device.

Finora uses one inexact wake-up alarm for the earliest occurrence or snooze. No network connection or exact-alarm permission is required. Android may batch or delay delivery in idle mode or under battery restrictions. Force-stopping the app suspends delivery until you reopen it. A delayed alarm must still match an eligible occurrence for today. Missed previous days are skipped.

Alerts contain generic text and no reminder title, party, amount or account. Expand the alert or open standalone payment details and choose **Snooze 15 min** to request another alert in 15 minutes. **Dismiss** and swiping away leave the next regular date intact. A tap carries an opaque token into the launcher. After unlock, Finora resolves it against the active ledger and opens the matching debt, deposit, goal or standalone payment reminder. Invalid or obsolete tokens show an unavailable message.

The device-only local-delivery preferences store opt-in, the active dataset and a per-rule delivery journal. Each entry tracks the rule revision, pending instant, last delivered local date, snooze instant and current notification token. These are excluded from ZIP and CSV. The scheduler checks the ledger again on alarm delivery, record or rule changes, app startup, reboot, package update, clock or zone changes and restore. Restore replaces previous alarms and never inherits another device’s notification permissions.

### Samsung M14 verification

Use synthetic records. With airplane mode on, schedule a payment and a linked due date. Compare normal and power-saving modes, with the screen locked and the app in the background. Record actual delay and Android battery settings. Check private lock-screen text, snooze, swipe, blocked channel recovery and PIN-gated taps after cold and warm starts. Reboot, move the clock or time zone, pay an installment and restore a backup. Confirm only the remaining eligible alerts appear once. Verify that disabling delivery removes pending alerts. Record device results separately from emulator evidence.

## CSV import

Open **More → Settings → Your data → Import CSV** and select a UTF-8 file with all [13 Finora columns](#transaction-columns) exactly once. The picker allows all file types because providers may assign different MIME types to CSV. The reader validates the file contents before preview. Column order can vary. The reader supports a UTF-8 byte order mark, quoted fields, escaped double quotes and multiline notes. Use the original export when possible. M6.6 doubles a literal leading apostrophe on export so the reader can distinguish it from spreadsheet protection. In older files an apostrophe immediately before a formula prefix can be ambiguous. Review the note before confirming.

Each preview row shows its starting line in the file. A malformed header, invalid UTF-8, unsafe file size or broken quoting stops the whole preview. Split large imports into files of at most 50,000 records and 16 million characters each. Keep individual fields within 8,192 characters and notes within 500.

- **Accepted** rows are new income, expense or transfer postings. The preview lists the transaction ID, date in the device zone, mapped account, category or transfer destination, amount and note. One transfer moves the amount once between two distinct accounts. No account or category is created.
- **Skipped** rows repeat the same ID and posting in the ledger or file. Reimporting a file adds no additional copies.
- **Rejected** rows include linked or principal records, conflicting IDs, invalid amounts and timestamps, future dates, invalid transfers, unavailable references, reserved-fund violations and balance overflow. For full history including linked events, use encrypted restore.
- **Similar** marks additional identical postings with distinct IDs. They remain accepted. Check these before confirming. Cancel and correct the file if any should be excluded.

IDs take priority over labels. If a reference ID is blank, the exact name must identify one existing record. A nonempty unknown ID never falls back to a name. Leave both category fields empty for uncategorized income or expenses. Use a positive BDT amount with at most two decimal places and a timestamp with UTC offset and at most millisecond precision.

Check the count and projected change in total funds and per-account balances. **Confirm import** saves only the accepted rows. The app repeats validation in a single Room transaction before inserting anything. If the preview has changed, reopen the file for review. Dismissing the preview saves nothing. A failed transaction rolls back the entire batch. CSV does not replace settings, budgets or existing history.

## Device-only app lock

App lock is off on new installs and upgrades. Enable it under **More → Settings → App lock**. Each cold launch requires authentication. The default idle timeout is one minute. Alternatives are five minutes, fifteen minutes or immediate locking when the activity stops in the background. Rotation retains the in-memory session without extending its lifetime. **Lock now** ends the session manually.

- The [credential store](../app/src/main/java/com/shawkikjoha/finora/lock/LockStore.kt) keeps an atomic record in the app’s private no-backup directory, outside the active dataset. It contains a random salt, a keyed verifier, policy and retry state. PBKDF2-HMAC-SHA256 derives verifier input, and Android Keystore signs it with a non-exportable HMAC key. PIN input is never included in saved activity state. This controls access to the UI. Room storage itself is unchanged.
- Five incorrect PIN attempts trigger a 30-second delay. Consecutive failures double the delay up to 15 minutes. A correct PIN resets the counter. The delay uses elapsed time and survives app restarts. The backup passphrase is independent.
- Optional strong biometrics require an Android Keystore operation authorized by the system prompt. A canceled prompt, a missing authenticator or a key invalidated after enrollment changes leaves the PIN path available. To re-enable biometric access, verify the current PIN and save the biometric setting again.
- Opening a ZIP never enrolls, changes or removes protection. A clean installation must set its own PIN. Existing device protection remains in place after restore. No lock state is portable through CSV or ZIP. The single launcher activity gates incoming intents. Notification routing waits for unlock.

## Format and validation contract

- Use a separately versioned encrypted container and logical payload, initially version 1 each. Authenticate the version metadata, source schema, creation instant, source zone and record counts. Only schema 10 is planned for payload v1 initially. Older app databases upgrade in place using Room first. Never infer compatibility from the app version alone.
- Treat IDs as opaque UTF-8 strings. Preserve composite identities, enum names, Unicode, nulls and order-sensitive fields. Keep signed 64-bit BDT poisha exact and use wide sums. Preserve decimal strings for rates, units and ownership. Percentage allocations use basis points, fixed limits use poisha.
- Preserve instant fields as Unix milliseconds and calendar dates as epoch days. Keep cycle-day and frequency settings as rules. Never shift a due date when restoring across zones. Group transactions using the destination device zone and disclose possible period changes.
- Reject unsupported versions, unknown required features, duplicate keys, invalid enums, dangling references, corrupt counts and invalid numeric ranges before replacement. Only explicitly optional, nonfinancial metadata may be skipped. Block export of unmapped durable fields until reviewed. Never silently drop user data.
- Coordinate all writers, including recurring budget materialization, during snapshot capture. Stage Room and both preferences stores together. Verify SQLite integrity, foreign keys, reservations, balances, holdings, schedules and reports before activation. Preserve the old generation until a successful reopen. Use a durable recovery marker to finish or roll back interrupted swaps before exposing the UI.
- Exclude Room implementation tables, WAL/SHM files, computed totals, caches, drafts, navigation, pending Undo, PIN material, Keystore keys, biometric enrollment, notification permissions, alarms, worker IDs, URI grants and logs. Keep existing device protection on replacement. New installs and upgrades without prior protection start with lock and notifications off. No permission prompt, schedule or new posting on upgrade. Keep portable reminder rules separate from device jobs.
- CSV v1 is UTF-8 transaction exchange. Preserve ID, timestamp with offset, kind, exact BDT decimal, account/category IDs and names, destination, note and linkage marker. One transfer is one row. Linked or principal rows are informational only. Reject unsupported rows and unresolved mappings in preview. Reimporting an unchanged ID is a no-op. Flag conflicts and potential duplicates for review. CSV cannot reconstruct a backup.
- Keep Android automatic backup disabled. No PDF, printing, network dependency or remote sync.

## Upgrade evidence and reusable fixture

See [M7.3](M7-QA.md#m73-install-and-upgrade-results) for the full upgrade matrix through v0.9.0. For the v0.5.0 fixture, CI builds the immutable v0.5.0 source and compiles [SchemaTenProbe](../.github/scripts/SchemaTenProbe.kt) into its test APK. Seed through actual repositories, replace in place with the same signing key, inspect the upgraded records, add a valuation and force-stop before rechecking. Preserve the v0.2–v0.4 probes. API 35 also opens the upgraded optimized app offline in both themes before debug inspection.

| Synthetic input | Independent expected result in poisha |
|---|---|
| Cash 100000 + income 10001 − transfer 5000 − tea 1250 + borrowed principal 10000 | 113751 |
| Savings 20000 + transfer 5000, with 4000 reserved | 25000 balance, 21000 free |
| Other account starts at zero and spends 250 | −250 |
| Available cash plus other, then add savings once | 113501 available, 138501 total |
| June 2025 limit 5000, expenses 1250 + 250 | 3500 July carry, 8500 adjusted July allowance |
| Two units without a quote, then a 1500 unit price | Initially incomplete, then 138501 + 3000 − 10000 debt = 131501 net worth |

The fixture also checks an archived Bangla category, a comma in a Bangla note, a paused recurring budget, a category limit, a linked loan, Home settings, Quick Add and a savings profile. Compare these values before backup and after restore. Schema 10 → 10 tests binary replacement and persistence. When a new schema is introduced, retain 10.json, add the migration and update the candidate assertion. Never use destructive fallback.

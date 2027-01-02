# Milestone 8 · Finora 1.1.0

**In progress** · Started 2 January 2027 · Target version code 8 · [Roadmap](ROADMAP.md)

The current stable release is [1.0.0](RELEASE-1.0.0.md). These are planned changes. Check off work after verifying it and record evidence for release decisions.

## M8.1 · Responsive forms and dropdowns

- [x] Build a reusable Material 3 dropdown with a visible field label, full option names, selected state, keyboard and TalkBack support.
- [x] In New/Edit goal, use dropdowns for goal type, optional savings account and allocation method. Allow clearing the account. Keep priority buttons when they fit.
- [x] Replace crowded account type and asset class grids. Keep color swatches and short choices such as acquisition method visible when space permits.
- [x] Audit other forms and filters for mid-word breaks, clipping, uneven heights and alignment. Center button labels and switch to dropdowns when space runs out.
- [ ] On the Samsung M14, check keyboard and TalkBack navigation, narrow screens, large fonts, custom fonts, rotation, scrolling and reachable Save/Cancel actions against the M14 examples.

[Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53284170418) passed all seven jobs on the M8.1 implementation. Compose tests cover switching between chips and a dropdown at 200 dp and double font scale, searching 1,000 options, changing account type and clearing then restoring the preferred savings account. Multi-select Activity filters wrap whole chips so multiple selections stay visible.

## M8.2 · In-app PIN keypad

- [x] Use a themed 0–9 keypad for setup, confirmation, unlock, PIN changes and verification. Suppress the system keyboard for app PINs only.
- [x] Add animated masked indicators, backspace, optional haptics and a biometric shortcut. Auto-submit once at the known PIN length and support existing PIN lengths.
- [x] Preserve retry limits, lockouts, PIN fallback and biometric enrollment handling. Clear sensitive input on backgrounding and never expose the entered PIN in logs, saved state or accessibility announcements.
- [ ] Test rapid taps, mistakes, rotation, TalkBack, lock-screen return and notification navigation with existing and new PINs.

[Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53290548855) passed enrollment, mismatch correction, PIN replacement, timeout, protected notification navigation and upgraded ledger checks. The keypad uses the existing six-digit policy and respects Android touch feedback settings. Verify TalkBack, haptics and biometric fallback on the M14 before closing device QA.

## M8.3 · Automatic encrypted backups

- [x] Offer setup once on first launch and once to upgrading users. Support skipping, enabling later, changing folders and disabling in Settings → Backup.
- [x] Use Android’s folder picker and persist only the selected folder grant. Explain provider sync and handle cancellation, lost access and unavailable storage without broad storage permissions.
- [ ] Reuse the [encrypted ZIP format](M6-DATA.md#encrypted-zip-backup-v1). Protect the local backup secret with Android Keystore. Verify recovery on another device using the user's passphrase alone. Explain lost-passphrase risks.
- [x] Schedule unique background work for daily, every three days, weekly or monthly backups. Define month-end behavior, show estimated next run and last success, and support Back up now.
- [x] Skip unchanged scheduled snapshots, avoid concurrent writes and retry transient failures. Show persistent failures in Settings and notify when permitted.
- [x] Keep at most two completed automatic copies. Stage and verify the replacement before retiring the oldest. Reconcile interrupted rotation safely and never delete manual backups or unrelated files.
- [ ] Test low space, reboot, power saving, revoked access, invalidated keys, failed verification, skipped runs and recovery from either copy.

[Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53302499986) passed the initial rotation, calendar and ZIP recovery tests. Both test archives were restored with the original passphrase after removing the wrapping key. Cross-device and physical storage tests remain open.

On the M14 use a disposable ledger and a dedicated folder. Verify setup and skipping, keep a manual ZIP beside the automatic copies, create three changed snapshots and restore each retained copy on a second device. Confirm a scheduled check skips unchanged data. Repeat after reboot, battery saver, lost folder access and a low-space failure. Verify recovery and disablement in Settings. See [backup behavior](ARCHITECTURE.md#automatic-backups).

## M8.4 · Bulk CSV and JSON import

- [x] Add Activity → Add transaction → Bulk import. Preserve the [existing 13-column CSV importer](M6-DATA.md#csv-import) and keep backup restoration separate.
- [x] Offer downloadable UTF-8 CSV and JSON templates with matching examples for income, expense and transfer. Document date, type, amount, account, category, to_account and note, including required fields by type, ISO dates and base-currency precision.
- [x] Validate file size, row count, encoding, quoting, JSON structure, dates, amounts and transaction rules. Test Bangla, multiline notes and spreadsheet-safe error exports.
- [x] Match names carefully. Flag ambiguous, similar and archived records. Let users map names or confirm proposed account types and categories. Create approved missing accounts once with zero opening balance during import.
- [x] Detect repeated files, duplicate rows and existing transactions. Allow review of legitimate repeats. Reject same-account transfers and post each transfer once.
- [x] Preview row errors, duplicate decisions, new accounts and categories, totals and projected balances. Allow cancellation without ledger changes and provide a downloadable error report.
- [x] Verify a recovery backup before writing. Revalidate against current balances and save the confirmed batch atomically. Roll back new records and transactions together on failure.
- [x] Show an import summary and support undo of the last batch. Block unsafe undo after edits or later references and preserve pre-existing records.

[Templates and safety rules](ARCHITECTURE.md#bulk-transaction-import) · Quick CI compiles the Android tests. Run the following checks during full verification.

- [ ] Run BulkLedgerTest on the Android matrix for JSON parity, duplicate review, recovery failure, forced write rollback and guarded undo. Exercise both template downloads, file picking, cancellation, import and recovery on the M14.

## M8.5 · Transparent artwork and launcher compatibility

- [x] Verify the existing transparent foreground and cutouts. Supply a transparent standalone icon and use it on in-app surfaces where appropriate.
- [x] Evaluate launcher background treatment while preserving adaptive masks, monochrome theming and contrast. Document launcher limitations in [Branding](../branding/README.md).
- [ ] Check light, dark and themed icons, multiple masks, high density and Samsung One UI.

## M8.6 · About and release information

- [x] Populate version name, stable or prerelease channel, release date, build number, package and developer from release metadata available offline. Keep release date independent of install time.
- [x] Group Check for updates, What's new, release history and update preferences. Keep repository, issue reporting, licenses and privacy links accessible.
- [ ] Verify installed details against the signed APK and release record, including offline and development builds.

About reads the installed build identity and bundled developer and release date offline. Debug and undated builds show Development and Unreleased. The device-only channel preference controls release filtering. What’s new and Privacy work offline.

Before signing, set the version, build number and ISO release date in `app/build.gradle.kts` and refresh the bundled highlights. Compare About in airplane mode with APK badging and the GitHub publication date. Reinstall and verify that the date stays fixed.

## M8.7 · In-app updates

- [x] Check official GitHub releases on demand. Default to stable releases, exclude drafts, handle optional prereleases and compare versions correctly. Show installed and available versions, release date, size and notes.
- [x] Add Settings → App updates with automatic checks on by default, weekly frequency, Wi-Fi-only downloads on, prereleases off and update notifications on when permitted. Show last successful check, skip version and remind later controls.
- [x] Request explicit download approval. Show progress, cancellation and retry. Handle offline use, API limits, missing assets, insufficient space and interrupted downloads.
- [ ] Restrict network requests to update delivery. Review INTERNET, ACCESS_NETWORK_STATE and REQUEST_INSTALL_PACKAGES, update the privacy policy and CI checks, and test that no ledger data or identifiers from financial records leave the device.
- [x] Verify the asset digest, APK signature, trusted production signing certificate, package and strictly higher version code before installation. Reject tampering, wrong signers and downgrades.
- [x] Require installation confirmation and hand off to Android’s installer. Explain per-source approval only when needed. Handle denial and cancellation, clean up temporary files and retain a manual GitHub fallback.
- [ ] Test the first manual upgrade from 1.0.0 and a subsequent in-app upgrade using isolated signed test builds. Verify data, settings and app lock survive.

See [update privacy, release contract and QA](UPDATES.md). The network boundary has source checks and request tests. Runtime traffic inspection and signed upgrade checks remain open.

## M8.8 · QA and release

- [ ] Run financial reconciliation, migrations, backup recovery, import rollback, privacy, accessibility and performance regression tests. Compare with [1.0.0 QA](M7-QA.md).
- [ ] Verify clean install and upgrade on supported emulator APIs and Samsung M14. Record device results and outstanding limitations.
- [ ] Before merging, [manually run full Android CI](../README.md#android-ci) on the milestone branch. Verify all seven jobs and the launcher artifact upload without the Node 20 warning.
- [ ] Update README, changelog, architecture, privacy, recovery, template and upgrade documentation. Explain the one-time manual update and permission changes.
- [ ] Verify version 1.1.0 (8), production signing identity, source revision and APK SHA-256. Publish source and signed APK after release checks pass, verify downloads and close the roadmap milestone.

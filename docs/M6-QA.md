# Finora v0.9.0 · Upgrade, recovery and verification

**Historical QA · 0.9.0.** These fixtures and results apply to 0.9.0. Use the [1.0.0 verification record](M7-QA.md#published-release) for current results and the [recovery guide](RELEASE-1.0.0.md#upgrade-and-recovery) before changing installations.

Android 8.0+ · `com.shawkikjoha.finora` · version code 6 · Room schema 10

## Updating in place

This is a source release. No production-signed APK is attached. Use the same package and signing key as the installed build. If Android rejects the signature, stop and locate the original key. Uninstalling, clearing storage or attempting a downgrade puts local data at risk. The v0.5.0 build predates ZIP backup. Record account balances and reserved amounts before updating, then compare them after opening the new build.

## Make and check a recovery copy

These paths describe the tagged v0.9.0 build. In the pre-M7 update, open **More → Settings → Your data**.

1. Open **More → Your data → Backup**. Enter a passphrase twice, with at least 12 characters excluding outer spaces. Save a new ZIP. Preserve the exact passphrase separately, including spaces. Keep your last verified copy.
2. Open **Restore**, select that ZIP and enter the passphrase. Check the date, record counts and **Show totals** against the live ledger. Cancel to finish verifying without replacing data.
3. To recover, open the desired archive and choose **Back up current data first**. Save to a different file. Hold **Hold to replace data** for one second only after verifying the preview. This replaces the dataset and portable preferences. Existing device lock settings stay in place.
4. Recheck balances, reserves, transactions and reminder rules. If the wrong snapshot was selected, restore the separate safety copy. After interruption, reopen Finora and check the active data before retrying. Retain both files if verification fails.

There is no passphrase reset. The Finora PIN and biometrics are separate from backup credentials. A ZIP cannot reset a forgotten Finora PIN. Standalone CSV files are unencrypted and cannot recover linked records, preferences or reminder rules. See [format, limits and recovery](M6-DATA.md).

## Automated checks

[Android CI on 8745d03](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52930497397) passed on API 26, 30 and 35. Each emulator reported 161 connected test cases, including cases gated to separate fixtures. The matrix also covered 124 JVM tests, lint, schema checks, upgrades from v0.2.0 through v0.5.0 and optimized offline checks on API 35.

[Release controls](../app/src/androidTest/java/com/shawkikjoha/finora/ui/ReleaseControlsTest.kt) exercise a short Space press, sustained Enter and the accessibility long-click action at 1.8× font scale in dark mode. Discard takes one tap in light mode. Automated semantics checks cannot establish what TalkBack actually announces.

### Large ledger

The [upgrade runner](../.github/scripts/upgrade.sh) seeds an isolated v0.5.0 install with five baseline entries and 10,000 income rows. The [integration test](../app/src/androidTest/java/com/shawkikjoha/finora/ReleaseIntegrationTest.kt) checks BDT 11,385.01 after upgrade, adds one reminder and writes an encrypted ZIP. It adds 10,000 expenses, exports that day to CSV and removes the reminder. Staging the ZIP must leave the current balance intact. Replacing the dataset must recover the reminder and allow the CSV to be imported once.

Expected after import and process restart: 20,005 transactions, one reminder with notifications off, BDT 40 reserved, BDT 2,500 spending, BDT 8,885.01 closing funds and no foreign key violations. A second preview must skip all 10,000 rows. The test uses private files on disposable emulators. It does not exercise a document provider.

All three emulators matched these values before and after restart. Times below are milliseconds from a single debug run per API. CSV import includes parsing, preview and commit. Report time is for the first calculation.

| API | ZIP backup | CSV export | ZIP restore | CSV import | Repeat preview | Report | Highest sampled PSS (KiB) | Longest main loop interval (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 26 | 1,259 | 310 | 2,785 | 3,772 | 633 | 730 | 105,611 | 52 |
| 30 | 643 | 185 | 1,682 | 2,550 | 639 | 731 | 221,049 | 55 |
| 35 | 1,084 | 609 | 983 | 1,813 | 301 | 225 | 147,203 | 57 |

Process proportional set size (PSS) was sampled before and after operations, including the reopened report. Actual peaks may be higher. A coroutine scheduled every 50 ms on the main thread measured dispatch intervals during the round trip. Frame rendering and physical device performance require separate testing.

## Pending physical checks

Use synthetic data on a Samsung M14. Record the build SHA, Android and One UI versions, steps and observed results. Do not use a live ledger for replacement tests.

- Navigate More and Settings with TalkBack and large text in both themes. Check focus order, names, hold instructions, early release, one successful deletion and single-tap Discard.
- Use Samsung’s picker for ZIP creation, preview, safety copy, replacement and CSV export/import. Cancel each picker and try a wrong passphrase. Check unchanged totals on cancellation or failure, then reconcile restored totals and repeated CSV import.
- Test fingerprint unlock and cancellation, changed enrollment and PIN fallback. Check Recents, cold and warm notification launches, backgrounding and transitions for flashes of private content.
- Run the [offline, reboot and battery restriction checks](M6-DATA.md#samsung-m14-verification). Check for delayed or duplicate reminders.

See [M7.8](M7-QA.md#m78-launcher-icon-and-android-presentation) for the completed launcher checks.

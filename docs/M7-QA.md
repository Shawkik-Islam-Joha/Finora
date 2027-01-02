# Finora 1.0.0 · Release QA record

[Checklist](MILESTONE-7.md) · [Roadmap](ROADMAP.md) · [Milestone PR](https://github.com/Shawkik-Islam-Joha/Finora/pull/8)

## Published release

**[Finora v1.0.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0) · 2 January 2027 · [39/39 complete](MILESTONE-7.md)**

[PR #8](https://github.com/Shawkik-Islam-Joha/Finora/pull/8) merged into `main` at `10e1b6a`. The initial [main run](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53258886027) timed out reopening a deleted reminder. The test now exercises Android's actual activity and accessibility windows, waits for focus to return and distinguishes the next dialog by its window ID. [All seven jobs](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53268038372) passed at [36ceec9](https://github.com/Shawkik-Islam-Joha/Finora/tree/v1.0.0), including three consecutive API 35 reminder runs. The merged branch was removed.

| Release check | Verified result |
| --- | --- |
| GitHub | Latest stable release, published at 14:22 Dhaka time. One signed APK plus both automatic source archives. |
| Tag | `v1.0.0` resolves to `36ceec968f72f742b1ed64b94a510edecec25b84`. |
| Source comparison | [Changes since the signed build](https://github.com/Shawkik-Islam-Joha/Finora/compare/ec2809208135ecb6da1f10045379a11aa5852b90...v1.0.0) affect docs, ignore files, instrumentation and CI only. Application code, resources, dependencies and build configuration match the tested revision. |
| Source downloads | All 374 files in each of the [ZIP](https://github.com/Shawkik-Islam-Joha/Finora/archive/refs/tags/v1.0.0.zip) and [tar.gz](https://github.com/Shawkik-Islam-Joha/Finora/archive/refs/tags/v1.0.0.tar.gz) matched the corresponding Git blobs. |
| [Finora-1.0.0.apk](https://github.com/Shawkik-Islam-Joha/Finora/releases/download/v1.0.0/Finora-1.0.0.apk) | 4,412,321 bytes. The downloaded SHA-256 matched the tested APK and GitHub asset digest. Android apksig verified v2 and v3 with one signer. [CandidateSigner](../scripts/CandidateSigner.java) returned the [published certificate fingerprint](RELEASE-1.0.0.md#verify-the-download). |

The sections below retain the original acceptance criteria, failures, retests and measurements. See [M7.10](#m710-production-candidate) for the production installation and device observations.

## Release contract

- **Distribution** — Publish source at the verified v1.0.0 tag and a production-signed, installable APK with application and build inputs matching that tag. Record the APK SHA-256, signing certificate SHA-256, build tools and verification output with the release.
- **Baseline** — [Published v0.9.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.9.0) and [post-#7 main](https://github.com/Shawkik-Islam-Joha/Finora/commit/dfb2276a19f35a217ac3957ca6488a8813264aa6). Both use `com.shawkikjoha.finora`, version code 6, minimum API 26 (Android 8.0), target and compile API 37. The 1.0.0 candidate retains the package and increases the code to 7.
- **Storage** — Room schema 10, BDT in integer poisha. [Encrypted ZIP](M6-DATA.md#encrypted-zip-backup-v1) archive and payload versions 1, with manifest, settings, transactions and other records in JSON plus readable transaction CSV. Restore from JSON. Check old and extended Appearance preferences. PIN, biometrics and local notification delivery state stay on device.
- **Signing compatibility.** The v0.9.0 source release has no published APK certificate. Before any physical upgrade, compare the installed certificate with the candidate and confirm access to the matching signing key. A different release identity requires a separate recovery test. Keep the key and recovery copy outside Git, logs and shared files. Use protected signing credentials. The [CI smoke APK](../.github/scripts/release-smoke.sh) uses a disposable debug key and cannot be published.
- **Installation** — Verify the exact candidate with `apksigner verify --verbose --print-certs` and compare the certificate fingerprint with the expected release identity. Check package and versions with `aapt dump badging`. Test a fresh offline install and same-key in-place update. A debug or independently signed install cannot update directly to a differently signed APK. Test encrypted backup and restore on a separate installation before any switch. Never clear the only copy of a ledger.
- **Publication** — Verify the downloaded APK hash against the tested artifact, verify the source tag and confirm release notes describe signing compatibility. Source-only publication does not meet the agreed scope.

## Release decision

Block release on any unexplained poisha difference, data loss or corruption, duplicate posting, invalid restore activation, broken supported upgrade, privacy exposure, lock bypass, lost or duplicate eligible reminder, reproducible crash or ANR, or inaccessible critical action. A missing production signature, unverified artifact, failed required check or missing critical physical evidence also blocks sign-off. A retry alone does not resolve a reproducible defect.

For each failure record the commit, environment, fixture, reproduction steps, expected and actual results, severity, owner and retest link. Keep failed attempts visible. Resolve blockers and rerun affected tests before release. Record any remaining limitations with their impact.

### Performance targets for testing

These acceptance thresholds were set from [M6 measurements](M6-QA.md#large-ledger). See [M7.9](#m79-performance-and-release-candidate) for observed results. For M7.9 use five runs per scenario under the same power, build and data conditions. Report median and worst separately by device and API. Investigate any miss and block on reproducible stalls or unresolved median regressions.

| Scenario | Target | Measurement |
| --- | --- | --- |
| Optimized M14 startup, everyday ledger | Cold ≤ 2 s, warm ≤ 1 s | Median launch to usable balance after unlock, excluding human input |
| Large ledger search and analytics | Search ≤ 1 s, first report ≤ 2 s | Median through results, record UI and repository timings separately |
| Large portability workflow | Backup ≤ 3 s, restore ≤ 5 s, CSV export ≤ 2 s, import ≤ 6 s, repeat preview ≤ 2 s | Median per operation using private files. Sum parse, preview and commit for import. Time picker interaction separately |
| Large workflow responsiveness | Longest 50 ms heartbeat interval ≤ 250 ms, sampled PSS ≤ 300 MiB | Flag any exceedance. Collect before and after each phase. Samples do not measure peak memory or frame rendering |
| Activity scrolling on M14 | ≤ 10% janky frames, no frozen intervals ≥ 700 ms | Repeat the same list scroll and inspect frame timing on the optimized build |

## Repeatable ledgers

Use a disposable emulator or isolated test installation. All amounts below are BDT. Keep the expected numbers independent of the production calculation.

| Fixture | Steps and expected result |
| --- | --- |
| [Empty](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/ReleaseBaselineTest.kt) | Open an isolated database twice. Zero accounts, entries, income, expenses and funds. |
| [Everyday](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/ReleaseBaselineTest.kt) | Open Cash with 1,000 and Savings with 250. Add 500.25 income and 75.35 expense with note “চা, দুধ” to Cash. Transfer 200 to Savings. Expect three rows, Cash 1,224.90, Savings 450, total 1,674.90 before and after reopen. The automated clock uses 15 January 2026 in Asia/Dhaka. |
| [Linked](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/ReleasePortfolioTest.kt) | Run the mixed portfolio with goal, deposit, gold, investments and both debt directions. After reopen expect funds 6,105.99, reserves 500, total assets 7,856, liabilities 15,000 and net worth −7,144. |
| [Large](../app/src/androidTest/java/com/shawkikjoha/finora/ReleaseIntegrationTest.kt) | [Upgrade runner](../.github/scripts/upgrade.sh) seeds v0.5.0 with 10,005 rows and 11,385.01 total. Back up, export 10,000 additional expenses, restore, import and repeat preview. Verify 20,005 rows, all 10,000 repeated rows skipped, one reminder, 40 reserved and 8,885.01 funds after restart. |

## Automated baseline

Run [Android CI](../.github/workflows/android-ci.yml) on a clean checkout with disposable API 26, 30 and 35 emulators. The workflow checks Room schemas, preference inventory, upgrades from v0.2.0–v0.5.0, the isolated large workflow and the connected suite. API 26 adds independent archive and CSV checks, API 30 JVM tests and debug lint, API 35 optimized offline smoke, release lint and battery saver. The separate [install runner](../.github/scripts/install-check.sh) covers fresh installs and both v0.9.0 baselines.

- [Planning commit 6d2f7b4](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52949463901) passed on all three APIs before the new fixtures.
- [Main dfb2276](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52949150978) passed after two API 35 timeouts. The [debt test](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52949150978/job/163934129805) waited for Add lending. The [notification test](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52949150978/job/163939767048) waited for battery saver before delivery. Root causes remain unconfirmed. M7.1 checks the debt action by stable tag with a separate label assertion, surfaces load errors and checks emulator power state before starting delivery. See M7.9 for the subsequent stress tests.

### M7.1 results

[Android CI on db08fc1](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52956188363) passed all three jobs on the first attempt. Each job reported 165 connected cases, including tests gated to isolated runs. CI explicitly confirmed the empty, everyday and linked fixtures ran successfully. API 30 reported 124 JVM cases. API 26 passed independent ZIP and CSV reconciliation. API 35 passed battery-saver posting and snooze plus optimized offline light and dark smoke checks. Neither previous timeout recurred in this run.

All three emulators verified 20,005 transactions, one reminder and 888,501 poisha before and after restart. The table gives one debug sample per API. Import includes parse, preview and commit. The report column uses the first calculation. Highest observed PSS includes the reopened process. Repeat measurements and physical-device performance remain in M7.9.

| Job | Backup ms | Export ms | Restore ms | Import ms | Repeat preview ms | Report ms | Highest sampled PSS KiB | Longest heartbeat ms |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52956188363/job/163957648421) | 1,015 | 254 | 2,207 | 2,868 | 505 | 589 | 97,953 | 55 |
| [30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52956188363/job/163957648796) | 673 | 163 | 1,589 | 2,672 | 688 | 824 | 220,998 | 52 |
| [35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52956188363/job/163957648975) | 694 | 373 | 685 | 1,149 | 212 | 189 | 163,607 | 53 |

## M7.2 financial reconciliation

[Android CI on 2a8fa2f](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52960325198) passed on [API 26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52960325198/job/163971339436), [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52960325198/job/163971339908) and [API 35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52960325198/job/163971339833). Each emulator reported 169 connected cases including gated tests. The workflow requires successful results for the named reconciliation cases. API 30 also reported 125 JVM cases. The separate large workflow again retained 20,005 transactions, BDT 8,885.01 and one reminder after restart.

### Posting, correction and Undo

[FinancialReconciliationTest](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/FinancialReconciliationTest.kt) compares stored balances, net worth and combined and individual statements with fixed poisha amounts. Cash starts at 100.00 and Savings at 20.00. Income of 12.50 followed by an expense entered as ১২০.০১ leaves Cash at −7.51. Correcting that expense to 100.01 gives 32.49 total. Transferring 5.00 from Savings to Cash, deleting the transfer and restoring it once preserves 32.49 throughout. A second Undo is rejected. All statement differences were zero.

[Quick Add](../app/src/androidTest/java/com/shawkikjoha/finora/ui/home/HomeDashboardTest.kt) posted one expense after a double tap. A separate Bangla ৭.২৫ entry and Undo restored 100.00 with no remaining row. [Rounding checks](../app/src/test/java/com/shawkikjoha/finora/domain/WealthTest.kt) verify half-even maturity estimates of 50 and 152 poisha for 50.5 and 151.5, and a half-up analytics mean of 51 for 50.5. Amounts entered with three fractional digits are rejected.

### Date boundaries and rollover

The fixture uses Asia/Dhaka and transactions one millisecond before and exactly at local midnight. Independent SQLite sums and the Android assertions agreed on every row below. Values are BDT. Internal transfers appear in Activity turnover and contribute zero to combined cash flow.

| Inclusive dates in 2024 | Opening | Income | Expenses | Transfers | Closing |
| --- | ---: | ---: | ---: | ---: | ---: |
| 1–29 Feb | 119.00 | 200.01 | 100.01 | 150.00 | 219.00 |
| 29 Feb–1 Mar | 316.00 | 0.00 | 98.01 | 150.00 | 217.99 |
| 1–15 Mar | 219.00 | 2.00 | 1.01 | 0.00 | 219.99 |
| 1–29 Feb after correction | 119.00 | 200.01 | 99.99 | 150.00 | 219.02 |

Activity, budget analytics, Insights charts and in-app statements matched for each range. Home matched the calendar-month and month-to-date windows it supports. The March 16 expense was excluded from March 1–15. With February and March limits of 100.00 and 50.00, the correction reduced February spending by 0.02. March carry changed from −0.01 to +0.01 and remaining budget through March 16 changed from 45.98 to 46.00.

### Linked wealth and display

- [Mixed portfolio](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/ReleasePortfolioTest.kt) confirmed that missing metal pricing leaves net worth unknown. Once priced, the dashboard and report agreed after reopening on funds of 6,105.99 and net worth of −7,144.00. Total assets of 7,856.00 included metals, investments and receivables. Liabilities were 15,000.00. The 500.00 goal reserve and 1,000.00 DPS principal stayed inside funds. Principal paid was 5,000.00, principal recovered was 200.00 and debt service was 5,201.00. All three linked account deletion attempts failed as expected.
- [FDR](../app/src/androidTest/java/com/shawkikjoha/finora/data/repository/RoomDepositTest.kt) retained 1,750.00 locked after partial settlement. Interest of 50.00 less 2.00 in fees raised net worth from 54,000.00 to 54,048.00. Renewal and closure preserved that value.
- [Display checks](../app/src/androidTest/java/com/shawkikjoha/finora/ui/home/InsightChartsTest.kt) compared the summary, chart and unchanged Bangla field value under ৳ and BDT. The [annual report](../app/src/androidTest/java/com/shawkikjoha/finora/ui/transactions/FinanceScreenTest.kt) showed the same 12.34 expense. [CSV exports](../app/src/androidTest/java/com/shawkikjoha/finora/CsvExportTest.kt) were byte-identical and transaction rows were unchanged. [Activity search](../app/src/test/java/com/shawkikjoha/finora/ui/transactions/ActivityQueryTest.kt) now accepts a pasted BDT amount as well as a taka sign. The standalone word BDT remains searchable.

## M7.3 install and upgrade results

[Android CI on 426dfa9](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490) passed all six jobs on API 26, 30 and 35. Each install job built [tagged v0.9.0](https://github.com/Shawkik-Islam-Joha/Finora/commit/e4b91766e93dea1a6c75d9901f72f71fc3fa8bf3) and [merged PR #7](https://github.com/Shawkik-Islam-Joha/Finora/commit/dfb2276a19f35a217ac3957ca6488a8813264aa6) from source. Both start at code 6. The isolated job used code 7 for the candidate only. Android accepted same-package, same-runner-key replacements with `adb install -r`. Uninstalls separated independent scenarios. The repository remains at 0.9.0 (6).

| Scenario | Expected and observed | Evidence |
| --- | --- | --- |
| Offline first launch | Empty setup, zero accounts and transactions. Saved 123.45 from Accounts and saw ৳123.45 on Home through two restarts. Internet permission stayed denied. | [API 26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490/job/164006146773) had no default network. [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490/job/164006146788) and [35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490/job/164006146353) used airplane mode. |
| Notification opt-in | Alerts started off. API 35 denied permission initially. An explicit Android grant alone left alerts off. Turning them on in Settings persisted on all three APIs. | [UI checks](../.github/scripts/InstallUiProbe.kt) |
| Both upgrades | Room 10 passed integrity and foreign-key checks. All stored rows, generated IDs and links matched before and after replacement and another cold start. Three accounts, five entries, 1,385.01 total, 1,135.01 available, 40 reserved and 100 liability. Missing prices still suppressed net worth. | [Ledger](../.github/scripts/SchemaTenProbe.kt) and [snapshot checks](../.github/scripts/InstallProbe.kt) |
| Preferences and lock | Reordered Home, custom RGB, Quick Add, savings profile and monthly reminder survived. The three-field legacy style showed ৳1,135.01. The extended pure black style required the original PIN on each launch and showed BDT 1,135.01. | Both baselines on all three APIs |
| Optimized update | API 35 repeated both upgrades under both system night settings. The tagged fixture showed the expected balance. The protected fixture showed the lock screen and hid Home. The same-code debug binary then verified unlock and persisted records in place. | [Optimized smoke](../.github/scripts/release-smoke.sh) and [older v0.2.0–v0.5.0 paths](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490/job/164006146688) |

The [first Oreo setup](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52965758429/job/163989315005) exited 137 before installation. The runner now checks that no default network remains. The separate savings test timed out waiting for New goal on [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52966956670/job/163993310346) and [API 35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52968581511/job/163998690746). The fixture now uses isolated file-backed Room databases, checks initial data and reports load errors and UI state. All three passed on retest. The cause remains unconfirmed. M7.9 repeated cold goal loads.

**Upgrade coverage.** The emulator fixtures used disposable signing keys for same-key upgrades. The M14 used a fresh production installation with encrypted recovery because its original test signing key differed.

## M7.4 backup, restore and CSV recovery

[Android CI on 8747a45](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52994994644) passed all six jobs after one API 35 install retry. The [runner](../.github/scripts/install-check.sh) used disposable offline API 26, 30 and 35 emulators. The [source writer](../.github/scripts/InstallProbe.kt) ran separately on tagged v0.9.0 (code 6) and the current checkout (runner code 7). Only a synthetic encrypted ZIP and an independent row snapshot crossed each uninstall. The snapshot was used for assertions only.

| Check | Expected and observed |
| --- | --- |
| [Cross-install recovery](../.github/scripts/RecoveryProbe.kt) | Both archives restored three accounts and five transactions with 1,385.01 total and 1,135.01 available. Room rows, links, reserves, Home order, Quick Add, appearance, reminder and savings preferences matched after a cold start. JSON IDs, accounts, amounts and kinds matched CSV. The Bangla note, transfer destination and loan role survived. |
| Preview and privacy | Totals started hidden. The legacy ZIP showed ৳1,385.01 and the new one showed EUR 1,385.01 on the same BDT destination. Releasing after 500 ms triggered zero confirmations. A 1,100 ms hold triggered one. The destination PIN worked and the source PIN failed after replacement and safety recovery. |
| Interruptions and safety | A wrong password, truncated ZIP, simulated out-of-space exception during staging, discarded preview and force-stop with an open preview left the original 78.90 intact. Confirmed replacement survived restart. A separate encrypted safety ZIP restored the original account, settings and 78.90 after another restart. Disk exhaustion was simulated. |
| [Invalid files](../app/src/androidTest/java/com/shawkikjoha/finora/InvalidBackupTest.kt) and [write errors](../app/src/androidTest/java/com/shawkikjoha/finora/BackupTest.kt) | Future archive, payload and Room versions were rejected. Cancellation and failed writes cleaned up temporary files. Injected failures through the final pointer switch preserved the previous active generation. |
| [Filtered CSV](../app/src/androidTest/java/com/shawkikjoha/finora/CsvImportTest.kt) | Account and date filters excluded two unrelated rows. A transfer and a Bangla expense with quotes, comma and newline posted once. The repeated ID was skipped. The linked principal was rejected with encrypted restore guidance. After reopening, the second preview accepted zero, skipped three and rejected one. Balances stayed 67.50 and 20.00. |

### Findings and retests

- Restore totals previously used the destination label, which could misidentify EUR as BDT. The preview now uses the validated archive preference, with BDT for older backups. No amounts are converted. The [API 35 retest](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52994994644/job/164095618163) passed both currency cases.
- Regression runs exposed a [notification window transition](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52989241935/job/164067354598), a [goal list stuck loading](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52991022957/job/164073372552) and an [unselected draft filter](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52993238659/job/164080862419). The notification assertion waits for a window. Goals now load transaction history only for details and forms. The filter test asserts selection before and after recreation. All passed on 8747a45.
- The [first API 35 install attempt](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52994994644/job/164086789952) stopped before recovery when Home recomposed on a thread without a Looper. The same commit passed on retry. The cause remains open. Repeat Home cold starts, goal loading and filter recreation in M7.9.

### Samsung M14 recovery check · debug retest passed

The owner tested a disposable ledger on the SM-M145F running Android 15 with Google DocumentsUI. Version 0.9.0 crashed before ZIP selection because FragmentActivity rejected the Activity Result request code. The [API 26 regression test](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53164918091/job/164633656358) reproduced it.

- c01cdfa updated AndroidX Fragment. The owner confirmed ZIP picker cancellation and saving, early release of the restore hold, confirmed replacement, recovery from a second safety ZIP and CSV export.
- The exported CSV was unavailable for selection. 365f337 removed the picker MIME restriction while keeping content validation and preview. The owner confirmed the same-file import preview worked on retest.

Exact totals, row counts and One UI version were not recorded. The reusable procedure follows. See M7.10 for the separate production recovery test.

Use an isolated test installation with synthetic data only. Record build SHA, Android and One UI versions, picker provider and observed values. Never replace a personal ledger for this test.

1. Create a cash account with 100.00 opening balance. In More → Settings → Backup, use the Android picker to save an encrypted ZIP named Opening.
2. Add one 12.50 expense with a Bangla note containing a comma. Export that account and date using Export CSV. Confirm 87.50 on Home.
3. In Restore, select Opening. Try a wrong passphrase, then cancel and reopen. Verify 87.50 remains. Use the correct passphrase and reveal the preview total of 100.00. Choose Back up current data first and save a separate Safety ZIP.
4. Release the hold before one second. Cancel and confirm 87.50 remains. Reopen Opening, confirm by holding and restart. Expect 100.00 and zero postings.
5. Select the exported CSV through Import CSV. Expect one accepted row and 87.50 after import. Select it again and check one skip and no duplicates.
6. Add a temporary 1.00 expense to distinguish the live ledger from Safety. Restore Safety through the picker and restart. Expect 87.50, the original note and one posting.

## M7.5 app lock and privacy

[Android CI on a9ba9e7](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53019750900) passed all six jobs. The [API 26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53019750900/job/164169747101), [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53019750900/job/164169747599) and [API 35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53019750900/job/164169747419) jobs each reported 175 connected cases, including tests gated to isolated installs. API 30 reported 125 JVM cases. The [runner](../.github/scripts/upgrade.sh) separately requires each isolated phase to report one passing test.

| Area | Expected and observed |
| --- | --- |
| [PIN lifecycle](../app/src/androidTest/java/com/shawkikjoha/finora/LockTest.kt) | Mismatched confirmation blocked setup. Wrong PINs failed. After five failed attempts a reopened store blocked unlock and policy changes during cooldown. The JVM checks covered delay boundaries and the 15-minute cap. After a PIN change the old PIN failed, the new PIN worked, and disabling required the new PIN. Cold start after disable showed Home. |
| Session and restart | Backgrounding hid the protected window and denied operations. Immediate lock hid the backup screen on return. Cold starts and a verified API 35 emulator reboot required unlock. Recreation preserved a locked session and a valid timed session. One minute of real inactivity relocked the latter. |
| Recents and masking | Protected windows use FLAG_SECURE. Android 13+ also disables Recents screenshots while protection is enabled. An API 35 synthetic marker was absent from protected foreground and overview captures and visible in the unprotected foreground control. Captures stayed in memory. Home, Insights and both report routes passed masking checks. The owner confirmed Recents and screenshot protection on One UI. |
| [Notifications](../app/src/androidTest/java/com/shawkikjoha/finora/NotificationTest.kt) | The posted notification had private visibility, generic title and body, and no reminder name in the actions. Cold and warm reminder intents exposed neither Home nor reminder details before unlock. A stale target showed an unavailable message after unlock. The owner later confirmed locked notification navigation. |
| [Privacy checks](../.github/scripts/check-privacy.py) | Installed permissions stayed within the biometric, boot, notification and app-private receiver allowlist. Internet access and automatic backup were absent. Legacy backup, cloud backup and device transfer excluded all nine storage domains. The source check found no direct production logging calls and the sampled logcat buffers contained neither synthetic sensitive marker. |

Backup and restore now secure their own windows even when app lock is off. CSV export unlinks the plaintext temporary file before writing. Startup removes abandoned temporary ZIP and export files matching Finora’s generated names and preserves unrelated files. About → Privacy explains local storage, screenshot protection, optional reminders, external links and the distinction between encrypted ZIPs and readable CSV. App lock does not encrypt the database.

### M7.5 findings and retests

- On [2559250](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53013358445/job/164148396304) the test attempted to scroll a fixed Settings control. On [542fe60](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53014353828/job/164151725401) direct app switching did not report a pause. The runner now taps the fixed button directly, backgrounds the task, opens system overview and checks the host before inspecting the capture.
- On [9fa9e01](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53016245663/job/164158039336) API 26 timed out waiting for Add lending. The list now reads loan records independently and loads transaction history only for details and forms. The [retry](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53016245663/job/164165345741) found a still-enabled policy after the test attempted to turn protection off. The test now requires the selected action, the correct confirmation label, disabled model state, an empty stored policy and a fresh unprotected launch. Both checks passed on all three APIs. Keep cold debt loads and policy transitions in M7.9 stress testing.

### Samsung M14 lock check

The owner confirmed PIN setup, fingerprint unlock, cancellation and PIN fallback, Recents privacy and screenshot protection. The owner subsequently confirmed changed fingerprint enrollment, re-enrollment and locked notification navigation. Rotation was not separately documented.

Use a disposable ledger and record the tested SHA, Android and One UI versions. Keep the device credential, app PIN and fingerprints private. Changing biometric enrollment can affect other apps. Use a test device or leave that step pending.

1. In More → Settings → App lock, enable a test PIN, immediate locking and strong biometrics if offered. Background and reopen Finora. Cancel the fingerprint prompt and confirm the ledger stays hidden. Unlock by PIN.
2. Lock again and unlock with the enrolled fingerprint. Rotate while locked and while viewing synthetic data. Check Recents and switch between apps. No financial data should appear while protected or during return before unlock.
3. On a suitable test device, change biometric enrollment. Confirm the prior biometric authorization cannot unlock Finora. Use the PIN, save biometric protection again and verify a new fingerprint unlock.
4. Tap a synthetic reminder from the notification drawer after a cold launch and while Finora is backgrounded. Confirm generic text and no private details until authentication. Record any unsupported biometric capability separately.

## M7.6 reminder reliability and navigation

[Android CI on cc8964c](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53035354231) · [Tested source](https://github.com/Shawkik-Islam-Joha/Finora/tree/cc8964c52c13b657fdbe321a30254524583955ca) · All six jobs passed on disposable Android emulators. [API 26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53035354231/job/164221532760), [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53035354231/job/164221533149) and [API 35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53035354231/job/164221533181) ran the notification phases separately from the regular connected suite.

| Exercise | Expected and observed |
| --- | --- |
| Delivery and recovery on all three APIs | Opt-in scheduled the next occurrence. Repeated refresh kept the token stable. Simulated interruption recovered a missing post and preserved the timestamp of a visible alert. Snooze removed the alert and produced a new token after 15 simulated minutes. Dismissal invalidated the link. |
| Navigation after restart | A locked launch concealed the reminder until PIN entry. An unlocked launch resolved its title. Reopening a deleted reminder showed the unavailable message. |
| Linked data and restore | Full repayment removed a posted debt alert. Editing a rule canceled its previous alert. Encrypted ZIP replacement invalidated the old token and rebuilt the saved schedule. Disabling delivery cleared the rule and alarm token. |
| Android 15 system controls | Denied permission and a blocked channel prevented opt-in. Enabling the channel in Android Settings allowed recovery. The alarm was registered before reboot and returned before app launch. A simulated time-zone change preserved local noon and a forward clock reset skipped the missed occurrence. |

### M7.6 findings and retests

Finora now saves outstanding post tokens with the schedule, checks visible notifications before retrying and checks delivery access and the active ledger when opening a reminder. Alarm cleanup looks up an existing token without creating a replacement.

Earlier runs caught UI transition races, a missing test ZIP destination and a reboot that restored the package as stopped. The tests now wait for the relevant UI state, create a fresh destination and let Android persist the launched state before reboot. The final run passed with the alarm check still required before reopening Finora.

API 35 exercised posting and snooze in airplane mode with battery saver. These emulator tests advanced the scheduler clock.

**Samsung M14 (SM-M145F, Android 15, debug build).** The owner reported that both normal and power-saving reminders arrived within one minute of the scheduled time. These are estimates. Turning alerts off cleared visible notifications and prevented the pending reminder from firing.

The owner initially could not see Snooze. Build 270462e added Snooze 15 min inside standalone payment details alongside the expanded notification action. The owner reported a successful retest after this change and the addition of date and clock preferences in Appearance. Exact snooze delay was not measured. [All seven Android CI jobs passed on f2519f4](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53172135896).

## M7.7 interface, accessibility and appearance

[Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53050086691) · [Tested source 2bab210](https://github.com/Shawkik-Islam-Joha/Finora/tree/2bab21033286bcfe0c1fc9c7b09ead2f6f421fe4) · 1 January 2027, Dhaka. All six jobs passed. [API 26](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53050086691/job/164270041573), [API 30](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53050086691/job/164270041541) and [API 35](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53050086691/job/164270041592) each reported 185 connected passes. API 30 also reported 125 JVM passes.

| Exercise | Expected and observed |
| --- | --- |
| Navigation and edits | All five tabs opened. Back left search and then Settings. Drafts survived recreation. Touch drag and the accessible Move up action changed Home order. Releasing a hold early canceled deletion. Keyboard holds, the accessible long-click action and single-tap Discard worked. |
| More and Settings | About showed the build version. Search filtered data tools. Lock, backup, restore and CSV screens were reachable. About emitted the intended GitHub URLs and showed a usable address when no browser was available or Android blocked launch. Checked the release, license and changelog targets separately. Privacy remained readable offline. |
| Layout and analytics | The API 35 offline fixture rotated with a tall cutout. Search survived rotation and all tab targets remained inside the landscape safe area. At 288 dp and 1.6× text, tested date and category choices stayed centered on one line without overflow. Analytics breakdown selection reached the underlying expense. |
| Appearance | The 42 mode, palette and black-setting combinations preserved surface text contrast of at least 4.5 to 1. Dark pure black used a black surface and pre-Android 12 Dynamic matched Forest. RGB values, save, recreation, discard and reset passed. |
| Accessibility semantics | Category validation exposed a polite live region. Tests exercised chart selection, reorder actions, RGB channel values and selected controls. The owner subsequently reported TalkBack passed on tabs, balances, chart values, errors and delete confirmation. |

### M7.7 findings and retests

The appearance strip used the saved palette after recreation, which could hide the draft selection. It now follows the draft. Settings headings, empty search results, category errors, the pure-black switch and RGB sliders expose more context to accessibility services. About handles restricted browsers and preserves its open message through recreation.

The [first run](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53048118097) failed loading the cutout test on API 26. AndroidX insets removed the dependency on the newer platform class. The full matrix passed on retest.

On the M14, use TalkBack to navigate the five tabs, hear selected states and chart values, trigger a duplicate category error, reorder without dragging and exercise hold confirmation on disposable data. Record any missing or duplicate announcements and focus traps.

## M7.8 launcher icon and Android presentation

[Source 8b0c623](https://github.com/Shawkik-Islam-Joha/Finora/tree/8b0c62381222fda684f96f4c542089aa9a8fd6d9) · [Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53066081250) · [Launcher capture job](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53066081250/job/164322299875) · 1 January 2027, Dhaka. All six jobs passed. The Android 15 Google APIs emulator used Pixel Launcher (com.google.android.apps.nexuslauncher), build AE3A.240806.043. The optimized APK used the disposable runner key and simulated version code 7. Production signing remains separate.

| Exercise | Expected and observed |
| --- | --- |
| [Clean install](evidence/m78-clean.webp) | At 320 × 640 and 160 dpi, the same wallet appeared on Home, in the drawer and above the Recents card. Tapping the drawer icon opened Finora. |
| [Upgrade from v0.9.0](evidence/m78-upgrade.webp) | At 1080 × 1920 and 480 dpi, the optimized update retained the wallet on all three surfaces. The clasp, rim, letter and graph were distinct. No placeholder, missing edge or unexpected blur appeared. |
| Themed icons | Enabled through Wallpaper & style on the upgraded emulator. Light mode used #314578 on #DAE2FF (7.24 to 1). Dark mode used #B2C5FF on #2A3042 (7.70 to 1). Ratios use the two dominant interior colors of each original screenshot. Launcher palettes can vary. |
| [Adaptive masks](../branding/README.md) | Standard and round entries matched on API 26, 30 and 35. Circle, rounded square and squircle test masks retained all foreground pixels with at least half opacity at 24, 48, 72, 96, 144 and 192 px. The 4× silhouette fit the safe circle. API 35 also passed monochrome parity and system tint checks. |
| Distribution artwork | Inspected the 48 and 192 px WebP fallbacks and the [512 × 512 RGBA PNG](../branding/finora-play-512.png). The Play image has opaque square corners. Source and signed APK distribution require no Play upload. |

The screenshot sheets show light mode above dark mode. Columns show Home, drawer and Recents, with a fourth themed Home column on the upgrade sheet. The cyan ring is Pixel Launcher's suggested-app treatment. The lossless crops below show standard and themed Home icons in light mode, then in dark mode.

![Finora on Pixel Launcher at 480 dpi](evidence/m78-detail.webp)

The [initial run](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53063406086) captured the launcher but timed out reopening a deleted reminder on API 26 and reported a Compose measurement error in the API 35 Insights date test. Both passed on the full rerun without changing those tests. A [subsequent run](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53068698131) encountered an unresponsive Pixel Launcher and another API 26 deleted-link timeout. The test now waits for the activity to regain window focus before opening the stale link. Keep these transitions under observation in M7.9.

The install job retains original screenshots in the launcher-api35 artifact for 30 days. The linked sheets remain in the repository. The owner subsequently reported the One UI launcher and motion checks passed on the M14.

## M7.9 performance and release candidate

**Earlier performance candidate.** [Candidate 3661c46](https://github.com/Shawkik-Islam-Joha/Finora/tree/3661c46f7036b3117fb444f78462e08cb71fbd5b) reports 1.0.0 (7) with schema 10. All seven [Android CI jobs](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157) passed on 1 January 2027, Dhaka. See M7.10 for the signed build. See the subsequent M14 results below. The emulator results support further testing. They cannot establish physical-device performance or signing continuity.

### Large ledger

Each row covers five independent v0.5.0 upgrades. Every sample checked 20,005 rows, 888,501 poisha, 4,000 poisha reserved, one reminder and no foreign key violations both before and after restart. All 10,000 repeated CSV rows were skipped. The release test job used airplane mode and private documents. File-picker time is excluded.

Values are median / worst in milliseconds, except PSS in KiB. Import sums parse, preview and commit within each sample. Report, overview load and first and indexed searches use the first process. PSS is the largest before/after sample across both processes for each run. The heartbeat covers the first process.

| API and build | Backup | Export | Restore | Import | Repeat | Report | Overview | First search | Indexed | Heartbeat | PSS |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [26 debug](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810674) | 1068 / 1078 | 286 / 306 | 1508 / 1516 | 1987 / 2176 | 552 / 578 | 624 / 634 | 196 / 214 | 430 / 448 | 7 / 8 | 53 / 56 | 95837 / 96626 |
| [30 debug](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810869) | 644 / 724 | 162 / 191 | 1478 / 1538 | 2294 / 2344 | 640 / 649 | 802 / 901 | 368 / 381 | 249 / 262 | 40 / 41 | 51 / 55 | 281846 / 282373 |
| [35 debug](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810748) | 921 / 1159 | 508 / 571 | 913 / 1002 | 1566 / 1777 | 289 / 302 | 232 / 248 | 96 / 107 | 434 / 460 | 19 / 27 | 54 / 56 | 195160 / 195227 |
| [35 optimized](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810575) | 533 / 651 | 99 / 110 | 375 / 376 | 566 / 586 | 148 / 169 | 104 / 122 | 54 / 59 | 130 / 141 | 5 / 13 | 54 / 58 | 200001 / 200064 |

All operation medians met the M7.1 thresholds. The slowest import was 2,344 ms. Compared with the [single M6 samples](M6-QA.md#large-ledger), median import fell from 3,772 to 1,987 ms on API 26, from 2,550 to 2,294 ms on API 30 and from 1,813 to 1,566 ms on API 35. Runner variation limits comparisons. API 30 report time was 802 ms versus 731 ms in M6 and 824 ms in M7.1. Investigating the higher API 30 memory sample showed 282,373 KiB during the newly measured search index build after restart, up from 216,566 KiB before search. This is below 300 MiB. Check memory on the M14. Samples do not establish peak usage.

### Optimized offline measurements

The [profile job](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810575) used the release optimizer with extra rules for instrumentation entry points and a disposable signing key. The [ordinary optimized APK](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157/job/164453810788) underwent separate install and upgrade checks without those rules.

| Sample | Cold first display ms | Same-process recreation ms | UI search ms | Frames past deadline / total |
| --- | ---: | ---: | ---: | ---: |
| 1 | 1662 | 369 | 273 | 11 / 240 |
| 2 | 1128 | 199 | 304 | 13 / 240 |
| 3 | 655 | 88 | 291 | 13 / 239 |
| 4 | 600 | 102 | 300 | 15 / 238 |
| 5 | 637 | 70 | 304 | 11 / 241 |
| Median / worst | 655 / 1662 | 102 / 369 | 300 / 304 | 5.44% / 6.30% |

Startup used Android first-display timings. The everyday ledger showed ৳1,224.90 available after each launch. See the subsequent M14 observations below. Search measured setting the Activity query through a single visible match. Five 600 ms swipes per sample yielded 63 missed deadlines out of 1,198 frames (5.26%). The longest frame was under 18 ms with no dropped metric reports. Accessibility page jumps on the [earlier build](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53102277591) yielded only 11–13 frames per run with animations disabled, so continuous touch gestures were measured separately.

### Stability and retests

- A [cold DPS timeout](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53104790276/job/164445450641) showed the loading indicator with no action available. The deposit screen now observes account names and deposit records in one Room transaction. Only forms request full transaction history. The regression checks require zero history requests before New DPS, one during editing and no future posting. The precise cause of the intermittent stall is unconfirmed. Two extra cold DPS, goal and debt runs passed on API 30 and 35, alongside all three standard suites. Monitor on device.
- Each standard suite passed 187 connected checks. API 30 passed 125 JVM checks. Coverage includes 100 rapid tab changes, duplicate handling, lock and notification navigation, process recreation, simulated storage exhaustion, safety recovery, migration, schema and lint checks. The [earlier launcher ANR](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53098396918/job/164425536264) was in Pixel Launcher. Full install and launcher checks passed on the candidate.
- Early build and benchmark failures involved a Compose non-local return, a test-runner tracing dependency, a stripped stream helper and SDK certificate output formatting. The candidate uses an explicit loading branch, isolated test rules, platform stream reads and direct SDK certificate verification. No production key was used.

### Samsung M14 performance results

2 January 2027, Dhaka. Owner-supplied [Measure output](../scripts/m14-performance.ps1) from SM-M145F, Android 15, 450 dpi. Optimized local 1.0.0 (7) test installation, airplane mode, power saving off. The measurement output does not include the APK digest or production certificate.

| Run | Cold first display ms | Warm first display ms | Home PSS MiB | Janky / total | Jank | Longest retained frame ms | Activity PSS MiB |
|---|---:|---:|---:|---:|---:|---:|---:|
| 1 | 536 | 176 | 68.4 | 9 / 389 | 2.31% | 45.2 | 86.5 |
| 2 | 498 | 197 | 68.6 | 7 / 391 | 1.79% | 29.8 | 83.7 |
| 3 | 471 | 168 | 68.4 | 6 / 393 | 1.53% | 40.3 | 83.6 |
| 4 | 455 | 301 | 68.5 | 5 / 392 | 1.28% | 40.9 | 84.0 |
| 5 | 439 | 172 | 68.6 | 7 / 391 | 1.79% | 45.3 | 83.7 |

Cold and warm first-display medians were 471 and 176 ms, with worst results of 536 and 301 ms. The owner observed the balance loading within one second during the five runs and reported no freezing or scrolling stutters. This is a visual estimate, separate from the instrumented first-display medians. Home and Activity median PSS were 68.5 and 83.7 MiB, with maxima of 68.6 and 86.5 MiB against a 300 MiB sampling limit. Every scroll run met the 10% jank limit. Overall, 34 of 1,956 frames were janky (1.74%). Android retained 120 timestamps per run. No retained frame reached 700 ms. Full-session freezes cannot be excluded from those samples alone.

### Signing gate

Use JDK 25 and the Android SDK build tools. Build the reviewed commit with `bash gradlew clean :app:assembleRelease :app:lintRelease`. Keep the production key and independent recovery copy outside the repository. Establish the trusted public SHA-256 fingerprint from that keystore before signing. Use `apksigner sign` on the unsigned release with protected credentials and a separate output path. Never publish the CI test APK.

Run `bash scripts/verify-candidate.sh Finora-1.0.0.apk "$EXPECTED_CERT_SHA256"` against the signed output. The [verifier](../scripts/verify-candidate.sh) checks package, version, SDK levels, offline and debug flags, a single verified signing identity and prints the APK checksum. Compare the installed certificate before attempting any in-place upgrade. Keep the original installation and a verified encrypted safety copy if the identities differ. Repeat verification on the exact downloaded release.

## Samsung M14 test protocol

The M7.4 debug retest is recorded above. Optimized M14 measurements are recorded above. See M7.10 for the production installation. Use synthetic data on a test installation, record Android and One UI versions, launcher, density, font scale, power mode, build SHA, certificate and fixture. Record results separately from emulator runs. Redact personal information from evidence.

| Milestone | Exercise | Pass condition |
| --- | --- | --- |
| M7.3 | Offline fresh install and same-key update, force-stop and reopen | Known totals, links and preferences survive with no reset |
| M7.4 | Samsung picker for backup, safety copy, restore and CSV in both directions | Wrong password, cancellation and early release preserve totals. Confirmed replacement and safety recovery match the preview. Repeat import adds nothing |
| M7.5 | Real fingerprint, cancellation, changed enrollment, PIN fallback, Recents and cold and warm transitions | No exposed records or bypass. PIN still works after enrollment change |
| M7.6 | [M6 reminder procedure](M6-DATA.md#samsung-m14-verification) offline, including power saving, reboot, time changes, payment and restore | Record delays. Each eligible notification appears once, private until unlock. Obsolete work disappears |
| M7.7 | Live TalkBack, keyboard, large text, both themes, Settings, filters, chart drill-down, reorder and hold controls | Critical actions reachable, labels understandable, no clipped controls or unintended deletion |
| M7.8 | Home, drawer and Recents, light, dark and themed icons. Supplement unsupported masks and densities on other launchers | Legible high-DPI artwork without adaptive clipping |
| M7.9 | Five runs per performance scenario above | Record measurements, investigate outliers and resolve blockers |

### Evidence log

| Check | Build and environment | Expected | Observed | Evidence or issue | Retest |
| --- | --- | --- | --- | --- | --- |
| M6 carryover | Samsung M14 | M7.5 and M7.7 conditions above | Owner reported pass | [Original M6 checklist](M6-QA.md#pending-physical-checks) | See M7.10 |

## M7.10 production candidate

2 January 2027 · [ec28092](https://github.com/Shawkik-Islam-Joha/Finora/commit/ec2809208135ecb6da1f10045379a11aa5852b90) · [All seven CI jobs passed](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53182766372). The verification, install and upgrade matrix covered APIs 26, 30 and 35 plus a separate optimized performance job.

The owner reported a clean checkout, an independent key backup and no INTERNET permission. Build Tools 36.0.0 output showed version 1.0.0 (7), minimum API 26, target 37 and no debuggable flag. Both v2 and v3 verified with one RSA-4096 signer. The certificate digest matched the public fingerprint from the keystore. [Both SHA-256 digests](RELEASE-1.0.0.md#verify-the-download) identify the local candidate. The [download check](#published-release) confirmed both digests.

On the SM-M145F running Android 15, the owner replaced the differently signed test installation after backup. The signed build opened with an empty ledger. Encrypted restore, matching records and balances, appearance recovery, new entries, PIN and fingerprint setup, restart persistence and airplane-mode operation all passed per owner report. This was a fresh installation with recovery. Same-key upgrade evidence comes from the automated matrix.

The owner also confirmed changed fingerprint enrollment, re-enrollment, locked notification navigation and TalkBack reordering without dragging on the M14. Earlier live tests covered navigation, selected states, chart values, transaction errors and delete confirmation. These are owner reports, without captured biometric data. No blocking defect was reported. Reminder delays and balance readiness are estimates, and the frame trace covers only the retained samples.

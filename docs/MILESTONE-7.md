# Milestone 7 · Finora 1.0.0 release readiness

[Roadmap](ROADMAP.md) · [Latest release v0.9.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.9.0) · [Starting commit dfb2276](https://github.com/Shawkik-Islam-Joha/Finora/commit/dfb2276a19f35a217ac3957ca6488a8813264aa6)

**Status** · M7.1–M7.3 complete on emulators. M7.4–M7.7 automated checks passed. Samsung M14 backup and recovery passed on debug builds. M14 reminder checks passed. Remaining biometric, privacy and live TalkBack checks remain open. Pixel Launcher verification passed. Samsung One UI remains unverified. [M7.9 candidate 1.0.0 (7)](M7-QA.md#m79-performance-and-release-candidate) passed emulator checks. Publication remains blocked by production signing and physical verification. See the [QA record and release criteria](M7-QA.md). The starting commit includes [PR #7](https://github.com/Shawkik-Islam-Joha/Finora/pull/7). Test both the published v0.9.0 build and this newer Settings and analytics baseline.

Use synthetic data for destructive tests. Check a box only after recording the build SHA, environment, expected and observed results and a link to the evidence. Keep emulator results separate from physical checks. When a test fails, record the defect, fix it and repeat the affected checks.

## M7.1 · Release criteria and test setup

[QA record and measured baseline](M7-QA.md#m71-results) · [Android CI on db08fc1](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52956188363) passed on API 26, 30 and 35. Physical checks and production signing remain pending.

- [x] Create the M7 QA record. Map the [outstanding M6 device checks](M6-QA.md#pending-physical-checks) and [reminder checks](M6-DATA.md#samsung-m14-verification) to the sections below.
- [x] Record package, current version code, Room schema, ZIP format, minimum Android version and signing requirements. Record the decision to ship both source and a production-signed APK.
- [x] Establish a clean baseline on API 26, 30 and 35. Prepare a Samsung M14 test plan and repeatable empty, typical, linked and large ledgers with known totals.
- [x] Define release blockers and performance targets before testing. Treat unexplained balance changes, data loss, privacy leaks and broken upgrades as blockers.

## M7.2 · Financial accuracy and reconciliation

[Expected and observed totals](M7-QA.md#m72-financial-reconciliation) · [Android CI on 2a8fa2f](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52960325198) passed on API 26, 30 and 35. Activity search now accepts amounts prefixed with BDT.

- [x] Independently reconcile opening balances, income, expenses, transfers, edits, deletions, Undo and Quick Add. Check poisha rounding, negative balances and Bangla input.
- [x] Check goal reserves, savings, DPS, FDR, loan principal, interest, investments and metals against account balances and net worth. Verify linked accounts cannot be deleted.
- [x] Compare Home, Activity, budgets, Insights and in-app reports over identical dates. Cover rollover, partial periods, leap days, month ends, custom ranges and missing valuations.
- [x] Confirm ৳ and BDT display the same values across summaries, entry forms, charts and reports. Verify the switch leaves stored amounts and CSV values unchanged.

## M7.3 · Clean installs and in-place upgrades

[Install evidence](M7-QA.md#m73-install-and-upgrade-results) · [Android CI on 426dfa9](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52970842490) passed all six jobs. Production certificate compatibility and physical M14 testing remain open.

- [x] Verify empty first launch, offline setup and restart on all three API levels. Check Android permissions before and after opt-in.
- [x] Extend upgrade coverage through the tagged v0.9.0 release while retaining v0.2.0–v0.5.0 fixtures. Install over the same package with the same signing key, without clearing storage.
- [x] Test the post-PR #7 build with custom RGB, pure black, BDT code, reordered Home and enabled lock. Check both legacy and extended appearance preferences after restart.
- [x] Verify schema integrity, stable IDs, counts, linked records, balances and preferences before and after upgrade. Repeat on the optimized candidate.

## M7.4 · Backup, restore and CSV recovery

[QA results and Samsung steps](M7-QA.md#m74-backup-restore-and-csv-recovery) · [Android CI on 8747a45](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52994994644) passed on API 26, 30 and 35 after one install job retry.

- [x] Restore a v0.9.0 encrypted ZIP and a new backup into isolated installs. Compare JSON records, settings, totals and readable CSV. Verify lock credentials remain device-local.
- [x] Exercise wrong passphrases, damaged or unsupported archives, low space, cancellation and interruption. Confirm the original data or a complete verified replacement survives restart.
- [x] On Samsung M14, use the system picker for ZIP and CSV. Check preview totals, a separate safety backup, early release of the hold button, confirmed replacement and recovery from the safety copy.
- [x] Round-trip filtered CSV with Bangla, commas, newlines, repeated IDs and linked entries. Confirm rejected rows are explained and a second import creates no duplicates.

## M7.5 · App lock and privacy

[QA record and M14 procedure](M7-QA.md#m75-app-lock-and-privacy) · [Android CI on a9ba9e7](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53019750900) passed on API 26, 30 and 35. Reboot and Recents capture checks ran on API 35. Repeat transitions on One UI during physical verification.

- [x] Check PIN setup, change, retry delays, disable and automatic lock after backgrounding, timeout, process death and reboot.
- [ ] On Samsung M14, verify live fingerprint success, cancellation, changed enrollment, PIN fallback and re-enrollment.
- [x] Inspect Recents, screen transitions, rotation and cold and warm notification taps for exposure of sensitive data. Verify masking and private notification text.
- [x] Review permissions, logs, temporary exports and automatic backup exclusions. Compare the About privacy explanation with actual behavior.

## M7.6 · Reminder reliability and navigation

[Reminder QA record](M7-QA.md#m76-reminder-reliability-and-navigation) · [Android CI on cc8964c](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53035354231) passed on API 26, 30 and 35.

- [x] Test opt-in, denied permission, blocked channels, recovery, snooze and dismissal. Check locked and unlocked routes, including deleted targets.
- [x] Exercise restart, reboot, clock and time-zone changes, edits, payment completion and restore. Confirm each eligible alert appears once and obsolete alerts are canceled.
- [x] Follow the [Samsung M14 procedure](M6-DATA.md#samsung-m14-verification) offline in normal and power-saving modes. Record observed delays and confirm disabling delivery clears pending work.

## M7.7 · Interface, accessibility and appearance

[M7.7 interface, accessibility and appearance](M7-QA.md#m77-interface-accessibility-and-appearance) · [Android CI on 2bab210](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53050086691) passed on API 26, 30 and 35. Live TalkBack is pending.

- [x] Walk all five tabs and nested screens. Verify Back, rotation, keyboard navigation, unsaved changes, drag reordering, hold-to-delete cancellation and single-tap Discard.
- [x] Test More, About, Settings search, App lock and all data tools. Verify version information, external links and graceful behavior offline.
- [x] Inspect narrow screens, cutouts and enlarged text. Check centered control labels, unbroken date and category choices, analytics breakdowns and transaction drill-down.
- [ ] Run live TalkBack on the M14. Check reading order, selected states, chart values, error announcements and accessible alternatives to gestures.
- [x] Verify System, Light, Dark, pure black, Dynamic fallback, presets and RGB previews. Check contrast, save, discard, reset and persistence.

## M7.8 · Launcher icon and Android presentation

[M7.8 launcher icon and Android presentation](M7-QA.md#m78-launcher-icon-and-android-presentation) · [Android CI on 8b0c623](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53066081250) passed. Screenshots cover Pixel Launcher on API 35. Check One UI separately on the M14.

- [x] Inspect the installed [Finora artwork](../branding/README.md) on the home screen, app drawer and Recents after a fresh install and upgrade.
- [x] Check adaptive clipping and padding across circle, rounded square and squircle masks. Inspect small icons and high-DPI displays for blur or cropped details.
- [x] Check light and dark launchers, Android 13+ themed icons and monochrome contrast on supported launchers. Record launcher, OS, density and screenshots. Verify the 512×512 asset if needed for distribution.

## M7.9 · Performance, stability and release candidate

[Five-run measurements and release decision](M7-QA.md#m79-performance-and-release-candidate) · [Candidate CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/53107492157) passed all seven jobs. The version bump and disposable certificate checks are complete. [M14 measurements](M7-QA.md#samsung-m14-performance-results) passed scrolling and sampled memory limits. The owner reported usable balances within one second and no freezes or stutters. Production signing remains open.

- [x] Repeat the [20,005-transaction workflow](M6-QA.md#large-ledger). Compare timings, memory and responsiveness with the recorded baseline and M7.1 targets.
- [x] Measure cold start, scrolling, search, analytics, backup and import on an optimized offline build. Stress rapid taps, repeated navigation, process recreation and low-storage recovery.
- [ ] Resolve blockers, add regression tests and rerun affected flows. Record remaining limitations and outstanding device results before deciding release readiness.
- [ ] Prepare version 1.0.0 with an increased version code. Confirm the candidate reports the expected version and uses the agreed build and signing process.

## M7.10 · Final verification and v1.0.0 release

- [ ] Update README, changelog, roadmap, upgrade and recovery instructions, privacy information and QA evidence. State exactly which artifacts will be available.
- [ ] Review physical results and outstanding risks. Require passing JVM, lint, schema, migration, instrumentation and optimized offline checks on the candidate.
- [ ] Merge the reviewed release PR. Verify main CI and confirm the tested commit and release artifacts match before tagging v1.0.0.
- [ ] Publish release notes, source and the production-signed APK. Verify the tag, APK signature and checksum, downloads and upgrade instructions. Clean up only confirmed merged milestone branches.

## Scope

Keep Finora offline-first with user-controlled encrypted backups, CSV portability and in-app reports. PDF generation, printing, cloud sync, automatic financial posting and currency conversion remain out of scope.

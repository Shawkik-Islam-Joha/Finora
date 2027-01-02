# Finora v0.5.0 upgrade and device checks

**Historical QA · 0.5.0.** These fixtures and results apply to 0.5.0. Use the [1.0.0 verification record](M7-QA.md#published-release) for current results and the [recovery guide](RELEASE-1.0.0.md#upgrade-and-recovery) before changing installations.

Version code 5 uses com.shawkikjoha.finora and Room schema 10. Build from the v0.5.0 source tag. Keep the installed package and signing key. Stop on a signature mismatch. Uninstalling, clearing data or downgrading can destroy records. Use synthetic data until manual backups are available.

## Automated release checks

The [Android CI runs](https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml) on [PR #5](https://github.com/Shawkik-Islam-Joha/Finora/pull/5) and the merge commit are the evidence for each build.

- API 26, 30 and 35 use disposable emulators. Seed v0.2.0, v0.3.0 and v0.4.0 separately. Replace the app in place and verify raw fields, Bangla notes, archived rows, transfers, balances, integrity and foreign keys. Edit and reopen. Check v0.3.0 Home preferences. Keep all ten Room schemas unchanged.
- API 30 runs JVM tests and debug lint. API 35 runs release lint, signs a temporary optimized copy with a disposable key, rejects Internet permission and verifies offline Home in light and dark modes. Each baseline must retain ৳48,099.50 available. The temporary build is never distributed.
- Mixed portfolio tests reconcile principal, interest, fees, held funds, investments, missing prices and negative net worth after reopening. Other checks cover leap dates, zero income, overflow, privacy, report restoration, Quick Add persistence and early release of delete confirmation.

## Performance evidence

Search the API 35 log for FinoraProfile, LaunchState and TotalTime. Measurements describe an emulator. They are diagnostic samples, not physical phone guarantees.

- PlanningProfileTest uses a disposable file database with 12,000 posts spread over all 29 days of February 2024 in Asia/Dhaka. Expect ৳300,030 income, ৳6,000 expenses, ৳15,000 transferred to savings and ৳294,130 closing funds. March carry in poisha must change from 100000 to 99999 after editing, 100125 after deletion and 99999 after undo.
- Report, chart and budget samples log elapsed milliseconds, SELECT callback counts and process PSS in KiB before and after each operation. The SELECT guard catches per-row reads. PSS includes the test process and is neither peak memory nor a leak measurement.
- WealthProfileTest checks 100,006 entries, 10,000 holdings and 1,000 goals. The lazy-list test jumps to the last goal in a compact viewport. Timing includes test-driver work. UI tests cover chart gestures, larger text and restoring the selected annual report after activity recreation.
- The optimized smoke script force-stops for cold launches and recreates Home in the same process for a warm sample. Activity display time and the subsequent Home content check are separate observations.

## Samsung Galaxy M14 · original test procedure

1. Record Android version, build hash, signing variant and power mode. Use disposable data. Capture five force-stopped launches and five same-process returns, timing through the first usable balance. Record the median, slowest result and any cold launches over two seconds.
2. Upgrade from the matching v0.4.0 build offline. Check balances, reservations, prices and preferences before entering anything new. Rotate while scrolling Activity, selecting a chart point and reopening an annual report. Verify the last row clears the floating action.
3. Try both themes, maximum text size, TalkBack and the keyboard. Save a Quick Add expense, tap Record twice rapidly and check one posting, then undo. Release the delete button early and check the entry survives. Hold for a full second and verify only that entry is removed.
4. Force-stop and reopen. Compare budget carry, reports and savings with the ledger. Record any missed taps, delays, crashes and sanitized reproduction steps.

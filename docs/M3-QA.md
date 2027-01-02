# Finora v0.3.0 upgrade and device checks

**Historical QA · 0.3.0.** These fixtures and results apply to 0.3.0. Use the [1.0.0 verification record](M7-QA.md#published-release) for current results and the [recovery guide](RELEASE-1.0.0.md#upgrade-and-recovery) before changing installations.

Target version code 3, package `com.shawkikjoha.finora`, Android 8 or newer. Room stays at schema 1. Dashboard preferences live separately from the ledger.

## Before updating

Use the same computer, build type and signing key as the installed v0.2.0 test build. Use synthetic records only. Manual backup and restore are unavailable. **Keep the existing installation and its data.** If Android Studio proposes uninstalling or clearing storage, cancel. A signature mismatch needs the original signing key or a separate test profile.

1. On the Pixel 8 emulator and Samsung M14, check **More → Finora 0.2.0**. Record account balances, archived items, Activity count and one Bangla note. For a fresh test, use a separate emulator so the upgrade copy stays intact.
2. In the Android Studio terminal, run these commands from the project root. Stop if there are local changes or a command fails.

```powershell
git status --short
git fetch origin
git switch feature/m3-dashboard
git pull --ff-only origin feature/m3-dashboard
git rev-parse --short HEAD
```

3. Sync Gradle. Select the existing device and the same **app** configuration and build variant. Use **Run**, keeping app data. Do not run instrumentation tests on a device with records you want to keep.
4. Verify **More → Finora 0.3.0**, then turn on airplane mode. Compare the same screens before changing any records. Choose **All time** for cash flow. Home defaults to the current month and five recent entries. Use Activity for the complete count.

### Reference balances

These values apply only to the original five active accounts and eight entries from M2 testing. Otherwise compare with your own before-update values.

| Check | Expected |
| --- | ---: |
| Cash | ৳9,250.25 |
| bKash | ৳3,849.25 |
| Brac Bank | ৳35,000.00 |
| Available | ৳48,099.50 |
| Savings including DPS | ৳22,000.00 |
| Total funds | ৳70,099.50 |
| All-time income | ৳30,500.25 |
| All-time expenses | ৳400.75 |

## Acceptance on both devices

- **Upgrade** — Compare all accounts, categories, archived states, dates, transfers and the Bangla description. Confirm one Activity row per transfer. Reopen offline and compare again.
- **Entry** — From Cash, enter an expense of `.৫0` and the note `চা QA`. Confirm a ৳0.50 decrease before Save and unchanged totals on cancellation. Repeat and save once. Verify one new row and a ৳0.50 reduction in total funds.
- **Edit and duplicate** — Change that expense to ৳1.25. The total should now be ৳1.25 below the original. Duplicate and cancel, then duplicate and save. Expect two rows and a ৳2.50 reduction. Delete one, undo promptly and verify both return. Delete both test entries and confirm the original totals.
- **Transfer** — Preview a ৳10.00 transfer from Cash to savings. Check both balances. After saving, available drops by ৳10.00 and savings rises by ৳10.00. Total funds and cash flow stay fixed. Check the two account histories, then remove the test transfer.
- **Search and categories** — Search a Bangla note, combine account and date filters, sort by amount and clear filters. Create a category during entry, check the draft survives and cancel the transaction. A separately saved category should remain. Check its history.
- **Accounts** — Tap an archived account card to open details. It must remain archived until an explicit restore is confirmed. Check that filtering history preserves each running balance.
- **Dashboard** — Change periods and check the chart. Reorder sections, choose a recent count, hide amounts and restart. Check the saved layout and hidden amounts. Details and other tabs still show values. Reset the layout and confirm masking stays enabled.
- **Recovery** — Rotate during an unsaved transaction. Background the app and allow Android to reclaim its process. Return via Recents and verify the amount, note and account. No automatic posting should occur. Do not force-stop or swipe the task away for this check.
- **Accessibility** — Check light and dark modes, large font and display settings, landscape, TalkBack order, chart selection, validation feedback, keyboard dismissal and the last list item. Try gestures and three-button navigation on One UI.

## Samsung M14 performance

Use an optimized build with the same test signature on a separate synthetic profile. With 10,000 records, record five cold launches to usable Home and ten saves to updated balances. Target a median under 2 seconds for startup and under 300 ms for saving. Label debug results separately. If this dataset or build is unavailable, report the performance check as unmeasured.

## Automated coverage and release

[Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml) builds the original v0.2.0 commit and the candidate with one disposable runner key. On clean API 26, 30 and 35 emulators the upgrade probe seeds a real v0.2.0 installation, replaces its APK in place, compares records and edits a single poisha. A separate process verifies the edit. The fixture archives the ৳4,000 DPS and a custom category, so it expects ৳18,000 active savings, ৳4,000 archived and the same total funds as above.

Only after that check does CI remove its disposable fixture and run the clean-install suite. API 30 also runs JVM tests and debug lint. API 35 also checks the optimized release in both themes after a direct v0.2.0 upgrade and on a clean install. The upgrade must show ৳48,099.50 available on Home. CI uses no production key.

Record the commit, device, Android version, upgrade outcome, any failed step and measurements. Omit personal data. Review device results and obtain approval before merging PR #3. Verify the merged commit on main before tagging v0.3.0, publishing the release notes and removing the merged feature branch.

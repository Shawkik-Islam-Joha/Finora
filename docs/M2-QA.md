# Finora 0.2.0 verification

**Historical QA · 0.2.0.** These fixtures and results apply to 0.2.0. Use the [1.0.0 verification record](M7-QA.md#published-release) for current results and the [recovery guide](RELEASE-1.0.0.md#upgrade-and-recovery) before changing installations.

Target version code 2, Room schema 1. Use synthetic records on a test device. Do not uninstall a copy containing important data to make room for a build signed with a different key.

## Automated checks

| Coverage | Check |
| --- | --- |
| Ledger | Reconcile 20,000 mixed postings in two orders against independently accumulated balances. Check 10,000 decimal round trips and the existing one-poisha transfer test. |
| Persistence | Compare Home and Accounts balances at each step of the sample ledger below. Reopen the database after corrections, deletion, rename and archive. Reopen again after restoring. |
| Concurrency | Submit 64 distinct transfers concurrently. Verify exact amounts and IDs after reopening. Race an archive against a transfer and verify either valid commit order after reopening. |
| Regression | Check navigation, the version in More, entry and discard, archived references, overflow rollback, duplicate submissions and unchanged Room schema. |
| Editors | Tap the icon and color before typing, then check the saved values. Also type a category name first, dismiss the keyboard, select Teal and verify the draft survives activity recreation. |
| Compatibility | Run connected tests on API 26, 30 and 35. Run the JVM suite on debug and lint both build types. |
| Release | Verify the APK signature on a disposable CI copy, check permissions and launch the optimized app in light and dark modes on API 35. No production signing key is used. |

The [Android CI runs](https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml) are the source of results for each commit. The same test on three Android versions counts as one test with three executions. The stress cases check correctness and do not establish a performance limit.

### Run locally

In PowerShell at the project root, with the Android SDK and a compatible JDK configured, run

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:lintRelease :app:assembleRelease
```

With a disposable emulator running, use `.\gradlew.bat :app:connectedDebugAndroidTest`. Instrumentation can replace or remove the installed app. Keep personal data off the test device.

## Physical device check

Start with a fresh test profile and airplane mode enabled. Add Cash with ৳1,000.00 and Reserve of type Savings with ৳200.00. Use the same opening date for both. Record the following in order on or after that date.

| Action | Available | Savings | Archived | Total funds | Income | Expenses |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Open both accounts | 1,000.00 | 200.00 | 0.00 | 1,200.00 | 0.00 | 0.00 |
| Receive ৫০০.২৫ in Cash | 1,500.25 | 200.00 | 0.00 | 1,700.25 | 500.25 | 0.00 |
| Spend 120.75 from Cash | 1,379.50 | 200.00 | 0.00 | 1,579.50 | 500.25 | 120.75 |
| Transfer 300 from Cash to Reserve | 1,079.50 | 500.00 | 0.00 | 1,579.50 | 500.25 | 120.75 |
| Archive Reserve | 1,079.50 | 0.00 | 500.00 | 1,579.50 | 500.25 | 120.75 |
| Restore Reserve | 1,079.50 | 500.00 | 0.00 | 1,579.50 | 500.25 | 120.75 |

- Check the final totals on both Home and Accounts. The archived line is hidden when no account is archived.
- Verify exactly three Activity rows, including a single Cash → Reserve transfer. Restart the app offline and verify the same rows and balances.
- Try zero and 1.234. Confirm that neither saves. Discard the draft.
- Rotate during entry. Check the draft, keyboard and Save button. Try large text and both color modes.
- In More → Categories, type a name, dismiss the keyboard, choose the Food icon and Teal, save and reopen the category. Verify both selections.
- Verify More shows 0.2.0. Record the Android version and tested commit with the result.

## Release boundaries

Review the final CI results and the physical device checks before merging the milestone PR. Prepare a tag from the approved merge commit. No release key, personal ledger or backup file belongs in Git. Manual backups, transaction editing in the UI, search and filters are outside this build.

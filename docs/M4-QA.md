# Finora v0.4.0 upgrade and release checks

**Historical QA · 0.4.0.** These fixtures and results apply to 0.4.0. Use the [1.0.0 verification record](M7-QA.md#published-release) for current results and the [recovery guide](RELEASE-1.0.0.md#upgrade-and-recovery) before changing installations.

Candidate version 0.4.0, code 4, package `com.shawkikjoha.finora`, Room schema 7. Track the current candidate and evidence in [draft PR #4](https://github.com/Shawkik-Islam-Joha/Finora/pull/4). This checklist is for synthetic records only.

## Automated verification

The CI emulator starts empty. The debug suite covers Android APIs 26, 30 and 35. The release smoke test uses API 35 and a temporary signature from the runner's debug keystore. That build must never be distributed as a production APK.

1. Build v0.2.0 and v0.3.0 from pinned commits and check the original schema against the current repository. Seed each separately with five accounts, 21 categories, eight transactions, archived references and Bangla text. The v0.3.0 fixture also exercises a custom month, amount visibility, recent count, hidden sections and reversed order.
2. Install over each baseline with matching keys. Compare every original ledger column including IDs, nulls and timestamps. Check SQLite integrity, foreign keys and absence of invented wealth contracts. Compare balances and history, change one posting by one poisha, force-stop and recheck. Newly added Home sections must be hidden.
3. On API 35 also upgrade each baseline directly to the optimized APK. Check package, version, absence of Internet permission, airplane mode and Home in both themes. Replace the binary with the same-key debug APK to inspect the migrated data. This is a separate fixture from the direct debug upgrade.
4. Run the instrumentation suite including fresh storage, mixed wealth, concurrent retries, linked edits, stale writes and overflow. The cancellation test pauses after a nested contribution and transfer, cancels before the outer commit, reopens storage and retries once. It simulates coroutine cancellation, not power loss.
5. Run optimized startup again after the device suite. Review lint, checked-in schemas and [performance exceptions](M4-PERFORMANCE.md).

### Candidate evidence

[Android CI run 52566477192](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52566477192) tested the v0.4.0 application at `a24e92a`. All three jobs passed. The matrix reported 86 JVM tests and 102 instrumentation cases on each API. Both baseline upgrades passed debug checks on every image. Both optimized upgrades on API 35 displayed ৳48,099.50 available in light and dark mode, passed the post-upgrade record comparison, and retained the expected balances after the one-poisha edit and restart. The final optimized build launched offline in both themes.

The API 35 stress fixture measured 579 ms for six-date history and 469 ms from repricing to a current snapshot. Historical refresh remains above the proposed 500 ms reference. No phone timing is inferred. The candidate follow-up adds the randomized JVM test below and documentation only. See PR #4 for the final revision to install.

### Independent calculation checks

PortfolioOracleTest generates 2,000 portfolios with seed 410. It checks each monthly loan row using integer division and remainders, verifies ACT/365 interest and 16 ana per bhori after a resale deduction, then compares partial disposal basis and final net worth. The expected amounts use a separate integer ties-to-even rule. Run it with the standard JVM suite or individually with `bash gradlew :app:testDebugUnitTest --tests '*PortfolioOracleTest'`.

### Reference totals

The upgrade fixture archives the DPS account. Expected available funds are ৳48,099.50, active savings ৳18,000.00, archived funds ৳4,000.00 and total funds ৳70,099.50. The one-poisha edit increases available and total funds by ৳0.01. Personal test datasets can differ.

The separate mixed portfolio test uses literal expected amounts. No displayed subtotal is used to generate another expected value.

| Component | Expected BDT |
| --- | ---: |
| Cash after actual payments, collections and trades | 3,105.99 |
| Savings, including 500 reserved | 2,000.00 |
| Paid deposit principal | 1,000.00 |
| Gold, 16 ana at 1,000 per bhori less 10% | 900.00 |
| Two remaining shares at 250.01 with 50% ownership | 250.01 |
| Principal receivable | 600.00 |
| Total assets | 7,856.00 |
| Outstanding liability | 15,000.00 |
| **Net worth** | **−7,144.00** |

## Device checks before release

Keep the existing installation. Never uninstall, clear storage or downgrade a populated database. Backups are unavailable. Cancel any Android Studio prompt to uninstall. If signatures differ, use the original signing key or a separate disposable device. Do not run connected instrumentation tests on either populated installation.

1. **Baseline.** On each device record the installed version under More, account balances, total funds, Activity count with filters cleared, a Bangla note, archived items and Home settings. If already on an M4 development build, record that separately from a v0.3.0 upgrade. Use a second emulator for a clean install.
2. **Update.** In the project directory check Git status. Preserve local work. Use the following PowerShell commands while the development branch is open. Stop on errors, local edits that could conflict or a revision different from the tested commit in PR #4.

   ```powershell
   git status --short
   git fetch origin
   git switch feature/m4-wealth
   git pull --ff-only origin feature/m4-wealth
   git rev-parse --short HEAD
   ```

   Sync Gradle. Run the same app variant using the same keystore. Verify More shows 0.4.0. Check every baseline value before entering new data. Accounts must not turn into contracts automatically.
3. **Offline.** Enable airplane mode, relaunch and check both themes. With no new holdings or debts, Insights net worth should equal total funds. Check Home masking also hides Insights and that the optional cards start disabled on upgrade.
4. **Savings.** Reserve ৳500 from existing free savings, then release it. Total funds stay constant. Pay one ৳1,000 DPS installment by transfer. Available funds fall by ৳1,000 and locked deposits rise by the same amount. Check that linked principal is protected in Activity.
5. **Assets and debt.** Add an opening holding, verify incomplete net worth, then give it a price. Confirm a past date excludes later quotes. Lend ৳500 from cash and collect ৳200 principal plus ৳10 interest. Outstanding principal becomes ৳300. Net worth rises by ৳10 relative to before lending.
6. **Pixel 8 API 37.2.** Repeat the focused-note duplicate-save case ten times with a ৳150.75 expense, alternating Bangla and Latin notes. Each Save creates one row and reduces total funds by exactly ৳150.75. Stop on a restart or freeze and capture the time and sanitized stack trace.
7. **Samsung M14.** Follow the [timing and accessibility protocol](M4-PERFORMANCE.md). Check maximum scaling, TalkBack, rotation, keyboard focus and the last scrollable row. Record actual launch, save and refresh measurements with build type, OS and dataset.
8. **Restart.** Force-stop, reopen offline and compare balances, links, schedules, preferences and notes. Restore normal device network settings afterward.

| Device | Status | Evidence needed |
| --- | --- | --- |
| Pixel 8 API 37.2 | Pending | Installed versions, before and after values, ten duplicate attempts, accessibility observations |
| Samsung M14 | Pending | Installed versions, before and after values, timings, accessibility observations |

## Publication

Review device results and unresolved issues with the maintainer. Obtain release approval, merge the verified PR, verify Android CI on main, tag that exact commit as v0.4.0 and publish the [release notes](../CHANGELOG.md). Confirm the release and tag before deleting the merged branch. Keep historical tags and schema snapshots intact.

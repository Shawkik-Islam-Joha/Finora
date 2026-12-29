# M4.9 interface and performance checks

Build 0.4.0-dev, schema 7. The [development PR](https://github.com/Shawkik-Islam-Joha/Finora/pull/4) records the exact tested commit, CI run, timings and any remaining exceptions. These checks leave the user's database alone.

## History replay

The dashboard reads all dates in a single Room transaction. It builds the ledger index once after releasing the transaction, assigns each event to its first eligible cutoff and accumulates balances using wide integers. A transfer enters only when both accounts exist. Each date still gets its own valuation and debt cutoff. No result is persisted across edits. Room invalidations trigger a fresh snapshot, and privacy masking stops dashboard collection. Home skips the five historical periods.

| JVM experiment | Median | Observed range |
| --- | ---: | ---: |
| Six independent snapshots | 245.3 ms | 151.5–425.6 ms |
| One indexed history | 91.9 ms | 40.0–226.2 ms |

Measured during development of 7abd88f on Linux, OpenJDK 21.0.13, Kotlin 2.3.21, 512 MiB fixed heap. Run scripts/HistoryProfile.kt with Bdt.kt, LedgerModels.kt and LedgerSnapshot.kt in the same Kotlin module. Seed 49 generates 100,000 unordered entries across 20 accounts with staggered openings and archived rows. Four warmups per implementation precede 11 sequential samples per implementation. Every sample compares all six complete reports with the previous calculation. The timings include index construction and equality checks. They exclude Room, Android startup and rendering. Host load and GC vary.

## Automated Android checks

- WealthProfileTest uses a disposable file database on API 35. It records one warmup and five measured cycles of posting, reserving funds and reading six dashboard dates. Each cycle adds one transaction and reservation to a single savings account and goal.
- A bulk fixture then brings the database to 100,006 transactions, 10,000 one-unit assets and 1,000 goals. The timed samples cover one ledger DAO read, one full dashboard read, then a quote write through emission of the corrected current total. Expected net worth changes from ৳12,006 to ৳12,007. The fixture bypasses normal entry UI. Timing begins after seeding. These stress figures are diagnostic and have no phone pass threshold.
- HomeDashboardTest renders 1,000 goals in a 360 × 200 dp viewport and jumps by key to the last goal. It verifies the first is out of composition. Elapsed time includes the Compose test driver and assertions. This measures a harness operation, not frame rate.
- WealthControlsTest exercises double font scale, light and dark themes, focus, Bangla and Latin digits, minimum stepper size, validation, progress semantics and large choice filtering. Other device tests cover masking, state changes and three duplicate saves with a focused note. The optimized release smoke test launches in both night modes. Android launch TotalTime ends at the first displayed activity, before the UI Automator check for usable Home.
- Inspect FinoraProfile lines in the API 35 job. The app itself does not log financial data. Timing samples come from synthetic test data only.

## Device exceptions and follow-up

The CI matrix uses emulators at API 26, 30 and 35. A short Compose viewport and semantics checks do not prove physical rotation, maximum system text scaling or spoken TalkBack output. No Samsung M14 or API 37.2 emulator was connected to this workspace. Keep the following checks open for device QA.

1. On a disposable Samsung M14 installation record OS, build SHA, dataset and power mode. Run five cold launches after force-stop and time to the first usable Home balance. Record median, maximum and all misses against 2 seconds.
2. With a typical ledger, measure five transaction saves and five goal contributions through updated balances. Target under 300 ms each. Time five quote edits through the updated dashboard, targeting under 500 ms. Record separate results for stress data.
3. Rotate through both orientations with maximum system font and display size, in light and dark modes. With TalkBack enabled verify date input, focused stepper controls, goal labels and progress, chart signs and amounts, and that hidden amounts cannot be read. Check the last item clears the floating button.
4. On Pixel 8 API 37.2 repeat Activity → Duplicate on a ৳150.75 expense with the keyboard open. Change the note, save once and check exactly one new row with the correct balance delta. Repeat ten times with alternating Bangla and Latin notes. Capture a timestamped crash or ANR trace if the process restarts. Never clear a real user's ledger to run this test.

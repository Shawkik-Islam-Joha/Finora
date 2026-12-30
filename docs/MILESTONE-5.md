# Milestone 5 · Smart Budgets & Financial Intelligence

**v0.5.0** · [PR #5](https://github.com/Shawkik-Islam-Joha/Finora/pull/5) · Baseline [v0.4.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.4.0)

Finora helps users plan spending, understand trends and review financial statements offline. Keep all five destinations, Material You, Android API 26+, Bangla and Latin amount entry, accessibility and shared privacy masking. No account registration, advertising, tracking, remote AI or new network dependency.

## M5.1 · Budget and analytics architecture — Critical

**Implemented in PR #5.** Add the Room migration, repository, monthly snapshots, recurring templates, calendar ranges, reactive ledger aggregation and comparisons. Verify with populated legacy data, boundary cases and regression tests. No budget screen in this segment.

### Accounting and storage contract

- Version 8 adds only the budgets table. No opening funds, accounts or transactions are created by migration or budgeting. Keep schemas 1–7 and the full migration chain.
- One overall spending plan per start month, with a separate recurring template key. A template starts in its named month. Materialize each month once. Later edits to templates never rewrite existing months. Archiving preserves history. Reject overlapping saved periods.
- Use a monthly anchor from 1 to 31. Clamp each boundary to the last valid day independently. A January 31 cycle ends just before February 28 (29 in leap years), then the next ends just before March 31. Use local start-of-day boundaries in the chosen zone, inclusive start and exclusive end.
- Fixed limits are positive integer poisha. Percentage limits use 1–10,000 basis points of recorded income in the range, rounded down once. Planned income is optional and independent. Zero recorded income gives a zero percentage allowance. Fixed budgets work without income.
- Aggregate posted income and expenses only. Include actual interest and fees when recorded as income or expense. Exclude transfers, savings movements, principal, purchases and sales of holdings, valuations, reservations and opening balances. Include archived records and keep uncategorized activity separate. Use wide totals and recompute after edits, deletions and reversals.
- Compare complete adjacent cycles or equal elapsed days (capped at the prior cycle end). Label dates and avoid percentages when the denominator is zero. Budget arithmetic must never write to the ledger.

## M5.2 · Monthly budget management — Critical

Create, edit, copy, archive, restore and delete monthly plans with confirmation. Support fixed and percentage limits, planned versus actual income, flexible start dates, repeating plans, pause/resume and browsing previous cycles. Show planned savings, spent, available and usage. A ৳20,000 limit with ৳8,500 spent leaves ৳11,500 (42.5% used).

### Implementation and verification

Open **More → Monthly budgets**. Choose the start month with the arrows or jump to a saved month in history. Copying the previous month opens an editable draft. Archive keeps a month readable. Delete removes the plan only. Show amounts on Home or Insights before editing when privacy masking is on.

A single repeating plan stores the next start month. Finora checks for due cycles while open and catches up on launch. Existing or overlapping months take priority. Resume starts with the next eligible cycle and skips paused months. Stopping removes the template only. Saving without the repeat switch leaves the schedule alone.

Check a fixed ৳20,000 budget with planned income of ৳30,000 and recorded expenses of ৳8,500. Expect ৳10,000 planned savings, ৳11,500 remaining and 42.5% used. Change to 50% with actual income of ৳20,000. Expect a ৳10,000 limit, ৳1,500 remaining and ৳15,000 planned savings. Without actual income the percentage limit is zero and usage is undefined.

## M5.3 · Category budgets and spending limits — Critical

Allocate and redistribute the overall limit across built-in and custom expense categories. Validate allocations and show unallocated funds, unbudgeted spending, history and overages. Default warnings start at 70%, 90% and 100%. Allow customization and pair colors with labels and icons. Spending over a limit remains recordable.

### Implementation and verification

Open **More → Monthly budgets → Create budget** or **Edit → Add category limit**. Pick an active expense category, set the limit and choose two ascending warning percentages from 1 to 99. Apply the change to the draft, then save the month. Lower one category and raise another in the same draft to redistribute funds. Remove all limits before changing the budget type.

- Fixed budgets allocate BDT. Income-based budgets allocate percentages **of the spending limit**, up to 100% combined. Round each share down to poisha and leave the remainder unallocated.
- The overview distinguishes unassigned capacity from actual expenses without a limit, including uncategorized entries. Tap a category to compare the selected cycle with the preceding three using the same start day.
- Existing limits remain in history when a category is archived. Copies and new repeating months omit archived categories. Choose Replace repeating plan to apply edited limits to future months.
- Room schema 9 adds category_limits with a unique budget/category key. Deleting a budget cascades only to its limits. The 8 → 9 migration starts existing budgets with no category limits.

Check ৳6,000 for Food in a ৳20,000 fixed plan. At ৳4,200 spent expect Caution and ৳1,800 left. At ৳6,001 expect ৳1 over. A ৳500 expense without a limit changes total spending and unbudgeted spending, leaving the ৳14,000 unallocated capacity unchanged.

## M5.4 · Budget tracking and rollover — High

Show days left, daily allowance, average spend, projected closing spend, potential overage, pace versus time and historical performance. Support reset, surplus only, deficit only or both, with caps. Carry forward once per cycle and recalculate after corrections. Example: ৳2,000 unused plus a ৳20,000 base gives ৳22,000 without changing account balances.

### M5.4 calculation rules

Open **More → Monthly budgets → Create budget or Edit → Rollover**. The receiving budget selects reset (default), unused funds, overspending or both. Set an optional positive BDT cap. To propagate the rule, enable monthly repetition or replace the repeating plan.

- Apply the receiving rule to the previous cycle’s signed closing balance, then clamp the result to the cap in either direction. Add this once to the new base. Recalculate from posted entries whenever a budget or entry changes. No transfer or balance adjustment is posted.
- Only adjoining completed cycles qualify. Gaps, deleted plans and resets break the chain. Archived snapshots retain their history. Future plans show their base until the cycle starts.
- A deficit exceeding the base leaves zero available and a signed overage. Fixed category limits stay unchanged. Percentage shares use the nonnegative adjusted allowance. Planned savings use planned income and the base rule.
- Days elapsed and days left both include today. Divide nonnegative remaining funds by days left and round down to poisha. Project the full cycle from recorded spending divided by elapsed calendar days, rounding once to the nearest poisha. Use the current income-based limit without predicting future income.
- Completed cycles show actual daily averages and final results. Future cycles have no forecast. Room 10 adds two nullable settings to budgets. Existing plans and templates default to reset.

Verify a ৳20,000 base following a ৳2,000 surplus. A ৳1,500 cap gives ৳21,500. Correct the previous cycle to a ৳500 deficit. Both directions now gives ৳19,500, while surplus only gives ৳20,000.

## M5.5 · Advanced financial analytics — Critical

- Income by source, category and account, averages, consistency, growth and highest/lowest periods.
- Expenses by day, week, month and year, category shares, account totals, top days and entries, average amounts, weekday/weekend comparisons, frequency and trends.
- Savings rate, net savings, goals, DPS contributions, investment gains and losses, allocation changes, net worth growth, debt trends and repayment progress.
- Compare today, week, month, year and custom dates with previous or equivalent elapsed periods. State missing data and preserve transaction drill-down.

**Implemented in Insights → Reports → Advanced analytics.** Reveal amounts to open the report. Choose Spending, Income or Wealth. Select a spending or income row to inspect the entries behind it. Source groups use exact trimmed notes because the ledger has no separate payer field. Monthly consistency counts months with entries, including partial months in the denominator. Weeks start on the device locale’s first day. Weekend totals cover Friday and Saturday.

Calendar comparisons use elapsed days capped at the previous period’s end, or the whole previous period with the switch off. Custom ranges include both selected dates and compare the same number of preceding days. Percentage growth requires a positive baseline. Savings rate uses net cash flow divided by income. Net saved tracks movements across the active savings and deposit boundary. Opening balances and goal reservations do not count as income. Missing valuations remain incomplete.

Regression coverage includes leap years, empty months, wide amounts, ledger corrections, savings transfers, goal reservations and opening an expense from its category. No schema change.

## M5.6 · Interactive charts and Insights redesign — High

Keep the bottom tabs. Within Insights offer Overview, Spending, Income, Budgets, Wealth and Reports. Use a spending donut, income pie, grouped cash-flow bars, balance and wealth lines, cumulative spending area, category rankings, stacked monthly bars, budget rings and a daily heatmap where useful. Support selectable points, legends, date and category filters, amounts/percentages, expansion, accessible summaries and optional motion. Handle negative, zero, incomplete and very large values without misleading charts or privacy leaks.

**Implemented in Insights.** Overview pairs six months of income and expenses with balance history. Spending and Income rank categories for the selected month through the chosen day. Select a slice or a ranked row to filter the cumulative curve and daily calendar. Stacked expenses use the four largest categories across all six months and group the rest together. Months with no posted entries show zero recorded flow. The latest month may be partial.

Budgets displays the full saved cycle containing the selected date, with rollover and category limits. Usage rings stop at 100% while the numeric label and overage show the actual result. Wealth retains allocation, goals, gains, maturities and debt details. Reports opens the existing comparative analytics. Reports remain available in-app.

Expand cards for larger plots and exact values. Chart selection motion originally defaulted to off; M5.6.1 replaces the standalone switch. The shared visibility control removes financial content from Insights when masked. Missing net worth samples break the line. Money stays in integer poisha until drawing. No network or schema change.

## M5.6.1 · Material 3 Insights refinement — High

Keep the v0.5.0 target and the six Insights sections. Use a compact scrollable Material 3 tab row, a shared end-date control and tonal cards; move the advanced analytics entry into Reports. The overview retains net worth, cash flow and balance history and adds asset allocation. Spending and Income both expose six-month trends. Budgets includes rollover and the current cycle's allowance and forecast.

- Grouped and stacked bars use rounded shapes, semantic income/expense colors, BDT axes, subtle gridlines and a selected-month highlight.
- Balance history and daily cumulative curves use a tonal area, a selected-point guide and exact BDT detail. Missing valuations leave gaps; signed axes include zero and negative values. Touch or scrub horizontally, or use the labelled previous/next controls and accessibility actions.
- Category and asset allocation charts use a separated donut with selectable slices and ranked legend rows. Retain exact amounts outside the chart; use Amount/Share controls for category rankings. Keep incomplete or negative allocations as a text breakdown instead of a misleading ring.
- Expanded charts retain the selection and show larger plots and exact-value rows. Display readable dates. Preserve shared privacy masking, lazy goal lists, budget math, all report comparisons and transaction drill-downs.
- Remove the standalone chart animation switch. Use the Compose selection transition, which obeys Android's animation duration scale including disabled animations. No database, ledger, financial engine, dependency or version change.

### Validation

- JVM: signed, zero, tiny and huge BDT scales, distinct ticks, empty/missing samples, human-readable dates and plot hit bounds; existing cash-flow and budget reconciliation tests remain.
- Instrumentation: tap and scrub monthly charts, step selection, expand/collapse, verify the selected amount after a light-to-dark/dynamic theme change with 200% text, verify category filtering, calendar selection, Reports drill-down and shared privacy.
- Device release checks: 360 dp and narrower widths, landscape/short height, 100% and 200% text, light/dark and API 31+ dynamic color, visually check contrast, axes, chart clipping, touch selection, TalkBack and animation scale 0x. Verify on the existing API 26/30/35 CI matrix and a supported physical Android device before release. Do not mark these device checks passed until actually run.

### Activity and Insights follow-up

Activity shows Matches below the search field only for a nonblank search, including zero results. The sort menu and daily headings remain. Insights opens directly on the tabs. Privacy follows Home, with a text action to reveal masked amounts.

Tap the period button on Overview, Spending, Income or Wealth to select a calendar week, month or inclusive custom range. Week starts follow the device locale. Current periods stop at today. Choose any day in a past week or month to view that full period. The same dates apply across these four sections, replacing the fixed six-month chart window. For more than 31 days, group consecutive days into at most 31 intervals and omit the day grid. Balance history samples up to seven dates including both endpoints. Net worth and allocation are closing snapshots. Budgets retain their own cycle picker and Reports retains its comparative filters.

## M5.7 · Financial reports — Critical

Open **Insights → Reports → Financial reports**. Choose Monthly, Annual or Custom. Tap the displayed dates to pick any day in a month or year, or set both inclusive endpoints for a custom report. Current periods stop today. Completed months and years compare against the full previous calendar period. Partial periods compare elapsed days, capped at the prior boundary. Custom ranges compare the preceding equal number of days.

- Cash flow and category reports support all accounts or one account, including archived accounts. Expand transaction types and categories to review the underlying ledger entries. Compare income and expenses with the previous period.
- Reconcile opening funds plus opening balances introduced during the period, net cash flow, signed principal and net transfers against closing ledger balances. Internal transfers cancel across accounts. Display any discrepancy explicitly.
- Budgets show selected spending separately from overlapping full cycles with rollover and remaining balances. Savings and goals, debt and lending, investments and assets, and net worth use the same historical valuations as Advanced analytics.
- Reports are read-only, in-app and covered by Insights privacy masking. No PDF generation, schema change or version bump.

## M5.8 · Financial health and smart insights — High

Open **Insights → Overview → Financial health & smart insights**. The screen follows the selected week, month or custom dates, compares the preceding equal number of days and respects privacy masking. Observations use local ledger records. Each indicator explains its calculation or why it is unavailable.

- Show recorded spending changes, income less expenses, expense and savings ratios, days without entries and changes in outstanding debt. With no expenses, require explicit zero-spending confirmation for this view. Refreshing the data or leaving the screen clears confirmation. Never write a synthetic transaction.
- Repayment burden uses posted borrower principal, interest and fees divided by positive income. Exclude collections and write-offs. Compare opening and closing net worth only with complete, non-stale valuations and a positive baseline. Show recorded goal balances against current targets.
- Estimate emergency days from available non-savings funds and recorded spending over at least seven days with three spending days. Measure consistency by relative mean absolute deviation across spending days only.
- Compare spending through the selected end date with the active cycle’s adjusted limit and elapsed share. Project only during the current unfinished cycle after seven days and at least three observed spending days in the selection and cycle. Show projected excess as a conditional estimate.

## M5.9 · Home integration and interface refinement — High

Use **Home → Customize Home** to enable and reorder budget overview, daily allowance, warnings, forecast, comparisons, financial health, smart insights and savings rate. These default to off, including on upgrades. Budget cards follow the active cycle. Health cards use month-to-date and the preceding equal number of days. The Home calendar button opens monthly budgets, also accessible from Insights and More. Respect privacy masking and avoid loading disabled analytics.

### Hold to confirm

Tap Delete, then hold the confirmation button for one second. The fill shows elapsed time. Releasing early, moving outside the button or leaving the dialog cancels the hold. Hardware keyboards can hold Enter or Space. Accessibility services can use the long-click action. Apply this to transactions, Quick Add templates, budgets and repeating plans, category limits, asset and debt removals, price removals and destructive reversals. Discard, Cancel, Archive and Undo remain single actions.

### More and Quick Add

- [x] Group More into outlined tiles under Your money and Assets. Move Savings, DPS & FDR and Goals out of Accounts. Keep balances and account editing in Accounts.
- [x] Add **More → Quick Add**. Create, name, edit, delete and use saved activities on this screen. Store the type (expense, income or transfer), amount, account, category or destination account, and optional note locally.
- [x] Show the amount and accounts before use. Tap Record once to add an entry with the current date and time. Offer Undo and guard against double taps. Never post on a schedule or when saving a template.
- [x] Reuse ledger validation. Block invalid or archived references and offer editing. Verify persistence after restart, balance and Insights updates, and that template edits or deletion leave past entries intact.

## M5.10 · Performance, upgrades, device QA and release — Critical

See the [release checks and remaining physical device QA](M5-QA.md).

- Reconcile rollover, edits, deletions, decimal precision, principal, transfers, savings and holdings. Cover leap days, zero income, negative balances and overflow.
- Profile 10,000+ entries, cold/warm startup, query counts, memory, lazy lists, charts and restoration during layout.
- Verify in-place upgrades from v0.4.0 and older schemas, persistence offline, both themes, Samsung M14 and API 26/30/35 CI including optimized builds.
- Update README, changelog, architecture and release notes. Merge after green checks, verify main, tag and publish v0.5.0, then prune merged branches.

## Scope exclusions

PDF generation, printing and PDF export of transactions, statements and Insights are out of scope for all milestones. CSV portability and manual backup/restore remain planned.

## Later milestones

M6 covers reminders, notifications, PIN/biometric lock, encrypted user-controlled backup and restore, CSV and data portability. M7 covers production hardening, accessibility, migration and final release validation.

# Milestone 4 — Savings, goals, assets and debt

**Target v0.4.0 (version code 4)** · [Roadmap](ROADMAP.md) · [Architecture](ARCHITECTURE.md)

**Status — M4.1 through M4.9 implemented on the development branch. M4.10 is in device QA. The automated upgrade checks passed. Device exceptions and release approval remain open. See draft PR #4 for CI results.** This is the working scope for Milestone 4. Update the checklist as each segment passes review and CI. Savings goals and DPS management are the flagship features. Lending, borrowing and loans feed the net worth calculation.

## Progress

- [x] [M4.1 — Financial engine and database](#m41)
- [x] [M4.2 — Savings management](#m42)
- [x] [M4.3 — Financial goals](#m43)
- [x] [M4.4 — DPS and fixed deposits](#m44)
- [x] [M4.5 — Gold and precious metals](#m45)
- [x] [M4.6 — Other assets and investments](#m46)
- [x] [M4.7 — Debt, loans and personal lending](#m47)
- [x] [M4.8 — Net worth and wealth dashboard](#m48)
- [x] [M4.9 — Interface, accessibility and performance](#m49)
- [ ] [M4.10 — Upgrade testing, device QA and release](#m410)

## Accounting rules

Keep Finora offline-first. Store BDT as integer poisha, retain precise quantities and rates, and round only at documented boundaries. Separate estimates from posted amounts. A financial event and its linked records must succeed or roll back together. Give each submission a stable ID so a retry cannot post twice.

| Event | Effect on balances | Effect on cash flow reports |
| --- | --- | --- |
| Allocate existing savings | Reserve part of a balance for a goal | None |
| Fund savings, DPS or FDR from cash | Move principal between accounts | None |
| Buy an asset from cash | Reduce cash and record the holding once | Separate acquisition from spending |
| Revalue an asset | Update its value and unrealized gain or loss | None |
| Sell an asset | Increase cash and remove the quantity sold | Separate proceeds from realized gain or loss |
| Lend money | Reduce cash and increase receivables | Principal excluded from expenses |
| Borrow money | Increase cash and liabilities | Principal excluded from income |
| Collect or repay principal | Move cash and reduce the matching outstanding balance | Neither income nor expense |
| Receive interest or pay interest and fees | Update the linked account once | Received interest is income. Paid interest and fees are expenses. |

Opening holdings and outstanding debts entered for earlier dates must not invent current cash movements. A record linked to an existing transaction must not generate a second posting. Show the impact before editing or reversing linked records. Reject changes that would leave an invalid allocation, holding or repayment schedule.

<a id="m41"></a>
## M4.1 — Financial engine and database

See [financial contracts and migration rules](M4-ARCHITECTURE.md).

- Extend Room for goals and allocations, deposit plans and installments, holdings and valuations, counterparties, loans and repayments. Index history and due-date lookups.
- Design explicit links to existing accounts and transactions. Document posting types, currency precision, rounding, date handling, overflow behavior and deletion rules before implementation.
- Add an explicit migration from schema 1 to the next schema. Preserve IDs, timestamps, archived references, Bangla text and dashboard preferences. Keep historical schema files.
- Build shared calculations for savings availability, maturity estimates, cost basis, receivables, liabilities and net worth.

**Pass when** existing ledgers reconcile to the poisha, failed writes leave no partial records and repeated submissions produce one event.

<a id="m42"></a>
## M4.2 — Savings management

- Show savings by account, monthly deposits, withdrawals, net movement, growth, optional monthly targets and a savings projection calculator.
- Separate regular savings, locked deposits and goal allocations. Show how much can be withdrawn without breaking allocations. Offer a reallocation or release step when required.
- Support deposit, withdrawal and transfer history with dates, notes and balance previews. Add optional institution, nickname, last four digits, rate, icon and color.

**Pass when** ৳18,000 regular savings plus ৳4,000 locked DPS gives ৳22,000 total. Allocating ৳8,000 from regular savings leaves ৳10,000 freely available and preserves the total.

<a id="m43"></a>
## M4.3 — Financial goals

- Support emergency funds, sinking funds and custom goals. Include target, optional deadline, priority, linked savings accounts, initial allocation, notes and appearance.
- Offer **Allocate existing savings** and **Transfer and allocate**. Support withdrawals, reallocations, target changes, pausing, completion, archival, restoration and contribution history.
- Show progress, remaining amount, suggested daily, weekly and monthly contributions, shortfall and estimated completion from history. Handle insufficient history, no deadline, overdue goals and overfunding explicitly.

**Pass when** two goals cannot reserve the same poisha and a transfer plus allocation commits once. A ৳100,000 goal with ৳35,000 saved and ten monthly payments left requires ৳6,500 per payment.

<a id="m44"></a>
## M4.4 — DPS and fixed deposits

### DPS installment plans

Track institution, linked deposit and payment accounts, installment amount, start date, due day, term, interest rate, quoted maturity, deductions and notes. Show a calendar, paid and remaining principal, upcoming, due, partial, advance, missed and overdue installments. Support historical payments, corrections, multiple installments, late fees, early closure, settlement and renewal.

Offer to link a matching transfer to an installment. Existing deposit balances need explicit reconciliation before importing historical installments.

### Fixed deposit receipts (FDR)

Record principal, start and maturity dates, rate, payout frequency, compounding interval, tax, fees and renewal preference. Support quoted maturity, simple interest, compound interest and manual adjustments. Track actual interest payments, early encashment, partial settlements and renewal history.

**Pass when** 12 paid installments of ৳2,000 give ৳24,000 principal. Future interest stays outside income and net worth. Test zero rates, leap years, month-end dates and edits to linked transfers.

<a id="m45"></a>
## M4.5 — Gold and precious metals

See [metal accounting and corrections](M4-ARCHITECTURE.md#m45-gold-and-precious-metals). Open **More → Gold and precious metals**.

- Track jewelry, bars, coins, silver and other metals. Store gross, stone and net weights, purity, acquisition date, purchase cost, making charges, additional costs and notes.
- Support 24K, 22K, 21K, 18K, 14K and custom purity. Validate conversions for bhori, ana, rati, point, gram, kilogram and troy ounce against documented definitions.
- Support opening holdings, gifts, purchases, partial and full sales, loss and damage. Maintain dated manual prices by metal, purity and unit. Flag stale or missing prices and show optional resale deductions.

**Pass when** two bhori at a matching purity rate of ৳150,000 per bhori show ৳300,000 before deductions. Do not apply purity twice. Reject overselling and preserve the remaining cost basis after partial sales.

[Android CI #56](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52519451135) passed on `e3a2d6d` with 77 JVM tests, 86 connected tests each on API 26, 30 and 35, both previous release upgrades, schema checks, debug and optimized builds, lint and both startup themes. The Compose test enters two bhori in Bangla digits and verifies ৳300,000. Physical device and large-font review remains pending.

<a id="m46"></a>
## M4.6 — Other assets and investments

See [investment accounting and corrections](M4-ARCHITECTURE.md#m46-other-assets-and-investments). Open **More → Assets and investments**.

Track property, vehicles, electronics, business assets, collectibles, shares, mutual funds, bonds and custom assets. Record ownership share, quantity, acquisition method, cost, fees and valuation history. Support manual values, unit prices, straight-line or declining-balance depreciation, dividends, average acquisition cost and partial disposal.

**Pass when** ownership share applies once, a sale removes only the sold quantity, and realized returns reconcile separately from unrealized changes. Keep advanced portfolio analytics and live feeds outside this release.

[Android CI #59](https://github.com/Shawkik-Islam-Joha/Finora/actions/runs/52524854176) passed on `b736f7c` with 81 JVM tests and 89 connected tests on each of API 26, 30 and 35. Coverage includes a populated schema 5 upgrade, both prior releases, Bangla ownership input, partial sales, dividend income, reservation rollback, debug and optimized builds, lint, schema checks and startup in both themes. Physical device and large-font review remains pending.

<a id="m47"></a>
## M4.7 — Debt, loans and personal lending

### Money lent and borrowed

- Provide separate **Owed to me** and **I owe** lists. Group by person or institution and show gross balances in both directions. Keep counterparty names and optional notes local.
- Record direction, original principal, outstanding opening balance, issue date, optional due date, linked cash account and payment history. Distinguish an existing obligation from money changing hands today.
- Record partial and full collections or repayments. Preview cash and remaining principal before Save. Support corrections, early settlement and explicit write-offs with a reason. Archive settled records without losing history.

### Formal loans

- Track lender, term, installment frequency, rate, calculation method, fees, payment account and schedule. Support interest-free arrangements and manually entered lender schedules.
- Split each payment into principal, interest and fees. Show the remaining principal, next due date, upcoming and overdue amounts and actual payments separately from projections.
- Reject overpayment of principal, duplicate installments and invalid dates. Recalculate affected balances after an edit or reversal. Never post scheduled payments automatically.

### Reconciliation examples

| Test | Expected result |
| --- | --- |
| Lend ৳5,000 from Cash | Cash falls ৳5,000 and receivables rise ৳5,000. Net worth stays fixed. |
| Collect ৳2,100 including ৳100 interest | Receivable falls to ৳3,000. Income and net worth rise ৳100. |
| Borrow ৳10,000 into Bank | Cash funds and liabilities rise equally. Income stays fixed. |
| Pay ৳2,300 including ৳250 interest and ৳50 fees | Principal falls to ৳8,000. Expenses rise ৳300. Net worth falls ৳300. |
| Reverse the last payment | Restore the original account, principal, expenses and installment status together. |

**Pass when** these cases reconcile across Activity, accounts, the counterparty record and net worth, including after restart. A loan and its counterparty listing must represent one obligation.

<a id="m48"></a>
## M4.8 — Net worth and wealth dashboard

Open Insights for the current estimate, five previous month ends and a past-date picker. Use Home → Customize to enable the five optional cards. The visibility control applies to both tabs. Metal quotes older than 30 days carry a warning. See [the architecture notes](M4-ARCHITECTURE.md) for date and valuation rules.

**Net worth = total funds + attributable non-cash asset values + outstanding receivables − outstanding liabilities.**

Total funds include active, savings, deposit and archived account balances exactly once. Exclude goal allocations, future interest, unused loan limits and projected maturity proceeds from additional assets. Count secured assets at their attributable value and deduct their outstanding loan once. Flag missing valuations and distinguish estimates from complete totals.

| Example | Amount |
| --- | ---: |
| Total funds | ৳69,823.25 |
| Gold and other assets | ৳400,000.00 |
| Money receivable | ৳15,000.00 |
| **Total assets** | **৳484,823.25** |
| Outstanding loan | −৳50,000.00 |
| Other money payable | −৳5,000.00 |
| **Net worth** | **৳429,823.25** |

Show liquid and locked funds, allocation, historical wealth, gains and losses, savings progress, upcoming installments and maturities. Use dated valuations for historical views. Allow optional Home cards to be reordered, hidden and masked.

### Proposed navigation

| Existing tab | M4 additions |
| --- | --- |
| Home | Optional savings, goals, deposits, debt and wealth cards |
| Activity | Linked money movements and details |
| Accounts | Savings and deposit sections alongside existing accounts |
| Insights | Net worth, wealth history, allocation and savings performance |
| More | Goals, DPS, FDR, lending, borrowing, assets and valuations |

**Pass when** the example reconciles, internal transfers leave net worth unchanged and historical views use only information effective for the selected date.

<a id="m49"></a>
## M4.9 — Interface, accessibility and performance

[Measurements, test methods and device exceptions](M4-PERFORMANCE.md)

Use compact cards, consistent floating actions, readable charts, continuous progress bars and accessible date and duration controls. Cover empty, loading, error and stale-data states. Test Bangla and Latin input, TalkBack, maximum scaling, landscape, keyboard focus, both themes and privacy masking. Retest the intermittent API 37.2 duplicate-save crash documented in v0.3.0.

Run calculations off the main thread. Profile queries, lazy lists and cache invalidation. Record build, device, dataset and measurement method.

| Proposed Samsung M14 targets | Goal |
| --- | ---: |
| Cold launch to usable Home | Under 2 seconds |
| Typical transaction save or goal contribution | Under 300 ms |
| Dashboard refresh or asset valuation update | Under 500 ms |
| Stress datasets | 100,000 transactions, 10,000 assets, 1,000 goals |

**Pass when** measured results and any exceptions are documented. Keep synthetic correctness tests separate from device timings.

<a id="m410"></a>
## M4.10 — Upgrade testing, device QA and release

[Candidate evidence, device instructions and reference balances](M4-QA.md)

- [x] Reconcile mixed portfolios independently. Test exact arithmetic, interest, unit conversions, rounding, partial sales, negative net worth and loan schedules.
- [x] Exercise concurrent submissions, interrupted writes, process recreation, linked-record edits, archive and restore, stale references and overflow rollback.
- [x] Test fresh installation and in-place upgrades from v0.2.0 and v0.3.0 with matching keys. Compare every stored record and applicable preference before and after. Preserve prior schema snapshots.
- [x] Update the v0.3.0-specific CI upgrade probe and release conditions. Run JVM tests, lint, debug and optimized builds, API 26/30/35 checks and offline launches in both themes.
- [ ] Record Pixel 8 emulator and Samsung M14 results. Document unresolved issues and obtain release approval.
- [x] Update README, changelog, architecture, roadmap and QA notes.
- [ ] Merge, verify main, tag the verified commit, publish release notes and clean up the merged feature branch.

## Development workflow

Keep v0.3.0 as the baseline. Use one development branch, `feature/m4-wealth`, and one consolidated draft PR. Verify each segment before checking it off. Record decisions that affect accounting behavior in [Architecture](ARCHITECTURE.md).

Separate follow-ups include live market feeds, attachments, insurance, multi-currency accounting, Zakat assistance and automated reminders. Keep personal records and signing keys out of Git.

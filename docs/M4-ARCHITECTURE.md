# Milestone 4 financial contracts

**Wealth module reference.** These contracts were introduced in 0.4.0. See [current architecture](ARCHITECTURE.md) and the [schema 10 inventory](M6-DATA.md#room-inventory) for the full 1.0.0 model.

[Milestone plan](https://github.com/Shawkik-Islam-Joha/Finora/blob/v0.4.0/docs/MILESTONE-4.md) · [Existing ledger](ARCHITECTURE.md)

## Storage and migration

Room schema 2 adds tables to schema 1 via an explicit 1 → 2 auto-migration. No ledger columns, foreign keys or stored enum names change. No account is inferred to be a particular contract. Empty wealth tables are meaningful. Existing balances, history, IDs and archive status stay authoritative. Dashboard preferences remain in DataStore. Never fall back to destructive migration.

## Posting rules

| Event | Cash leg | Wealth effect |
| --- | --- | --- |
| Opening amount or historic position | None | Record the outstanding amount or position once |
| Allocate or release savings | None | Change the signed reservation for a goal and account |
| Fund and allocate | One transfer | Reserve the incoming amount on the destination |
| DPS installment or FDR placement | One transfer or an existing transfer link | Track paid principal against the deposit account |
| Asset purchase or sale | Principal out or in | Adjust units and remaining basis |
| Loan draw or principal payment | Principal in or out | Adjust the outstanding receivable or liability |
| Actual interest or fee | Income or expense | Exclude from principal |
| Estimate, schedule or price | None | No posting and no change to spendable funds |

The existing ledger owns cash. Use one stable submission ID per wealth event and a unique link for each posted transaction. Existing links do not reissue cash. A transaction may fund only one event. Multiple components may belong to that event. A linked transaction may receive a memo correction, but changes to its financial fields or deletion require the owning feature to reverse the event atomically. Foreign keys restrict parent deletion. Preserve history through archival.

M4.1 enables allocation and transfer-backed allocation as the first end-to-end write path. Later segments supply the remaining feature commands. M4.5 and M4.6 introduce separate metal and investment principal kinds. M4.7 adds separate loan principal kinds. Never encode principal as a fake expense or income.

## Precision and time

- Store BDT amounts as signed Long poisha. Aggregate using wide intermediates, reject unrepresentable final results and roll back the complete write. Reject input requiring fractional poisha.
- Use plain decimal text for quantities and annual percentage rates. Never use binary floating point for money or unit conversion. Use half-even rounding to the nearest poisha for final estimates and proportional cost basis. Assign all residual basis on the final disposal.
- Term estimates use a nominal annual percent and complete months. Compound only over whole compounding periods. Quoted and estimated proceeds stay outside posted income and net worth.
- Store contract and due dates as civil epoch days. Store events and valuations as UTC epoch milliseconds. Use the device zone for new posting dates and retain historic instants. Resolve valuation ties by stable ID, excluding prices after the reporting cutoff.
- Reconcile per account before combining. A locked deposit or reserved goal is already in cash funds. Include each loan once by ID. Distinguish missing valuations from zero. Exclude future interest and scheduled principal until paid.

## Integration points

- `wealth_events` identifies a submission. `wealth_links` gives each ledger transaction one owner and a role. A goal allocation records the signed change per event, goal and savings account. Contributions can reserve existing money, post a new transfer or link a matching existing transfer after checking its version.
- The deposit plan owns scheduled installments. A payment joins an event to one or more installments. Scheduled amounts do not enter account totals. Deposit accounts already contribute to the ledger.
- Holdings have quantity movements and timestamped prices per unit. The current position uses average acquisition cost, includes purchase fees and deducts selling fees from proceeds. A sold-out holding needs no price.
- A loan belongs to one counterparty. Its opening principal is the outstanding balance at onboarding or the amount advanced at origination. Repayments reduce principal only. The interest and fee fields remain separate.
- The current wealth summary reads one committed snapshot, then processes holdings and loan payments off the UI thread. Missing prices suppress both total assets and net worth while leaving the known components visible. A future valuation cannot fill a missing price.

## Verification

The CI upgrade probe uses disposable installations of the exact v0.2.0 and v0.3.0 releases. It compares every stored ledger field across replacement, verifies schema 7, changes one poisha and reopens the app. The v0.3.0 fixture additionally checks the dashboard order, hidden sections, reporting period and recent count. API 35 also launches the optimized upgrade in both themes.

Use isolated test data on development builds. Schema 7 has no downgrade path to v0.3.0. Do not install a development build over a personal ledger.

## M4.2 savings management

Open **Accounts → Manage savings** with an active Savings or Deposit account. All active Deposit accounts count as locked for this overview, including older DPS accounts without a contract. This classification does not impose a new contractual lock on legacy ledger transactions. The ordinary transfer editor supports dated movements with notes and balance previews.

- Regular and locked balances add up to the ledger savings total. Free funds sum each regular account’s positive balance after reservations. A negative account contributes no withdrawable funds. Releasing funds reduces a specific goal reservation without changing cash.
- The ledger snapshot includes goal balances in the same read transaction as accounts and history. Previews and committed writes both check reservation coverage.
- Current-month movement includes credits and debits crossing the active savings boundary in the device time zone. Internal transfers appear once in history and contribute zero to movement. Growth divides net movement by positive opening savings. New account opening amounts are excluded from movement.
- A recurring monthly net target and optional account metadata live in local savings preferences. The rate is informational. Account icons and colors use the existing account editor.
- The calculator starts with total savings and the optional target. It uses monthly compounding and end-of-month contributions over 1–1200 months, rounding once to poisha with half-even rounding. No estimate changes the ledger.

## M4.3 financial goals

Open **Accounts → Financial goals**. Choose an emergency fund, sinking fund or custom goal. A preferred savings account is optional. Contributions may use different active savings accounts. The 2 → 3 migration adds nullable goal metadata and a preferred account reference. Existing goals default to custom, active and normal priority. Archived flags and allocation events remain intact.

- Initial funding and goal creation share a transaction. A transfer creates one linked ledger posting. Allocating existing savings and releasing a reservation leave ledger balances unchanged.
- Reallocation moves a reservation between goals in the same account under one event. Withdrawal releases the reservation and transfers cash in the same transaction. The entire operation rolls back on failure.
- Paused and completed goals can release money. Completion requires reaching the target. Falling below the target reopens a completed goal. Release or move all remaining funds before archival. Restoration retains history.
- Suggested payments round up to whole poisha over remaining days, weeks or calendar months, counting a partial period once. A month-end deadline is clamped to the last valid day. Due and overdue goals show the full remaining gap. Goals without deadlines have no required payment schedule.
- The completion estimate divides remaining funds by the net daily pace since the first contribution day, excluding that initial day and including idle days. A nonpositive pace or insufficient history leaves the estimate unavailable. Projected shortfall is the remaining amount after extrapolating that pace to the deadline. Estimates never post cash.

## M4.4 DPS and fixed deposits

Open **Accounts → DPS and fixed deposits** with one active Deposit account per open contract and a separate active payment account. Schema 4 adds terms and an action history. Migration does not infer contracts from old balances or modify existing ledger entries.

- A DPS may start without funding. The first due date is the selected day on or after the start. Short months clamp to month end and later dates return to the original due day. A payment fills unpaid installments in date order, including partial and advance payments. An unpaid installment becomes overdue the next day and missed after one calendar month. Partial payments retain the partial label.
- Fund a new FDR in full. To reconcile old principal, explicitly select opening funds or link an existing transfer with the same accounts and amount. Imported amounts cannot reuse opening funds. Linked transfers retain their original dates and cannot be linked twice. A new transfer moves principal without counting as income or expense.
- Record interest as gross income on receipt and actual charges as expenses. Scheduled payments, renewal preferences, quotes and projections never post automatically. The payment frequency describes the contract. Review payouts against the bank statement.
- Estimates use the original full schedule. Simple interest uses actual days divided by 365, including leap days. FDR compounding uses the nominal annual rate over complete calendar periods plus simple interest for any stub. A gross quote overrides that calculation. Apply the signed adjustment, then subtract projected tax and fees. Estimates round half-even to a poisha. Early settlements may differ.
- To correct a payment, reverse it on the open contract and record the replacement. A reversal removes generated postings, preserves externally linked transfers, and keeps the reversed event in history. A failed reversal rolls back in full. Closed contracts retain their history.
- Settle some principal or close and return all outstanding principal to the payment account. Renewal carries the outstanding balance to a successor contract on the same deposit account without posting another transfer. Previews and ledger writes protect the principal held by open plans.

## M4.5 Gold and precious metals

Open **More → Gold and precious metals**. Each acquisition creates one independently identifiable lot. Schema 5 adds `metal_details` linked to holdings and shared, indexed `metal_prices` through Room auto-migration 4 → 5. Existing holdings without metal details keep their original valuation path. No earlier entry is reclassified.

### Weight and price

- Enter gross and stone weights in the same unit. Subtract stones before converting to grams. Preserve up to ten decimal input places and up to eighteen decimal places in gram movements.
- Finora uses the [Bangladesh jewelry convention](https://calculators.bd/gold-weight-converter/) of 1 bhori = 16 ana = 96 rati = 960 points = 11.664 g. These small units weigh 0.729 g, 0.1215 g and 0.01215 g respectively. One kilogram is 1,000 g. One [troy ounce](https://www.nist.gov/system/files/documents/2017/05/09/Precious-Metals-Conversion-Information-march2015.pdf) is 31.1034768 g.
- Purity is a decimal on a 24-part scale. Match normalized metal name and exact purity, then use the latest eligible quote across units. The quote already reflects purity. Multiply remaining grams by quoted poisha and divide by grams per quote unit. Two 22K bhori at ৳150,000 per 22K bhori are worth ৳300,000.
- The optional deduction belongs to the quote. Apply it before rounding the resale estimate half-even to poisha. Wealth uses resale value. The gross estimate is shown separately. Prices older than 30 local days remain visible with a stale warning. A missing price leaves wealth incomplete until the lot is closed or priced.
- Dates use local start of day as an instant. Advance by a millisecond to order successive same-day movements. Reject future and out-of-sequence disposals. A new quote can be backdated. Removing the latest price restores the prior quote across matching holdings.

### Cash and corrections

Opening balances and gifts establish basis without cash. A purchase debits purchase cost plus making and other costs once. A sale credits gross proceeds less selling fees once. The linked principal kinds `METAL_BUY` and `METAL_SALE` affect account balances, running history and savings movement. They are excluded from income, spending and transfer totals. Use the holding screen to correct them. No standalone entry or duplicate action can create these kinds.

A loss or damage entry writes off the affected net weight without proceeds. Each disposal uses proportional remaining basis rounded half-even, consuming any residual on the final disposal. Realized change equals net proceeds less disposed basis. Unrealized change compares remaining resale value to remaining basis.

Edit the name and notes directly. Correct financial details by reversing newest movements first and entering the replacement. Removing the initial entry removes the position from the list. Shared prices and consumed submission IDs remain. The repository checks the original record and commits the movement, ledger leg and link together. A failed cash or reservation check rolls the entire operation back.

## M4.6 Other assets and investments

Open **More → Assets and investments**. Choose property, vehicle, electronics, business asset, collectible, shares, mutual fund, bond or custom. Give each holding a name and unit label. Enter an ownership percentage above zero and at most 100. Keep positions with different ownership percentages separate.

### Quantities and valuation

- Enter the quantity of the underlying asset. A quarter interest in one property uses quantity 1 and ownership 25%. The personal cost, fees, actual sale proceeds and dividends already represent your share. Never multiply these amounts by ownership again.
- A manual total represents 100% of all units held on the valuation date. A unit price represents 100% of one unit. Divide the total by the quantity at valuation, then scale by current units and ownership. Keep the ratio exact through the final half-even rounding to poisha. A later quantity change retains that implied unit price until the next valuation.
- Straight-line and declining-balance valuations start with a full total on the selected date. Count complete calendar months from that date, clamping anniversaries to month end. Straight-line deducts the annual percentage of the starting value pro rata and stops at zero. Declining balance compounds annually and prorates the remaining complete months against the last anniversary value. At 20% annually, ৳100,000 falls to ৳60,000 or ৳64,000 respectively after two years.
- A zero quote is valid. An unpriced open holding leaves the wealth total incomplete. A fully disposed holding contributes zero and retains history. Live feeds and portfolio analytics are outside M4.6.

### Cash, basis and corrections

Opening and gift entries establish basis without moving cash. Purchases add personal cost and fees to pooled basis and debit the selected account once. Average cost is remaining basis divided by units. The displayed average is rounded to eight decimal places and is never used for disposal math.

A sale credits net proceeds. A write-off has no proceeds. Remove basis in proportion to units disposed, rounding half-even and assigning all remaining poisha on final disposal. Realized gain equals net proceeds less removed basis. Unrealized change equals the attributable current value less remaining basis. Dividends are posted once as income when received and shown separately. The principal kinds `ASSET_BUY` and `ASSET_SALE` affect balances and savings movements while remaining outside income, expenses and transfer turnover.

For example, buy ten shares for a personal total of ৳100 including fees. With 50% ownership and a whole-unit price of ৳30, selling four for personal net proceeds of ৳50 removes ৳40 of basis. The six remaining shares have ৳60 basis and ৳90 attributable value. Realized gain is ৳10 and unrealized change is ৳30. A ৳3 dividend adds ৳3 to cash and income.

Append entries in date order through today. Same-day entries use increasing millisecond timestamps. Edit the name or unit label directly. To correct financial inputs, reverse from the latest entry, review the cash impact and re-enter. Reversing the opening acquisition removes the position. Event IDs remain reserved against duplicate retries.

### Storage

Room auto-migration 5 → 6 adds `investment_entries` with restricted references to holdings and wealth events and an index by holding, day and event. Existing tables and stored enum names remain intact. Movement quantities, acquisition costs and fees remain in `asset_movements`. The new table stores ownership, method, civil day, notes, valuation or dividend amount and depreciation rate. Each generated cash posting has one wealth link. The shared wealth summary uses the investment projection once per holding and preserves the earlier metals and legacy valuation paths.

## M4.7 Debt, loans and personal lending

Open **More → Debt and loans**. Choose **Owed to me** for lending or **I owe** for borrowing. Each name groups records in both directions while preserving the two gross balances. Counterparties are labels for the underlying loans. Only the loans contribute to wealth.

- Choose **Existing balance** to record original and outstanding principal without moving cash. **Lend today** and **Borrow today** post the opening principal once. Loan principal changes an account and the corresponding obligation together. It is excluded from income, spending and transfer turnover.
- Interest collected is income. Interest paid and fees paid are expenses. Principal and each nonzero charge have their own linked Activity entry. A write-off requires a reason and reduces outstanding principal without a cash posting. Archive only settled obligations.
- Interest-free, flat and reducing schedules use equal principal, distributing leftover poisha to the earliest installments. Flat interest uses opening principal. Reducing interest uses each projected opening balance. Divide the nominal annual percentage by the number of periods per year and round each charge half-even. The lender schedule option accepts one date, principal, interest and fee per line. Dates must increase and principal must reconcile to the opening balance.
- Scheduled charges are estimates. No automatic payments post. Principal covers the oldest installments first. Record actual charges separately. An early settlement clears remaining projections.
- Edit the latest payment directly, including the account and split. A principal change converts an installment payment to a custom payment. To correct older entries, reverse in newest-first order. The database checks the original record and final account balances, including savings reservations. Failed changes roll back the entire operation. Submission IDs remain consumed after reversal.
- Room schema 7 adds terms, installment dates and receipts. Pre-existing loan balances and repayment rows are retained without inventing historical cash movements. Legacy rows without ownership metadata cannot be reversed through the new controls.

## M4.8 — Net worth and wealth dashboard

Insights reads one Room snapshot across the ledger, asset positions, dated prices and outstanding principal. Each month end and the selected date replay the same portfolio rules as the wealth summary. Today stops at the current instant. Earlier days end immediately before the next local midnight. Historical figures reconstruct the corrected ledger, including dated openings, rather than preserving deleted revisions. Account type and archive status reflect current metadata. Goal reservations, next unpaid installments, deposit maturities and the monthly savings target appear only in the live view.

Net worth includes all funds once, priced holdings and principal receivable, less principal payable. Gains and dividends describe performance and are never added again. Missing quotes suppress the total and identify the holdings. Prices are estimates. There is no network lookup or new database schema.

Home customization appends five optional sections hidden by default. Enabled cards share a single current snapshot without loading prior months. Home and Insights use the same amount visibility preference. The upgrade probe checks the old card order and opt-in defaults.

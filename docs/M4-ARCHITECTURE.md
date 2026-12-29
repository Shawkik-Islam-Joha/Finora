# Milestone 4 financial contracts

[Milestone plan](MILESTONE-4.md) · [Existing ledger](ARCHITECTURE.md)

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

M4.1 enables allocation and transfer-backed allocation as the first end-to-end write path. Later segments supply the remaining feature commands. Before posting loan or asset principal, extend ledger and report projections to recognize principal separately from ordinary income and expenses. Never encode principal as a fake expense or income.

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

The CI upgrade probe uses disposable installations of the exact v0.2.0 and v0.3.0 releases. It compares every stored ledger field across replacement, verifies schema 4, changes one poisha and reopens the app. The v0.3.0 fixture additionally checks the dashboard order, hidden sections, reporting period and recent count. API 35 also launches the optimized upgrade in both themes.

Use isolated test data on development builds. Schema 4 has no downgrade path to v0.3.0. Do not install a development build over a personal ledger.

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

# M4.1 financial contracts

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

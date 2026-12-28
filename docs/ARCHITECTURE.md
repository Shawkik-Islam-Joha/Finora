# Architecture

Finora starts with one Android application module and a small Compose UI layer. M1 uses saveable selection state for top-level navigation without introducing dependencies. Navigation Compose can be introduced when nested transaction flows require it.

M2 will introduce Room, repositories, ViewModels with StateFlow, and a small domain layer for ledger rules. DataStore is planned for nonfinancial preferences.

## Ledger invariants (planned)
- Store currency amounts as integer minor units, never floating point.
- A transfer is a single atomic operation between two accounts, and is neither income nor expense.
- Opening balances are not income. Derive account balances from opening balances and ledger entries.
- Savings are account balances or designated allocations, not additional earned money.
- Gold inventory is a separate asset (weight and units), not cash available to spend.
- Use BDT initially, and avoid aggregating different currencies without conversion design.

## Privacy
No account or backend is required. System automatic backup is disabled and backup/extraction rules exclude application data. Manual backup and restore must be designed and tested before storing important financial data. Do not include real financial data in source control or test fixtures.

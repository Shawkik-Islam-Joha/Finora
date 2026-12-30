# Finora roadmap

| Milestone | Scope | Target |
| --- | --- | --- |
| M1 | Compose foundation, theme, navigation, documentation, CI | 0.1.0 |
| M2 | Local transaction ledger, accounts, categories, transfers, balances | 0.2.0 |
| M3 | [Smart dashboard, transaction management, history, search, projections and accessibility](M3-QA.md) | 0.3.0 |
| M4 | [Savings, goals, deposits, assets, debt and net worth](MILESTONE-4.md) · [Upgrade and release checks](M4-QA.md) | 0.4.0 |
| M5 | [Budgets, analytics and reports](MILESTONE-5.md) | 0.5.0 |
| M6 | Reminders, privacy lock, user-controlled backup/restore and import/export; app icon design and Android adaptive launcher icon integration (foreground/background layers, monochrome icon for Android 13+ themed icons, and 512×512 Play Store asset if needed) | 0.9.0 |
| M7 | Quality assurance, accessibility, migration and release validation, including launcher icon rendering verification (adaptive clipping across launcher masks, light/dark and themed icons, and high-DPI displays) | 1.0.0 |

## M1 acceptance criteria
- App starts on API 26+; verify on a supported emulator and real device.
- Five top-level destinations are reachable and survive activity recreation.
- Dynamic colors on API 31+, cohesive light/dark fallback.
- No fictional financial records or misleading totals.
- No mandatory network dependency or automatic system backup of app records.
- Build, lint and tests pass before merge.

Dates and features may change as development progresses.

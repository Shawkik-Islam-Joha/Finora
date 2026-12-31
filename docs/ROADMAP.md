# Finora roadmap

| Milestone | Scope | Target |
| --- | --- | --- |
| M1 | Compose foundation, theme, navigation, documentation, CI | 0.1.0 |
| M2 | Local transaction ledger, accounts, categories, transfers, balances | 0.2.0 |
| M3 | [Smart dashboard, transaction management, history, search, projections and accessibility](M3-QA.md) | 0.3.0 |
| M4 | Savings, goals, deposits, assets, debt and net worth · [Upgrade and release checks](M4-QA.md) | 0.4.0 |
| M5 | [Budgets, analytics, in-app reports, More redesign and one-tap Quick Add](MILESTONE-5.md) | 0.5.0 |
| M6 | [Milestone checklist](MILESTONE-6.md) · Reminders, privacy lock, [encrypted ZIP backup and restore](M6-DATA.md#encrypted-zip-backup-v1) with JSON settings and financial records, a readable transaction CSV, separate CSV import/export, [Settings and themes](M6-DATA.md#settings-and-themes) with System, Light and Dark modes, Dynamic color, presets and an RGB picker, full-width filters and dates, app icon design and Android adaptive launcher icon integration (foreground/background layers, monochrome icon for Android 13+ themed icons, and 512×512 Play Store asset if needed) | 0.9.0 |
| M7 | Quality assurance, accessibility, migration and release validation, including launcher icon rendering verification (adaptive clipping across launcher masks, light/dark and themed icons, and high-DPI displays) | 1.0.0 |

## Current focus

M1–M5 are released. [Milestone 6](MILESTONE-6.md) is underway for v0.9.0. M6.1–M6.7 are complete on the development branch. Finora supports encrypted ZIP backup and restore, optional app lock, [filtered CSV export](M6-DATA.md#standalone-csv-export), [CSV import](M6-DATA.md#csv-import) and [local reminder rules](M6-DATA.md#local-reminder-rules). M6.8 adds [opt-in private notifications and lock-gated navigation](M6-DATA.md#reminder-notifications). Emulator checks passed. Samsung M14 verification is pending. M6.9 is complete with [adaptive icons, themed artwork and the Play asset](../branding/README.md). Before M6.10, More brings together appearance, Home, notifications and lock controls in Settings. M6.10 covers integration, device QA and the v0.9.0 release. See the [v0.5.0 upgrade and QA guide](M5-QA.md) for the baseline.

## Scope exclusions

No PDF generation, printing or PDF export of transactions, statements or Insights. In-app reports, CSV portability and user-controlled backups remain in scope.

Completed milestone plans are retained in Git history; architecture and QA references remain available.

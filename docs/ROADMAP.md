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

[Milestone 6](MILESTONE-6.md) delivers the [v0.9.0 source release](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.9.0). See [upgrade, recovery and test results](M6-QA.md) before updating. Samsung M14 and live TalkBack checks remain open. M7 covers final validation for v1.0.0, including launcher rendering.

## Before M7

- Fit centered filter labels to the available width and move Advanced analytics breakdowns into a single selector.
- Add the Finora mark and About to More. Move App lock, ZIP backup and restore, and CSV tools into searchable Settings.
- Preview palettes in Appearance, offer pure black dark mode and let Base currency show the taka sign or BDT code without changing ledger values.

## Scope exclusions

No PDF generation, printing or PDF export of transactions, statements or Insights. In-app reports, CSV portability and user-controlled backups remain in scope.

Completed milestone plans are retained in Git history; architecture and QA references remain available.

# Finora roadmap

| Milestone | Scope | Target |
| --- | --- | --- |
| M1 | Compose foundation, theme, navigation, documentation, CI | 0.1.0 |
| M2 | Local transaction ledger, accounts, categories, transfers, balances | 0.2.0 |
| M3 | [Smart dashboard, transaction management, history, search, projections and accessibility](M3-QA.md) | 0.3.0 |
| M4 | Savings, goals, deposits, assets, debt and net worth · [Upgrade and release checks](M4-QA.md) | 0.4.0 |
| M5 | [Budgets, analytics, in-app reports, More redesign and one-tap Quick Add](MILESTONE-5.md) | 0.5.0 |
| M6 | [Milestone checklist](MILESTONE-6.md) · Reminders, privacy lock, [encrypted ZIP backup and restore](M6-DATA.md#encrypted-zip-backup-v1) with JSON settings and financial records, a readable transaction CSV, separate CSV import/export, [Settings and themes](M6-DATA.md#settings-and-themes) with System, Light and Dark modes, Dynamic color, presets and an RGB picker, full-width filters and dates, app icon design and Android adaptive launcher icon integration (foreground/background layers, monochrome icon for Android 13+ themed icons, and 512×512 Play Store asset if needed) | 0.9.0 |
| M7 | [Milestone checklist](MILESTONE-7.md) · Quality assurance, accessibility, migration and release validation, including launcher icon rendering verification (adaptive clipping across launcher masks, light/dark and themed icons, and high-DPI displays) | 1.0.0 |

## Current focus

[Milestone 7](MILESTONE-7.md) targets v1.0.0. [M7.1 release criteria and QA setup](M7-QA.md) are complete. Distribution includes source and a production-signed APK. [M7.2 financial reconciliation](M7-QA.md#m72-financial-reconciliation) passed. [M7.3 clean installs and in-place upgrades](M7-QA.md#m73-install-and-upgrade-results) passed on emulators. [M7.4 backup, restore and CSV recovery](M7-QA.md#m74-backup-restore-and-csv-recovery) passed automated checks. [M7.5 app lock and privacy](M7-QA.md#m75-app-lock-and-privacy) passed automated checks. [M7.6 reminder reliability and navigation](M7-QA.md#m76-reminder-reliability-and-navigation) passed automated checks. [M7.7 interface, accessibility and appearance](M7-QA.md#m77-interface-accessibility-and-appearance) passed automated checks. Samsung M14 backup and recovery passed on debug builds. M14 reminder checks passed. Remaining biometric, privacy and live TalkBack checks remain open. [M7.8 launcher icon and Android presentation](M7-QA.md#m78-launcher-icon-and-android-presentation) passed on emulators. Samsung One UI remains unverified. [M7.9 candidate 1.0.0 (7)](M7-QA.md#m79-performance-and-release-candidate) passed emulator checks. Publication remains blocked by production signing and physical verification. The [v0.9.0 source release](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.9.0) is the upgrade baseline. [PR #7](https://github.com/Shawkik-Islam-Joha/Finora/pull/7) added the analytics, Settings, Appearance and BDT display refinements on main.

[Samsung M14 and live TalkBack checks](M6-QA.md#pending-physical-checks) remain open. M7 carries these forward alongside financial reconciliation, upgrade and recovery testing, performance checks and final launcher verification.

## Scope exclusions

No PDF generation, printing or PDF export of transactions, statements or Insights. In-app reports, CSV portability and user-controlled backups remain in scope.

Completed milestone plans are retained in Git history; architecture and QA references remain available.

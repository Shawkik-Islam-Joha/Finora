# Finora roadmap

**Milestone 7 complete** · [Finora v1.0.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0) shipped on 2 January 2027 for Android 8.0 and newer. This is the first stable release with a production-signed APK.

[Download the APK](https://github.com/Shawkik-Islam-Joha/Finora/releases/download/v1.0.0/Finora-1.0.0.apk) · [Upgrade and recovery](RELEASE-1.0.0.md) · [Release verification](M7-QA.md#published-release) · [Changelog](../CHANGELOG.md)

## Completed milestones

| Milestone | Version | Delivered |
| --- | --- | --- |
| M1 | 0.1.0 | Compose foundation, five tabs, theme and continuous integration |
| M2 | 0.2.0 | [Local ledger](M2-QA.md), accounts, categories, transfers and balances |
| M3 | 0.3.0 | [Home dashboard](M3-QA.md), transaction entry, search, filters and accessibility |
| M4 | 0.4.0 | [Wealth tracking](M4-QA.md), savings, deposits, goals, investments and debt |
| M5 | 0.5.0 | [Budgets and analytics](M5-QA.md), interactive charts, in-app reports and Quick Add |
| M6 | 0.9.0 | [Encrypted ZIP backup and restore](M6-DATA.md#encrypted-zip-backup-v1), CSV portability, app lock, local reminders, [appearance settings](M6-DATA.md#settings-and-themes) and [adaptive launcher artwork](../branding/README.md) |
| M7 | [1.0.0](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0) | [All 39 checks](MILESTONE-7.md), including reconciliation, migrations, recovery, privacy, accessibility, launcher masks and themed icons, performance, signing and publication |

## Milestone 8 · 1.1.0 · In progress

[Implementation and release checklist](MILESTONE-8.md) · Target version code 8 · Release date pending

| Step | Scope |
| --- | --- |
| M8.1 | Responsive forms and dropdowns |
| M8.2 | In-app PIN keypad |
| M8.3 | Scheduled encrypted backups with two-copy retention |
| M8.4 | Bulk CSV and JSON transaction import |
| M8.5 | Transparent artwork and launcher compatibility |
| M8.6 | About and release information |
| M8.7 | In-app GitHub release checks and Android installation |
| M8.8 | Upgrade tests, device QA and signed release |

Financial features will continue working offline. Version 1.0.0 has no internet permission. The 1.1.0 branch contacts GitHub for updates weekly by default and on request. Users can change the frequency or disable automatic checks. Signed upgrade testing remains open. Users will install 1.1.0 manually once to get the updater.

[Report a bug or propose a feature](https://github.com/Shawkik-Islam-Joha/Finora/issues) without sharing personal records, credentials or backup files.

Finora stays offline-first. The current scope excludes cloud sync, automatic financial posting, exchange-rate conversion, printing and PDF export.

## Historical plans

The [M5 checklist](https://github.com/Shawkik-Islam-Joha/Finora/blob/v1.0.0/docs/MILESTONE-5.md) and [M6 checklist](https://github.com/Shawkik-Islam-Joha/Finora/blob/v1.0.0/docs/MILESTONE-6.md) are preserved at the release tag. Version-specific QA records remain in this directory for regression testing.

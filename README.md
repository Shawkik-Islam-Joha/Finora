<p align="center">
  <img src="branding/finora-play-512.png" alt="Finora wallet with a rising graph" width="108" height="108">
</p>

<h1 align="center">Finora</h1>

<p align="center">
  Track spending, savings and net worth on Android, even in airplane mode.
</p>

<p align="center">
  <a href="https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml"><img src="https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml/badge.svg?branch=main" alt="Android CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-28765B" alt="Android 8.0 or newer">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-405577" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/Shawkik-Islam-Joha/Finora/releases/download/v1.0.0/Finora-1.0.0.apk"><strong>Download v1.0.0 APK</strong></a> ·
  <a href="https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0">Release notes</a> ·
  <a href="docs/RELEASE-1.0.0.md">Install and upgrade</a> ·
  <a href="CHANGELOG.md">What's new</a> ·
  <a href="docs/ROADMAP.md">Roadmap</a>
</p>

Finora keeps your ledger on your device. You can record a purchase in one tap, see how much of a budget remains, and trace a report total back to the transactions behind it. No sign-in is required. The published 1.0.0 app has no internet permission. The 1.1.0 branch adds [weekly GitHub update checks](docs/UPDATES.md). Ledger features still work offline.

## Install on Android

1. Download [Finora-1.0.0.apk](https://github.com/Shawkik-Islam-Joha/Finora/releases/download/v1.0.0/Finora-1.0.0.apk) from the [first stable release](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0). The ZIP and tar.gz source archives are for developers.
2. Compare the download with the [published SHA-256 and signing certificate](docs/RELEASE-1.0.0.md#verify-the-download).
3. Open the APK on Android 8.0 or newer. If Android asks, allow installation from the app you used to open it. You can revoke that permission afterward.

**Upgrading from a self-built copy?** Android requires compatible signing keys for an in-place update. Uninstalling erases local data. Before switching builds, verify an encrypted backup on a separate installation and follow the [recovery guide](docs/RELEASE-1.0.0.md#upgrade-and-recovery).

## Your first week with Finora

| Goal | Where to start |
| --- | --- |
| Set your opening balances | In **Accounts**, add cash, bank accounts and mobile wallets. Record transfers between them to keep income and expenses accurate. |
| Record daily spending | Use **Activity** to add, search and filter entries. Finora accepts Bangla and Latin digits. Save frequent entries in **More → Quick Add**. |
| Stay within a budget | Set monthly and category limits in **More → Monthly budgets**. Explore spending by week, month or custom range in **Insights**. |
| Track long-term progress | Open **More** for savings goals, recurring and fixed deposits (DPS and FDR), loans, investments and precious metals. |
| Review a period | In **More → Your money**, open **Financial reports** for statements or **Advanced analytics** to compare periods and inspect individual entries. |
| Remember a payment | Set a local alert in **More → Reminders**. Snooze it for 15 minutes or dismiss it. Alerts never post transactions automatically. |

In **More → Settings**, customize the Home dashboard, choose date and clock formats, and preview Material You palettes or a custom RGB color. The base currency setting changes the label across your ledger. It does not convert existing amounts.

## Privacy and recovery

- **Control updates in 1.1.0.** Open **More → About → Check for updates** or **Settings → App updates**. Background checks run weekly by default. You can change the frequency or turn them off. Downloads and installation each require confirmation. See [update privacy and recovery](docs/UPDATES.md).

- **Back up the whole ledger.** In **More → Settings → Backup**, save an encrypted ZIP outside the app. It contains JSON records, portable settings and a readable transaction CSV. Keep a separate copy and store the passphrase safely. Finora cannot recover it.
- **Restore carefully.** Preview the totals and save a safety copy first. Confirming a restore replaces your current records. Use the full ZIP to preserve linked data.
- **Share CSV files deliberately.** Standalone CSV files and extracted backups are readable. A storage provider you select may sync them. [CSV import](docs/M6-DATA.md#csv-import) previews duplicates and balance changes before saving.
- **Protect app access.** Enable a six-digit PIN and optional biometrics in **App lock**. The lock protects the interface. It does not encrypt the local database.

## Build from source

Finora uses Kotlin, Jetpack Compose, Material 3, Room and DataStore. Use JDK 25, Android SDK Platform 37 and the included Gradle wrapper. Open the repository in Android Studio or run the commands below from its root.

**Windows PowerShell**

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

**Linux and macOS**

```bash
bash gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Run `:app:connectedDebugAndroidTest` with the same wrapper on a disposable emulator. Use synthetic data and keep financial records, backups and signing keys out of Git.

## Android CI

- Pull requests run a debug app and test APK build, unit tests, lint, Room schema checks, data inventory and privacy checks. A newer code push cancels the previous quick job for that PR.
- Markdown and changes under `docs/` alone skip builds. A documentation-only push to a PR that also contains code may show a small change-detection job. Check the last code run before merging.
- Before merging a milestone, open [Android CI](https://github.com/Shawkik-Islam-Joha/Finora/actions/workflows/android-ci.yml), select **Run workflow**, choose the milestone branch and run the full suite. Verify all seven emulator, installation and performance jobs pass for the intended revision.
- Code pushes to `main` run the full suite automatically. Manual runs also run the full suite regardless of paths.

## Project documentation

[Architecture](docs/ARCHITECTURE.md) · [Backup format](docs/M6-DATA.md#encrypted-zip-backup-v1) · [Test results](docs/M7-QA.md) · [Completed milestones](docs/ROADMAP.md) · [Brand assets](branding/README.md)

Maintained by Shawkik Islam Joha and distributed under the [MIT License](LICENSE).

# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**Status:** v0.2.0-dev · Create, edit, archive and restore accounts in **Accounts**. Manage income and expense categories under **More → Categories**. Choose **Add transaction** on Home or Activity to record income, expenses and transfers in BDT. Home shows live balances, all-time cash flow and the last three entries. Activity shows the full read-only history. Use test data until backup and restore are available.

## Planned capabilities
- Transaction editing, deletion, search and filters
- Savings goals, DPS and gold reserve tracking
- Spending insights, budgets and recurring transactions
- User-controlled backups and import/export

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows: `gradlew.bat assembleDebug testDebugUnitTest`

Linux/macOS: `bash gradlew assembleDebug testDebugUnitTest`

With an emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

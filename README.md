# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**Status:** v0.2.0-dev · The financial engine calculates balances and validates proposed entries using local Room data. The screens still show empty states. Transaction entry and manual backups are planned.

## Planned capabilities
- Income, expenses, accounts and transfers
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

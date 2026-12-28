# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**Status:** Early development · v0.1.0 foundation. Financial tracking and manual backups are not implemented yet. Do not use this build as your only record of important financial information.

## Planned capabilities
- Income, expenses, accounts and transfers
- Savings goals, DPS and gold reserve tracking
- Spending insights, budgets and recurring transactions
- User-controlled backups and import/export

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows: `gradlew.bat assembleDebug testDebugUnitTest`

Linux/macOS: `bash gradlew assembleDebug testDebugUnitTest`

See [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

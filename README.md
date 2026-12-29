# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**v0.3.0 · Smart dashboard and transaction management**

1. Add accounts and opening balances in **Accounts**. Tap an account for its running balance and history.
2. Use **Home** to record income, expenses and transfers. Enter Bangla or Latin digits and check projected balances before saving.
3. Find entries in **Activity** by note, account, category or amount. Open one to edit, duplicate or delete it. Undo is available briefly after deletion.
4. Choose a reporting period, reorder Home sections or hide dashboard amounts. Hiding amounts applies only to Home. Balances always include all dates.
5. Manage categories and review their history in **More → Categories**.

**Use sample data only.** Finora stores records locally. Automatic backup is disabled, and manual backup and restore are still pending. Uninstalling the app or clearing its storage can permanently erase records.

## Planned capabilities
- Savings goals, DPS and gold reserve tracking
- Spending insights, budgets and recurring transactions
- User-controlled backups and import/export

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows PowerShell uses `.\gradlew.bat assembleDebug testDebugUnitTest`

Linux and macOS use `bash gradlew assembleDebug testDebugUnitTest`

With a disposable emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See the [0.3.0 upgrade and device checklist](docs/M3-QA.md), [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**v0.2.0 · Offline ledger**

1. Add a cash, bank, wallet, savings, deposit or other account in **Accounts**. Enter its opening balance and date.
2. Customize income and expense categories in **More → Categories**.
3. Choose **Add transaction** on Home or Activity. Enter a positive BDT amount using Bengali or Latin digits. Use Transfer to move money between your own accounts, including savings.
4. Check available funds, savings, total funds and all-time cash flow on Home. Activity shows the complete read-only history.

**Use sample data only.** Finora stores records locally. Automatic backup is disabled, and manual backup and restore are still pending. Uninstalling the app or clearing its storage can permanently erase records.

## Planned capabilities
- Transaction editing, deletion, search and filters
- Savings goals, DPS and gold reserve tracking
- Spending insights, budgets and recurring transactions
- User-controlled backups and import/export

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows PowerShell uses `.\gradlew.bat assembleDebug testDebugUnitTest`

Linux and macOS use `bash gradlew assembleDebug testDebugUnitTest`

With an emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See the [0.2.0 QA checklist](docs/M2-QA.md), [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

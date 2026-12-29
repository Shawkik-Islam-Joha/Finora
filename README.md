# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**v0.4.0 · Savings goals, DPS and net worth**

Start with **Accounts → Financial goals** to set a savings target. Reserve money you already have or fund it with a transfer. Under **DPS and fixed deposits**, track installments, principal, interest and maturities. A scheduled payment changes your balance only when you record it.

1. Add accounts and opening balances in **Accounts**. Tap an account for its running balance and history.
2. Use **Home** to record income, expenses and transfers. Enter Bangla or Latin digits and check projected balances before saving.
3. Find entries in **Activity** by note, account, category or amount. Open one to edit, duplicate or delete it. Undo is available briefly after deletion.
4. Choose a reporting period, reorder Home sections or hide dashboard amounts. The visibility setting covers Home and Insights. Other screens still show records.
5. Open **More** to manage categories, precious metals, other assets, investments, money lent, borrowing and loan repayments.
6. Use **Insights** to check current and historical net worth. Add missing prices to complete the estimate. Enable the five optional wealth cards in Home customization.

**Upgrading from v0.2.0 or v0.3.0?** Update in place with the same signing key. Room migrates the ledger to schema 7. Existing savings and deposit accounts retain their balances. Add contract details yourself and link prior payments where applicable to avoid duplicating transfers. There is no supported downgrade.

**Use sample data only.** Finora stores records locally. Automatic backup is disabled, and manual backup and restore are still pending. Uninstalling the app or clearing its storage can permanently erase records.

## Planned capabilities
- Spending insights, budgets and recurring transactions
- User-controlled backups and import/export

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows PowerShell uses `.\gradlew.bat assembleDebug testDebugUnitTest`

Linux and macOS use `bash gradlew assembleDebug testDebugUnitTest`

With a disposable emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See the [0.4.0 upgrade and device checklist](docs/M4-QA.md), [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**[v0.5.0 · Budgets, reports and Quick Add](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v0.5.0)**

1. Start in **Accounts** with an opening balance. Use **Home** to enter income, expenses and transfers in Bangla or Latin digits.
2. Open **More → Monthly budgets** to set a fixed or income-based limit, category warnings, a cycle start day and rollover. A repeating budget never posts a transaction.
3. Save frequent entries in **More → Quick Add**. Check the amount and accounts, then tap **Record** once. Undo is available briefly.
4. Search and filter **Activity**. To delete an entry, tap Delete and hold the confirmation button for one second. Release early to cancel.
5. In **Insights**, choose a week, month or custom range, explore charts and review financial health. Open **Reports** for annual statements, comparisons and transaction breakdowns. Reports stay in the app.
6. Customize **Home** to add planning cards. Hiding amounts covers Home and Insights. Other screens still show records.
7. Open **More** for Savings, DPS & FDR, Goals, categories, debt, investments and precious metals.

**Upgrading from v0.2.0–v0.4.0?** Keep the same package and signing key and update in place. Room migrates the database to schema 10. This is a source release for Android 8.0 and newer. No production-signed APK is included.

**Use sample data only.** Records stay on this device unless you export them. Automatic backup is disabled. The development build supports **More → Your data → Backup** for a passphrase-protected AES ZIP with full JSON data and a transaction CSV. Use an AES-compatible ZIP reader to view the files. Keep the passphrase separately. Extracted files are unencrypted. Use **More → Your data → Restore** to verify and preview a Finora ZIP. Make a safety backup first. Holding to replace switches all records and portable settings together. Downgrades remain unsupported. Clearing storage or uninstalling can permanently erase records.

In the development build, open **More → Settings → Theme** to preview a display mode and palette, then tap **Save theme**. Choose Dynamic, a preset or your own RGB color. [Settings](docs/M6-DATA.md#settings-and-themes) also includes Home layout, notification preferences and app lock.

**More → Your data → Export CSV** in the development build exports all transactions or filters by date and account. Check the row count and choose a new file. The [CSV](docs/M6-DATA.md#standalone-csv-export) is readable without a password and cannot restore the app.

Use **More → Reminders** in the development build to [preview upcoming payments and deadlines](docs/M6-DATA.md#local-reminder-rules). Reminders never move money. Turn on [private notifications](docs/M6-DATA.md#reminder-notifications) here to receive offline alerts. Battery restrictions can delay delivery.

Use **More → Your data → Import CSV** to [review Finora CSV rows](docs/M6-DATA.md#csv-import) and their effect on balances before saving. Matching IDs are skipped when unchanged. Different IDs can represent legitimate repeat purchases, so review similar entries. Linked transactions require encrypted restore.

## App lock in the development build

Open **More → Privacy → App lock** to choose a six-digit PIN and optionally use strong biometrics. App lock starts off. When enabled, it protects access to Finora and hides its Recents preview. Home and Insights amount masking stays independent. The local database retains its existing storage format.

**Before enabling the lock**, save an encrypted backup and keep its passphrase separately. The current PIN is required to change or disable protection. If you forget it and biometrics still work, unlock and make a new backup. There is no PIN reset. Clearing app storage permanently erases local data. Only records in an accessible backup can be restored.

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows PowerShell uses `.\gradlew.bat assembleDebug testDebugUnitTest`

Linux and macOS use `bash gradlew assembleDebug testDebugUnitTest`

With a disposable emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See the [0.5.0 upgrade and device checklist](docs/M5-QA.md), [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

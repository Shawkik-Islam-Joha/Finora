# Finora

An offline-first personal finance manager for Android, built with Kotlin, Jetpack Compose and Material You.

**[Finora releases](https://github.com/Shawkik-Islam-Joha/Finora/releases)** · [1.0.0 installation, recovery and privacy](docs/RELEASE-1.0.0.md) · [Changelog](CHANGELOG.md)

## Get started

1. Create an account with its opening balance in **Accounts**. Record income, expenses and transfers in Bangla or Latin digits. Archive accounts to retain their history. Only unused accounts can be deleted.
2. Drag sections in **More → Settings → Customize Home**. **More → Quick Add** saves frequent transactions for one-tap entry. Search and filter records in **Activity**. Hold for one second to confirm deletion.
3. Open **More** for budgets, savings, DPS and FDR, goals, loans, investments and metals. **More → Your money** includes Financial reports and Advanced analytics. **Insights** shows charts and financial health.
4. In **More → Settings**, choose date and time formats in **Appearance**, choose a currency and its symbol or code in **Base currency**, customize Home or manage protection and alerts. Currency labels apply to the whole ledger without exchange-rate conversion. CSV retains its original amount_bdt field and numeric values. Palettes include Dynamic, Forest, Mocha, Teal, Turquoise, Monochrome and custom RGB.
5. Use **More → Reminders** for payments and linked deadlines. Private alerts are optional. Battery restrictions can delay delivery. Reminders never post transactions.

## Protect your records

**Back up before changing devices or enabling app lock.** In **More → Settings → Your data → Backup**, choose a new file and keep the passphrase separately. The [encrypted ZIP](docs/M6-DATA.md#encrypted-zip-backup-v1) includes records and portable settings in JSON and a readable transaction CSV. Automatic backup is off. An extracted file or standalone CSV is unencrypted.

**Restore replaces the current dataset.** Check the preview and make a separate safety backup first. For individual transactions use [CSV import](docs/M6-DATA.md#csv-import). Review proposed balances, skipped IDs, similar purchases and rejected rows before confirming. Linked records require the full ZIP.

**App lock** uses a six-digit PIN and optional strong biometrics. It protects access to the interface. The local database retains its existing storage format. Neither the PIN nor the backup passphrase can be reset. If biometrics still work after forgetting the PIN, unlock and make a backup immediately.

Finora 1.0.0 targets Android 8.0+ and provides source and a signed APK. Verify the [APK and certificate fingerprints](docs/RELEASE-1.0.0.md#verify-the-download). Builds signed with different keys require a verified backup before switching. Uninstalling deletes local data.

## Develop
Open the repository in Android Studio, sync Gradle, and run the `app` configuration on an emulator or device (Android 8.0+). Use the checked-in Gradle wrapper and the SDK/JDK specified by the project.

Windows PowerShell uses `.\gradlew.bat assembleDebug testDebugUnitTest`

Linux and macOS use `bash gradlew assembleDebug testDebugUnitTest`

With a disposable emulator running, use `./gradlew :app:connectedDebugAndroidTest` to check database integrity and navigation. In PowerShell use `.\gradlew.bat :app:connectedDebugAndroidTest`.

See the [1.0.0 QA record](docs/M7-QA.md), [ROADMAP](docs/ROADMAP.md) and [ARCHITECTURE](docs/ARCHITECTURE.md).

Never commit personal financial data, backup files or signing keys. Use synthetic test fixtures only.

Maintained by Shawkik Islam Joha.

## License

[MIT](LICENSE) © 2026 Shawkik Islam Joha

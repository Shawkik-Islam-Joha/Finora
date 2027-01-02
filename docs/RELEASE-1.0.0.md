# Finora 1.0.0

**Stable release · 2 January 2027** · [Signed APK](https://github.com/Shawkik-Islam-Joha/Finora/releases/download/v1.0.0/Finora-1.0.0.apk) · [Source and release notes](https://github.com/Shawkik-Islam-Joha/Finora/releases/tag/v1.0.0) · [Verification record](M7-QA.md#published-release)

Finora 1.0.0 brings a signed Android installer, more control over date and time display, and fixes for backup and CSV file selection.

## What's changed

- Find Financial reports and Advanced analytics under **More → Your money**. Customize Home in Settings.
- Choose date order and a system, 12-hour or 24-hour clock in **Settings → Appearance**. Display changes preserve stored amounts and reminder schedules.
- Open a payment alert to snooze it for 15 minutes. Alerts can arrive late under battery restrictions.
- Save encrypted ZIP backups without the file picker crash. Select CSV exports even when a storage provider labels them differently. Check the preview before importing.
- Review large ledgers with faster deposit loading and improved chart accessibility.

## Install or upgrade

Android 8.0 or later. Download **Finora-1.0.0.apk** to install. The ZIP and tar.gz source archives are for developers.

**Back up before switching builds.** Previous source builds may use a different signing key. Android will refuse an in-place update if the signing identities differ. Keep the old installation until you have verified your encrypted backup and stored it outside the app. Uninstalling deletes local records. Follow the [upgrade and recovery guide](#upgrade-and-recovery).

Finora works offline. Keep backup passphrases separate. CSV files are unencrypted. A user-selected storage provider may sync exported files.

## Verify the download

Calculate the SHA-256 of the downloaded APK with `Get-FileHash .\Finora-1.0.0.apk -Algorithm SHA256` in PowerShell or `sha256sum Finora-1.0.0.apk` on Linux. With Android SDK Build Tools, run `apksigner verify --verbose --print-certs Finora-1.0.0.apk`. Compare the APK hash and signer certificate digest separately. Stop if verification fails or either value differs.

- APK SHA-256 `5ED342A6602479C25D7BDB2405F6576DD8FA5E71491F2B162AD985D210467D68`
- Signing certificate SHA-256 `0D9515F6E72789DCA8028763EDF5577E80A806A0CB1FC4EE84EFDD75D4A16C6F`
- Package `com.shawkikjoha.finora`, version code 7, target API 37. Android Build Tools 36.0.0 verified one RSA-4096 signer with APK signature schemes v2 and v3.

## Upgrade and recovery

1. Save a new encrypted ZIP in **More → Settings → Backup**. Copy it off the device. Open Restore and verify the passphrase, date and totals without confirming. Test recovery on a separate disposable installation before removing the only working copy.
2. Try installing the verified APK over your existing version without clearing storage. If Android reports a signing conflict, keep the working installation until step 1 is complete. Only then remove the old build and install the signed APK. Avoid downgrading.
3. On a fresh install, open **More → Settings → Restore** and choose the verified ZIP. Review all totals. If the destination already has records, create a separate safety ZIP. Hold to confirm replacement. Releasing early cancels. To recover, repeat with the safety ZIP.
4. Reopen offline and check balances, transactions and appearance. Configure PIN, fingerprint access and notification permission again. Verify reminder delivery. Avoid importing the same CSV over restored records. CSV cannot reconstruct all linked data.

## Privacy

Finora requests no internet permission. App lock limits access to the interface and protects screenshots while enabled. It does not encrypt the local database. Automatic Android backup is excluded. Manual backups contain JSON and a readable CSV inside the encrypted ZIP. Extracted files and standalone CSV exports need separate protection. Notifications omit amounts and names. Opening external links or saving to a cloud-backed provider can transfer data outside Finora.

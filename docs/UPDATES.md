# Updating Finora

## First upgrade

Version 1.0.0 has no updater. Verify an encrypted backup before upgrading. When 1.1.0 is published, install the signed APK from [Finora releases](https://github.com/Shawkik-Islam-Joha/Finora/releases) over the existing production installation. Uninstalling erases local data.

## Later releases

Open **More → About → Check for updates**. Review the version, publication date, notes and size. Tap **Download APK**. After verification, tap **Install**. If Android asks, allow installation from Finora, return, then tap **Install** again. Confirm in the system installer. You can revoke source access afterward.

Use **More → Settings → App updates** to change these defaults.

- Automatic checks are on by default and run weekly. Choose daily or every 30 days, or turn automatic checks off. Manual checks remain available. Android can defer jobs when offline or under battery restrictions.
- Downloads require Wi-Fi by default. Release checks may use mobile data. There are no unattended downloads or installs.
- Enable prereleases to include preview builds.
- Notifications are on when Android permits them. Skip suppresses alerts for one version. Manual checks still show skipped releases. Remind me tomorrow schedules a local notification without another network request.
- The last successful check, alert choices and schedule stay on the device outside financial backups.

If a transfer stops, retry with a working connection and enough storage. If verification fails, keep the existing app and check the official release record. Never uninstall to bypass a signer mismatch. A debug installation cannot accept production updates.

## Privacy and permissions

Finora uses INTERNET to request public release metadata from api.github.com and approved downloads from github.com and release-assets.githubusercontent.com. These services receive normal connection information including the IP address, a fixed updater user agent and the requested release path. No ledger, settings, backup, device identifier, account name or transaction is included in update requests. External links open in your browser.

ACCESS_NETWORK_STATE lets Finora check connectivity and bind downloads to the selected network. REQUEST_INSTALL_PACKAGES allows a user-confirmed handoff to Android. Finora grants read access to the individual temporary APK. The app removes temporary files on cancellation, failure, dismissal or installer return and clears abandoned downloads on the next process start.

## Release contract

Use a public GitHub release tagged `vMAJOR.MINOR.PATCH`, optionally with a semantic prerelease suffix. Attach exactly one matching `Finora-<version>.apk` with a GitHub SHA-256 digest and a maximum size of 128 MiB. Finora considers the first 100 releases, ignores drafts and compares semantic versions. A missing or ambiguous asset leaves manual review available.

Downloaded bytes must match the published size and digest. Android must return one current signer for both APKs matching the [production certificate](RELEASE-1.0.0.md#verify-the-download). The package must be `com.shawkikjoha.finora`, the version name must match the tag and the version code must strictly increase. Android enforces installation and signature compatibility.

## Release QA still required

1. On an isolated device, install 1.0.0 and create test records, a custom Home layout and a PIN. Record balances, history, settings and lock state. Install the signed 1.1.0 candidate manually. Verify those values and unlock after restarting.
2. Exercise a subsequent higher-code signed test build in an isolated environment with a separate test identity and release feed. Keep test certificates and alternate hosts out of production. Check consent, cancellation, source denial, re-entry after locking and Android confirmation. Compare the same records after installation.
3. Test airplane mode, Wi-Fi loss, low space, unavailable releases, blocked notifications and rate limiting. Inspect requests with synthetic ledger markers and verify none appear in URLs, headers or payloads. Verify a weekly job exists after first launch without visiting Settings. Disable checks, restart and confirm the job stays cancelled. Confirm ledger operations never trigger requests.
4. Confirm that a damaged or incorrectly signed file never reaches the installer. Check temporary files after cancellation, process death and success.

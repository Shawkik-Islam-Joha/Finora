# Changelog

## Unreleased (0.2.0-dev)

### M2.1 · Database foundation
- Add Room storage for accounts, categories and transactions with a versioned schema.
- Store transfers as single rows with two account references. Keep archived accounts and categories available for historical records.
- Check schema changes and run database and navigation tests on an Android emulator in CI.
- Keep the existing UI until the management screens and ledger integration are ready.

## 0.1.0 foundation
- Native Material 3 navigation with five destinations and empty states.
- Wallpaper-based dynamic colors and light/dark green fallback palette.
- Automatic backup disabled; privacy-oriented backup and device-transfer rules.
- Project documentation and initial navigation tests.

No transaction storage, savings calculations or manual backups are implemented in this milestone.

# Ta Shma allowed list

The Ta Shma app downloads `allowlist.json` from this repo, so changes here reach every phone without an app update.

- **allowlist.json**: what the app allows. Built automatically; don't edit by hand.
- **manual.json**: shows you add yourself, e.g. `[{"url": "https://example.com/feed.xml", "title": "Show name"}]`
- **blocked.json**: feeds that must never be allowed, e.g. `["https://example.com/feed.xml"]`
- **approved.json**: 24six numbers from `needs-review.md` that you've checked and want allowed, e.g. `[1082]`
- **needs-review.md**: 24six shows with a *possible* public feed match, not allowed until approved.
- **not-public.md**: 24six shows with no public feed (only playable in 24six's app).

The GitHub job in `.github/workflows/sync-24six.yml` runs daily. Every 14 days it looks for new shows on 24six's public show pages, then looks each new one up in Apple's podcast directory. Editing manual.json, blocked.json or approved.json rebuilds the list within a minute or two.

## The app (android/)

GitHub Actions builds the app on every change under `android/` (workflow "Build APK") and
publishes `TaShma.apk` as the latest Release:
https://github.com/TryingToCode72/ta-shma/releases/latest/download/TaShma.apk

Phones update themselves: the app looks at the latest Release twice a day and offers a newer one. Each Release
carries `update.json` (version, checksum, and the text of `android/whats-new.txt`), so edit that file before a release.
`.github/workflows/update-test.yml` tries real updates on an emulator.

One-time setup: add the repo secret `KEYSTORE_B64` (the app's signing key, base64) under
Settings → Secrets and variables → Actions. Without the same key, a new build won't install over
the app already on the phone.

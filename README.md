# Ralkalest

> **This is just an experiment for now.** It isn't a finished or supported browser, and nobody should rely on it for everyday browsing. It gets no updates or security fixes.

An Android browser that Claude can drive through [Rouse Context](https://github.com/Monkopedia/rouse-context) and hand back to a person partway through. It isn't a new browser: it takes [F-Droid's unofficial Chromium build](https://f-droid.org/packages/org.chromium.chrome.fdroid/), renames it, and adds a control service that talks to Chromium's own debug socket.

It isn't affiliated with or endorsed by Google, the Chromium project or F-Droid.

## What was tested

- **On an Android 14 emulator, inside other x86_64 Chromium builds:** opening, reading, clicking, typing and handing over all worked, also with the screen off. Screenshots work only while the page is showing.
- **Not tested:** the arm64 build on a real phone, the real Rouse Context app, and signing in to Google.

[docs/results.md](docs/results.md) has the details and [docs/plan.md](docs/plan.md) the plan.

The control service can reach every tab and cookie in this browser. It keeps to the tab Claude opened, but that is a rule in the code and not a sandbox.

## Layout

| Path | What |
|---|---|
| `tools/fetch_fdroid.py` | Downloads F-Droid's APK and checks it against F-Droid's signed index |
| `core/` | DevTools client, the browser actions, and the six MCP tools. Plain JVM, no Android |
| `agent/` | The service Rouse binds, the "your turn" notification, and the test harness |
| `agent/…/boot` | An app component factory that loads our code apart from Chromium's shrunk Kotlin and AndroidX |
| `repack/` | Renames the package and adds our components to the binary manifest |
| `tools/build.sh` | Puts it together, aligns and signs |
| `ci/drive.py` | Drives an installed test build on an emulator and prints a table |

## Building

`f-droid.org` and an Android SDK are needed.

```
python3 tools/fetch_fdroid.py ~/fdroid 819506004
tools/build.sh ~/fdroid/base.apk ~/out/ralkalest.apk ~/signing/proof.p12
```

`--harness` adds a test entry point that only adb's shell can call. Phone builds leave it out.

Pushing to the `phone` branch builds the arm64 APK. To publish one as a prerelease, run the "phone build" workflow by hand from the Actions tab. Pushing to `test` runs the emulator tests. Both read their results back as `ci-*` branches.

## Signing

`build.sh` makes a throwaway key if there is none at the path you give. On GitHub the key lives only in the Actions cache, which expires after a week without use. A build signed with another key won't install over the old one: uninstall first, which also clears that browser's data.

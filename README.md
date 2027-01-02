# Ralkalest

> **This is just an experiment for now.** It isn't a finished or supported browser, and nobody should rely on it for everyday browsing. Security fixes come late or not at all: it builds on F-Droid's Chromium, a daily check looks for new versions of that, and each build is then made by hand, with no promise of how soon. See [docs/updates.md](docs/updates.md).

An Android browser that Claude can drive through [Rouse Context](https://github.com/Monkopedia/rouse-context) and hand back to a person partway through. It isn't a new browser: it takes [F-Droid's unofficial Chromium build](https://f-droid.org/packages/org.chromium.chrome.fdroid/), renames it, and adds a control service that talks to Chromium's own debug socket.

It isn't affiliated with or endorsed by Google, the Chromium project or F-Droid.

## What was tested

- **On an Android 14 emulator, inside other x86_64 Chromium builds:** opening, reading, clicking, typing and handing over all worked, also with the screen off. Screenshots there now work off screen too.
- **On a real phone, through the real Rouse Context app:** three short runs. Opening, reading, clicking, typing and handing over worked, also with the screen off, and Google accepted a sign-in. Screenshots work with the browser in the background since build 9.
- **Known problems:** the keyboard doesn't come up for the person in Claude's tab during their turn, and up to build 10 links that open a new tab aren't followed.
- **Not tested on a phone:** screenshots with the screen off, and hours with the screen off.

The current phone build is [proof-a-10](https://github.com/Monkopedia/ralkalest/releases/tag/proof-a-10); the earlier releases are superseded. It takes about 254 MB installed, 120 MB less than `proof-a-9`, and installs over `proof-a-8` and later. It hasn't been tried on a phone yet.

[docs/results.md](docs/results.md) has the details and [docs/plan.md](docs/plan.md) the plan.

The control service can reach every tab and cookie in this browser. It keeps to the tab Claude opened and tabs that Claude's own clicks open from there, but that is a rule in the code and not a sandbox.

## Layout

| Path | What |
|---|---|
| `tools/fetch_fdroid.py` | Downloads F-Droid's APK and checks it against F-Droid's signed index |
| `core/` | DevTools client, the browser actions, and the six MCP tools. Plain JVM, no Android |
| `agent/` | The service Rouse binds, the "your turn" notification, and the test harness |
| `agent/…/boot` | An app component factory that loads our code apart from Chromium's shrunk Kotlin and AndroidX |
| `agent/…/OffScreen.kt` | Has Chromium draw while its window isn't showing |
| `repack/` | Renames the package, adds our components to the binary manifest, swaps the launcher icon and Chromium's logos, and leaves out what a phone doesn't need |
| `tools/icon.py` | Draws the app icon and the logos inside the app. The build uses the results, in `repack/src/main/resources/icon` |
| `tools/build.sh` | Puts it together and aligns it; signs test builds with a throwaway key |
| `ci/drive.py` | Drives an installed test build on an emulator and prints a table. `test.yml` runs it on emulators, `arm.yml` with the phone's own arm64 code in a container |
| `ci/tilt.py` | Tries the light that follows the tilt, in settings and the onboarding of a test build on an emulator: when it moves, when it stops, and how much it draws. `test.yml` runs it |

## Building

`f-droid.org` and an Android SDK are needed.

```
python3 tools/fetch_fdroid.py ~/fdroid $(cat tools/fdroid-version)
tools/build.sh ~/fdroid/base.apk ~/out/ralkalest.apk ~/signing/test.p12
```

`--harness` adds a test entry point that only adb's shell can call. Phone builds leave it out.

To build the arm64 APK and publish it as a prerelease, run the "phone build" workflow by hand from `main`. Pushing to `test` runs the emulator tests, which leave their results on `ci-test-*` branches.

## Signing

Phone builds are signed on GitHub with the release key, from the repository's Actions secrets `RELEASE_KEYSTORE` (base64) and `RELEASE_KEYSTORE_PASSWORD`. Only one step of `phone.yml` sees them, and it stops if the certificate isn't the expected one. Builds up to `proof-a-6` were signed with a throwaway key, so uninstall one of those before installing a later build. That also clears its data.

For local and test builds, `build.sh` makes a throwaway key if there is none at the path you give.

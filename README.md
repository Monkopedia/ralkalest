# Ralkalest

A Chromium for Android that Claude can drive through [Rouse Context](https://github.com/Monkopedia/rouse-context) and hand back to a person. This is proof A: F-Droid's Chromium with a control service added, not a Chromium fork. See [docs/plan.md](docs/plan.md) for the plan and [docs/results.md](docs/results.md) for what was found.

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

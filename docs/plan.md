# Ralkalest, proof A: plan

Question: can Claude drive a real Chromium on Android through Rouse Context, and does handing it back to a person feel native?

One app, repackaged from F-Droid's Chromium (`org.chromium.chrome.fdroid` 160.0.8195.60, arm64, one APK, minSdk 29). No Chromium source build. Ruled out: GeckoView, WebView, accessibility services, and Shizuku or ADB as the product's mechanism.

## What is known

Ran:
- F-Droid's index verifies against its published key, and the APK matches the index hash. About 90 s on a GitHub runner.
- The dex files hold no hardcoded copy of the package name (one R8 marker comment aside). The manifest holds it in provider authorities, custom permissions and one task affinity.
- The APK is one file: `classes.dex`, `classes2.dex`, one 254 MB `libchrome.so`, stored uncompressed. R8 ran in full mode, so most Kotlin and AndroidX classes are renamed or shrunk.

Read in source at that tag, not run:
- `DevToolsServer` starts as a deferred startup task with `ALLOW_DEBUG_PERMISSION`. It accepts a peer that holds `<package>.permission.DEBUG`, **or** `content::CanUserConnectToDevTools`, which accepts `credentials.user_id == getuid()`. A service inside the app has the browser's own uid, so it should need no permission at all.
- If `chrome_devtools_remote` is taken (real Chrome is on the phone), the server falls back to `chrome_devtools_remote_<pid>`.
- `Emulation.setFocusEmulationEnabled` takes a capturer handle with `stay_hidden=false`, which should keep a background tab rendering.

## Design

1. **Repackage** (`tools/`): a small JVM tool on ARSCLib edits the binary manifest and resource table: package becomes `com.monkopedia.ralkalest`, authorities, permissions and affinity follow, label changes, and our service, permission-gated harness and notification pieces are added. Our dex goes in as `classes3.dex`. Then `zipalign -P 16` and `apksigner`.
2. **Our dex** (`agent/`): Kotlin, built as an APK by AGP with R8 so every class that isn't an entry point moves into its own package. That avoids colliding with Chromium's shrunk Kotlin and AndroidX, which would otherwise win on the class path.
3. **Service**: `RalkalestProviderService : McpProviderService` from the published `com.rousecontext:provider:1.0.0`, running in the browser's main process, so Rouse's binding also holds the browser at Rouse's priority.
4. **CDP client**: HTTP and WebSocket over `LocalSocket`, written by hand. It tries `chrome_devtools_remote_<own pid>` first, then the plain name, and checks the peer's uid is ours before speaking.
5. **Tools**: `open`, `read` (accessibility tree with refs), `click`, `type`, `screenshot` (JPEG, under Rouse's 4 MiB), `your_turn`. Every tool returns inside 25 s, since Rouse cancels at 30 s. A slow page load returns "still loading", not an error.
6. **Hand-back**: `your_turn` posts a notification. Tapping it opens the browser on that tab. While it is the person's turn every other tool refuses. A "Give back to …" action, with the AI's name if it gave one, ends the turn. The call returns within 25 s with "still their turn", and calling again keeps waiting.
7. **Scope guard**: tools act only on tabs Claude opened, itself or by a click. CDP itself can reach every tab and cookie in the app, so this is a rule in our code and not a sandbox.
8. **Cold start**: the socket exists only after an activity has started. With the browser not running, a background activity launch is blocked by Android unless the user grants "display over other apps". Proof A reports this rather than solving it.

## Chromium's first run

Read from the code in F-Droid's 160.0.8195.60, which the phone gets, and not seen running there. Cromite 153, which the
emulators run, differs.

- **F-Droid's build has no first run.** Nothing in it starts `FirstRunActivity`. Each of the browser's windows and launchers
  sets `first_run_flow` to true in `<package>_preferences` as it opens, so that says nothing about whether someone is new.
  An onboarding has to keep a mark of its own, and has to be started by our code.
- **Cromite does start it**, before its first window, unless `--disable-fre` is given. What the browser was opened for
  goes along as a `PendingIntent` in the extra `Extra.FreChromeLaunchIntent`, and is sent when first run ends.
- **The terms:** accepting them sets `EulaAccepted` in the browser's `Local State`. F-Droid's build sets it without asking,
  each time it loads and finds `first_run_flow` true and this one not. So an onboarding needn't do anything for it.
- **Statistics and crash reports:** Chromium's own first run stores its answer in
  `Chrome.Privacy.UsageAndCrashReportingPermittedByUser`. Nobody is asked in F-Droid's build, and without an answer it's no.
- **What else first run would do there:** offer sign-in, syncing, a search engine and the default browser. At its end it also
  sets `low_entropy_source_fre_completed` and `skip_welcome_page`.

**How ours starts** (`FirstStart.kt`, a stopgap until the browser's Java is rebuilt): the browser's window starts as always, and when
it comes forward with the launcher's own intent, before its first frame, it gets a plain cover and our onboarding goes on top. So
the debug socket is there and the tools work. Its mark is `onboarded` in our own preferences, `ralkalest`. Any other intent,
such as a link, takes the cover off. That's also how the tests skip it: `am start -n …ChromeTabbedActivity` isn't a start from the
home screen. Cromite's own first run would come after it, without `--disable-fre`.

**Chromium's own questions** are stopped with its own counts in `<package>_preferences` (`Questions` in `FirstStart.kt`), not with a
hook. Both are moved far out of reach, and back if it may ask again:

- To be the default browser: it waits until `Chrome.DefaultBrowserPromo.SessionCount` is 3. The count of how often it asked would be
  the more obvious one, but then it shows a message in the browser in place of Android's question, and the line in settings changes.
  In the rebuilt Java: `DefaultBrowserPromoImpressionCounter.shouldShowPromo` returns false.
- For notifications: it asks until `Chrome.NotificationPermission.RequestCount` is 2. Its code for asking at a
  download and in Incognito uses the same count, but needs `enable_contextual_permission_requests`, which is off by default, and no
  experiment in the source of 160 turns it on. In the rebuilt Java: a condition on `requestPermissionIfNeeded` in
  `TabbedRootUiCoordinator`, which is only the question at startup.

**If ours goes wrong** the browser opens without it. A miss is noted on disk before ours starts, and crossed out when the person leaves it
(`Tries`), so anything that ends the app in between counts, whatever it was. After two the browser opens alone. The cover also comes
off when nothing has come up after three seconds. A test build's harness can make it go wrong, with its `fault` method.

## Testing

GitHub's free x86_64 runners with KVM, and a Google APIs image that translates arm64. If translation can't run Chromium, the fallback is the same repackaging and dex on an x86_64 Chromium build.

The harness is a `ContentProvider` guarded by `android.permission.DUMP` (adb's shell holds it), included only in the test build. It binds our own service, calls `connect()` with a socket pair, and runs MCP over it, so a test covers everything but Rouse's own app and the relay. `McpProviderService` always trusts its own uid.

Pass: each tool works in the foreground, with the app in the background, and with the screen off; and after `your_turn` a person's change to the page is still there when Claude resumes.

## Signing

Phone builds use the release key from the repository's Actions secrets, in one step of `phone.yml`. Test builds use a throwaway key made on the runner and never saved.

## Left for the phone

Real Rouse connection, Google sign-in, notification feel, battery and Doze.

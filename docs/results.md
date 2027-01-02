# Proof A: results, December 30, 2026

**The debug socket works from a service inside the browser's own app.** No permission, root, ADB or accessibility service is involved. Chromium accepts a peer with its own uid, as its source says it should.

## What ran where

| | Where | Result |
|---|---|---|
| Repackaged F-Droid 160.0.8195.60, arm64 (the phone build) | Android 14 emulator with arm translation | Installs, starts, and gets as far as loading `libchrome.so`, then crashes. F-Droid's untouched APK crashes at the same address, so this is the emulator. |
| The phone build, [proof-a-8](https://github.com/Monkopedia/ralkalest/releases/tag/proof-a-8) | A real arm64 phone, through the real Rouse Context app | Works: see [On a real phone](#on-a-real-phone) |
| Same code inside Cromite 153, x86_64 | Android 14 emulator | All the tables below |
| Same code inside a Chromium 162 snapshot, x86_64 | Android 14 emulator | Same behavior on screen and with the screen off |

The emulator tests go through a stand-in for Rouse: it binds the service, passes it a socket and speaks MCP, but from the app's own uid.

## On a real phone

One short run on December 30, from Claude through Rouse's relay and the real Rouse Context app, on example.com. Times include Claude's own overhead, so the calls themselves were faster.

| Call | Result | Time |
|---|---|---|
| open | worked | under 5 s |
| read | worked | under 4 s |
| screenshot | refused: "the browser isn't on the phone's screen, so there's no picture to take" | |
| click on the page's link | worked, the next page opened | under 6 s |
| read | worked | under 3 s |
| your_turn | the person handed the tab back | under 12 s |
| screenshot, after the hand-back | worked | under 5 s |

So the arm64 build runs, Rouse finds and drives it, and the hand-back works. The refused screenshot means the browser wasn't showing for the calls before it. Whether the phone's screen was on then isn't known.

A second run the same day used the same build for a real, read-only errand in Google Play Console:

- **Google sign-in:** worked, with no "browser may not be secure" refusal. The person signed in during their turn, in a new tab they opened, and Claude then found the console signed in from its own tab.
- **Typing:** arrived in a search box.
- **With the screen off:** open, type, click and read worked, 18 seconds in all. Only the screenshot was refused. That the screen was off is the person's word.

A third run the same day used proof-a-9, with the browser in the background and the phone's screen on. Pictures of a Wikipedia article and of Play Console came through, and the long list that had stayed empty now filled in. In all of them the bottom sixth was blank; see [Drawing off screen](#drawing-off-screen). The Google sign-in had survived the update.

The second run meets proof A's two tests: going on after the person hands back, and working with the screen off. These went wrong in it:

- **Keyboard:** it didn't come up when the person tapped a field in Claude's tab during their turn. In a tab they opened themselves it did.
- **A link that seems to open a new tab** did nothing that Claude could see.
- **One long list stayed empty** until the browser was showing, though the numbers around it loaded.

## Tools, on the emulator

| | On screen | Another tab in front | Home screen showing | Screen off |
|---|---|---|---|---|
| open | yes | yes | yes | yes |
| read | yes | yes | yes | yes |
| click | yes | yes | by script | by script |
| type, and submit | yes | yes | yes, submit by script | yes, submit by script |
| screenshot | yes | sometimes; otherwise it says why not | no in proof-a-8, yes since | no in proof-a-8, yes since |

The screen-off column was also run with Android's "Don't keep activities" setting on, and after unbinding the service and leaving the screen off for 150 seconds. Same results.

- **Screenshots** wait for a drawn frame, and Chromium draws none for a page that isn't showing. See [Drawing off screen](#drawing-off-screen) for how later builds get one.
- **By script:** Chromium throws away clicks and keys on a page until its first paint, and still acknowledges them (`WidgetInputHandlerManager`, `SuppressingInputEventsBits::kDeferCommits`). A page loaded off screen never paints. So off screen the tools call the element's own `click()` and the form's `requestSubmit()`. The page can tell, because `event.isTrusted` is false. Chromium's `--allow-pre-commit-input` switch would lift this, but for every tab, and the protection exists to stop clicks on pages nobody has seen yet.

## Drawing off screen

Builds since proof-a-9 can take a picture while the browser isn't showing, without rebuilding Chromium's Java. When a call needs it, `OffScreen.kt` tells Chromium its window is visible and hands its compositor an `ImageReader`'s surface in place of the one Android took away. It stops five seconds after the last call that needed it.

Three things had to be right:

- **The page has to be in the frame.** The browser's own part of the frame says where the page goes, and is only redone on request. Made too early, it leaves the page out and nothing gets drawn, so it's asked for again ten times a second.
- **Our surface has to be gone before the window's comes back**, or Chromium 162 crashes. It's taken away as the activity starts.
- **Only the selected tab is drawn.** If the person left another tab selected, Claude's is selected for the picture and theirs again after it. Chromium normally brings its window forward for that. It doesn't if it's told that the window is already in front.

| | Android | Checks passed | A picture took |
|---|---|---|---|
| F-Droid 160 arm64, the phone's code, in a container on an arm64 machine | 14 | 84 of 84 | 0.1 to 0.4 s |
| Cromite 153, x86_64 emulator | 14 | 54 of 54 | 0.2 to 0.7 s |
| Chromium 162 snapshot, x86_64 emulator | 16 | 54 of 54 | 0.3 to 4.5 s |

They cover the home screen, the screen off, another tab selected and a window coming back mid-picture, and the arm64 run also a window Android had destroyed. A list that loads its rows as they come into view now fills off screen too. Memory use rose by about 10 MB at most while it drew.

The picture is as tall as the browser's window, but the page ends higher up, by the height of the browser's own bars, on screen as well as off. Proof-a-9 left that strip blank. Later builds cut the picture where the page's viewport ends (`Pictures.kt`).

**Not tested:** a screenshot on a real phone with its screen off, Android 15 and later with the phone's own code in a container, and battery use.

Clicks and typing off screen are still done by script. The snapshot lost some real clicks even while it was drawing.

## Installed size

Android runs the library and reads the texts straight from the APK, so the installed size is nearly the APK's. Measured on the arm64 test machine with `ci/size.sh`, the test build went from 375.3 MB to 253.9 MB installed. `repack/`'s `Slim.kt` does the first three cuts.

| Cut | Saves | What it costs |
|---|---|---|
| Native stack unwinding tables (`.eh_frame`, `.eh_frame_hdr`) in `libchrome.so` | 36 MB | A native crash report has no usable stack. Chromium is built without exceptions, so nothing else reads them |
| Chromium's own texts in other languages (`assets/locales*`) | 50 MB | The browser's interface is English only. Web pages aren't affected |
| The same in Android's resources (`resources.arsc`) | 33 MB | As above. All 22,239 entries that are left read the same as before |
| Library code ours never calls, left out by R8 (`agent/shrink.pro`) | 2 MB | Something looked up by name can go missing, so run a test workflow after changing it |

[Proof-a-10](https://github.com/Monkopedia/ralkalest/releases/tag/proof-a-10) is the first phone build with these cuts and with the blank strip gone. On the arm64 test machine it installed over proof-a-9, kept the browser's data and started, and the installed size went from 375.3 MB to 253.9 MB. It hasn't been tried on a phone. To repeat that check, start `arm.yml` with script `release` and cases `proof-a-9 proof-a-10`.

- **How the tables are cut:** the segment that holds them becomes two with a hole between, and no address changes. What Android loads is the same byte for byte outside the hole.
- **The library stays uncompressed.** Compressed, it would be unpacked to a second copy on the phone.
- **What's left:** the library, at 218 MB, is most of the app, and 193 MB of that is code. Getting under that means building Chromium with parts turned off.

After the cuts, all checks passed on the phone's code, Cromite 153 and the Chromium 162 snapshot, counting one hand-back check that failed on two of them because the test couldn't find the text field. With that corrected it passes.

## Known problems

- **The keyboard doesn't come up in Claude's tab during the person's turn** ([#2](https://github.com/Monkopedia/ralkalest/issues/2)). Seen once on a real phone, in proof-a-8, and in a tab the person opened it was fine. It hasn't been reproduced: not on Android 14, 16 or 17 stand-ins, not with the phone's own code in a container, not by replaying the same calls on Google's sign-in page, not after leaving the service unbound and idle for 90 s, and not after a real tap on the notification. From the code, Chromium's Java refuses to show it only if its input connection isn't set up, its AI "actor" mode is on, or a stylus is used. The next idea was a phone build that logs what Android's input method service says at the hand-back. `ci/keyboard.py` holds the tries.
- **Links that open a new tab aren't followed in builds up to proof-a-10** ([#3](https://github.com/Monkopedia/ralkalest/issues/3)). Later builds move to the tab that Claude's click or Enter opened, and back when that tab is gone. Chromium names each tab's opener, so only a new tab that names Claude's as its opener counts, and tabs of the person's own never do. It doesn't say who opened it: if the person opens a tab from Claude's page while Claude's click is still being dealt with, which can be some ten seconds on a slow page, and the click opens none that stays, Claude goes to the person's. The tab that Claude opened first is also looked for once more by its address when it's gone, since Android gives tabs new numbers after rebuilding the window. If it was in fact closed, and the person has since opened the same address in a tab that's listed by number, that one is taken for it. That was so before, too. If two open at once it stays put. A ref only works in the tab it was read in. A page that opens its tab more than a moment after the click isn't followed, and after Android rebuilds the window Claude is back in the tab it opened first.
- **The toolbar at the bottom can sit too high with Android's three navigation buttons.** After Android rebuilds the window, as it does on a switch between light and dark, the toolbar is 48 dp too high, the height of Android's bar, until the app is restarted. Measured in the arm64 container (Android 14), not on a phone: 15 of 15 times in F-Droid's unchanged build and 15 of 15 in `proof-a-16`, both Chromium 160.0.8195.60, over [two](https://github.com/Monkopedia/ralkalest/actions/runs/53223332417) [runs](https://github.com/Monkopedia/ralkalest/actions/runs/53232259388). Turning the phone wasn't tried. With gestures, F-Droid's build was fine; ours wasn't measured. So the fault is Chromium's: while the window is rebuilt, Android briefly reports no navigation bar, `EdgeToEdgeUtils.isEdgeToEdgeBottomChinSupportedByDevice` takes that for gestures, and the bar's height counts twice. That's from the source and from the log of an app we rebuilt from it; the two builds above weren't logged from inside.

## Hand-back

![Notification, tab opened from it, typing by the person, giving back](img/your-turn.png)

`your_turn` posts the notification, tapping it opens Claude's tab, the other tools refuse meanwhile, and "Give back to Claude" ends the wait. In the run pictured, text typed during the person's turn was there when Claude read the page again. In the next run, on the code the phone build uses, that check failed: the emulator's typing had dropped the last letter before the hand-back, and the log doesn't show what Claude read. The test was corrected, but hasn't been run again, so this has passed once on the emulator. On the phone, the tab came back and was usable straight away, but nothing was typed. Claude's debug session detaches from the tab for the person's turn.

## Found along the way

- `PUT /json/new` fails on Android with "Could not create new page". `Target.createTarget` on the browser target works.
- When Android rebuilds the browser's window, the tab reloads under a new id and loses what was typed in it. The driver finds it again by address.
- The browser has to have been opened since it was last killed, because the socket starts with its first window. The service says so when it can't connect. Whether Android would let the service open that window itself wasn't tested; its background-launch rules say no.
- `open` selects Claude's tab, so it changes what's showing if the person is in the browser.
- Our code can't share a class path with Chromium's shrunk Kotlin and AndroidX, so a component factory loads it separately.
- Tools act only on the tab Claude opened, or one its own click opened from there. That is a rule in this code, not a sandbox: the socket itself reaches every tab and cookie.

## Left for the phone

1. The keyboard in Claude's tab during the person's turn.
2. Hours with the screen off.

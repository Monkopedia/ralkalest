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

That meets proof A's two tests: going on after the person hands back, and working with the screen off. These went wrong:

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
| screenshot | yes | no | no | no |

The screen-off column was also run with Android's "Don't keep activities" setting on, and after unbinding the service and leaving the screen off for 150 seconds. Same results.

- **Screenshots** wait for a drawn frame, and Chromium draws none for a page that isn't showing.
- **By script:** Chromium throws away clicks and keys on a page until its first paint, and still acknowledges them (`WidgetInputHandlerManager`, `SuppressingInputEventsBits::kDeferCommits`). A page loaded off screen never paints. So off screen the tools call the element's own `click()` and the form's `requestSubmit()`. The page can tell, because `event.isTrusted` is false. Chromium's `--allow-pre-commit-input` switch would lift this, but for every tab, and the protection exists to stop clicks on pages nobody has seen yet.

## Hand-back

![Notification, tab opened from it, typing by the person, giving back](img/your-turn.png)

`your_turn` posts the notification, tapping it opens Claude's tab, the other tools refuse meanwhile, and "Give back to Claude" ends the wait. In the run pictured, text typed during the person's turn was there when Claude read the page again. In the next run, on the code the phone build uses, that check failed: the emulator's typing had dropped the last letter before the hand-back, and the log doesn't show what Claude read. The test was corrected, but hasn't been run again, so this has passed once on the emulator. On the phone, the tab came back and was usable straight away, but nothing was typed. Claude's debug session detaches from the tab for the person's turn.

## Found along the way

- `PUT /json/new` fails on Android with "Could not create new page". `Target.createTarget` on the browser target works.
- When Android rebuilds the browser's window, the tab reloads under a new id and loses what was typed in it. The driver finds it again by address.
- The browser has to have been opened since it was last killed, because the socket starts with its first window. The service says so when it can't connect. Whether Android would let the service open that window itself wasn't tested; its background-launch rules say no.
- `open` selects Claude's tab, so it changes what's showing if the person is in the browser.
- Our code can't share a class path with Chromium's shrunk Kotlin and AndroidX, so a component factory loads it separately.
- Tools act only on the tab Claude opened. That is a rule in this code, not a sandbox: the socket itself reaches every tab and cookie.

## Left for the phone

1. The keyboard in Claude's tab during the person's turn.
2. Hours with the screen off.

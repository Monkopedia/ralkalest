# Proof A: results, December 30, 2026

**The debug socket works from a service inside the browser's own app.** No permission, root, ADB or accessibility service is involved. Chromium accepts a peer with its own uid, as its source says it should.

## What ran where

| | Where | Result |
|---|---|---|
| Repackaged F-Droid 160.0.8195.60, arm64 (the phone build) | Android 14 emulator with arm translation | Installs, starts, and gets as far as loading `libchrome.so`, then crashes. F-Droid's untouched APK crashes at the same address, so this is the emulator. **Not run on a real phone.** |
| Same code inside Cromite 153, x86_64 | Android 14 emulator | All the tables below |
| Same code inside a Chromium 162 snapshot, x86_64 | Android 14 emulator | Same behavior on screen and with the screen off |

The tests go through a stand-in for Rouse: it binds the service, passes it a socket and speaks MCP, but from the app's own uid. The real Rouse app, its relay, and Google sign-in were not tested.

## Tools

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

`your_turn` posts the notification, tapping it opens Claude's tab, the other tools refuse meanwhile, and "Give back to Claude" ends the wait. In the run pictured, text typed during the person's turn was there when Claude read the page again. In the next run, on the code the phone build uses, that check failed: the emulator's typing had dropped the last letter before the hand-back, and the log doesn't show what Claude read. The test was corrected, but GitHub refused to start the rerun, citing the account's payments or spending limit, so this has passed once. Claude's debug session detaches from the tab for the person's turn.

## Found along the way

- `PUT /json/new` fails on Android with "Could not create new page". `Target.createTarget` on the browser target works.
- When Android rebuilds the browser's window, the tab reloads under a new id and loses what was typed in it. The driver finds it again by address.
- The browser has to have been opened since it was last killed, because the socket starts with its first window. The service says so when it can't connect. Whether Android would let the service open that window itself wasn't tested; its background-launch rules say no.
- `open` selects Claude's tab, so it changes what's showing if the person is in the browser.
- Our code can't share a class path with Chromium's shrunk Kotlin and AndroidX, so a component factory loads it separately.
- Tools act only on the tab Claude opened. That is a rule in this code, not a sandbox: the socket itself reaches every tab and cookie.

## Left for the phone

1. Does the arm64 build run?
2. Does Rouse find it under "From other apps" and drive it?
3. A real errand with a Google sign-in handed over halfway.
4. Hours with the screen off.

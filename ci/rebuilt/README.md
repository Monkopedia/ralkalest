# The app with our own build of Chromium's Java, for the arm64 test

Not a phone build, and not for merging. `app.zst` is that app as a difference from F-Droid's APK (160.0.8195.60, version code
819506004): our two dex files, resources, manifest and the browser pages with our name, and F-Droid's native library with its
unwinding tables cut. `make.sh` puts the whole app together and signs it with a throwaway key. It has the tests' stand-in for
Rouse Context in it. It was built from commit c1af604d of the Java repository's branch `next-160-onboarding`, and passed the strict check
against F-Droid's library there.

Run `arm.yml` on this branch with `script` set to `drive`. `app` is `rebuilt` here unless told otherwise. `cases` empty runs
what it always has; `handback` gives the tab back ten times on the notification.

A new one: `python3 ci/rebuilt/app.py pack <F-Droid's base.apk> <ralkalest-harness-unsigned.apk> ci/rebuilt/app.zst`

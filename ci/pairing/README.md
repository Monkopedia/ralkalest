# Trial: F-Droid's native code with our own build of Chromium's Java

Nothing here ends up in a phone build. `dex.tar.xz` is Chromium's own Java, unmodified, built from source at F-Droid's
exactly matching version (160.0.8195.60, version code 819506004) with F-Droid's changes and build settings.

`swap.sh` puts it into F-Droid's APK. Only `classes.dex` and `classes2.dex` change, since the rebuilt resources came out
identical. It also signs the untouched APK with the same throwaway key, as the baseline. `check.py` then goes through
both the way a person would: pages, the tab grid, closing, undo, groups, Incognito and settings.

Run it with `arm.yml` on this branch, `script` set to `pairing`. `cases` can be `original` or `rebuilt`; empty runs both.

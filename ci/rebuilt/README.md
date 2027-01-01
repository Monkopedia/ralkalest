# The app with our own build of Chromium's Java, for the arm64 test

Not a phone build, and not for merging. `app.zst` is that app as a difference from F-Droid's APK (160.0.8195.60, version code
819506004): our two dex files, resources, manifest and the browser pages with our name, and F-Droid's native library with its
unwinding tables cut. `make.sh` puts the whole app together and signs it with a throwaway key. It has the tests' stand-in for
Rouse Context in it. It was built from branch `next-160-shelves` of the Java repository, and passed the strict check
against F-Droid's library there.

Throwaway: run `arm.yml` on this branch with `script` set to `shelves`.

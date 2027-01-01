# Keeping up with Chromium's security fixes

`version-check.yml` runs every day. It reads F-Droid's signed index and Chromium's list of Stable releases for Android.

**F-Droid has a new version.** The workflow checks that it's F-Droid's own APK and that our repackaging still works on it.
Then it opens a pull request that changes `tools/fdroid-version`, and starts the arm64 tests on that branch. By hand,
before it merges:

1. Put the same version code in `phone.yml`, and write the release notes there. The checks are red until the two match.
   They also don't start by themselves on a pull request that a workflow opened: this push starts them.
2. Add the version to `SURFACE_CONTROL_FLAG` in `OffScreen.kt`.
3. Get an independent review.

If the version fixes a real security problem, it ships after that without waiting for Jason. Otherwise it waits for them like
any other new Chromium base. Nothing merges or ships by itself.

**F-Droid is behind.** When there has been a newer Stable version than F-Droid's for more than 7 days, the workflow opens an
issue, and closes it once F-Droid has caught up. After 14 days the issue says not to use the browser for signed-in sites.
That's a rule for using it: the app itself doesn't check.

Chromium publishes a Stable version to a small share of phones first, and that counts here. F-Droid added 160.0.8195.60 about
7 days after Chromium released it, so the 7-day issue can show up during an ordinary update.

`fetch_fdroid.py` decides whether an APK is F-Droid's, every time one is built. The daily check doesn't change that, and
`tools/fdroid-version` only says which version to ask for.

**If a new version breaks something:** ship it with the broken feature off if browsing and sign-in still work. Otherwise stay on
the old one and say in the README that it's out of date.

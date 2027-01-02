# Keeping up with Chromium's security fixes

`version-check.yml` runs every day. It reads F-Droid's signed index and Chromium's list of Stable releases for Android.

**F-Droid has a new version.** The workflow checks that it's F-Droid's own APK and that our repackaging still works on it.
Then it pushes a branch `fdroid-<version code>` that changes `tools/fdroid-version`, and opens an issue that names the version and
the branch, and says so if one of those checks failed. By hand:

1. Open a pull request from that branch.
2. Put the same version code in `phone.yml`, and write the release notes there. The checks are red until the two match.
3. Add the version to `SURFACE_CONTROL_FLAG` in `OffScreen.kt`.
4. Run `arm.yml` on the branch, with `keyboard` and with `drive`.
5. Get an independent review.

The workflow doesn't do more of this because of the rights it would take. Opening pull requests needs a repository setting that
also lets workflows approve them, so that stays off. Starting the tests needs a right that could also start `phone.yml`.

If the version fixes a real security problem, it ships after that without waiting for Jason. Otherwise it waits for them like
any other new Chromium base. Nothing merges or ships by itself.

**How it reaches the phone.** Through [Obtainium](https://github.com/ImranR98/Obtainium), an app on the phone that watches this
repository's releases. Jason decided that on December 31, 2026, in
[#4](https://github.com/Monkopedia/ralkalest/issues/4#issuecomment-8253317083). Ralkalest itself says nothing about new builds.
All our builds are prereleases, which Obtainium skips unless "Include prereleases" is on for this app.

**F-Droid is behind.** When there has been a newer Stable version than F-Droid's for more than 7 days, the workflow opens an
issue, and closes it once F-Droid has caught up. After 14 days the issue says not to use the browser for signed-in sites.
That's a rule for using it: the app itself doesn't check.

Chromium publishes a Stable version to a small share of phones first, and that counts here. F-Droid added 160.0.8195.60 about
7 days after Chromium released it, so the 7-day issue can show up during an ordinary update.

`fetch_fdroid.py` decides whether an APK is F-Droid's, every time one is built. The daily check doesn't change that, and
`tools/fdroid-version` only says which version to ask for.

**If a new version breaks something:** ship it with the broken feature off if browsing and sign-in still work. Otherwise stay on
the old one and say in the README that it's out of date.

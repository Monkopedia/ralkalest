# Ralkalest

F-Droid's Chromium, renamed and repackaged with a control service inside, so Claude can drive it
through Rouse Context and hand it back to a person. **Public, and an experiment.** Read `README.md`,
then `docs/results.md` (what was tested, and where) and `docs/plan.md` (the design).

## Build and test

There is no Gradle wrapper; use the system `gradle`. On kaladin the default Java is 8, so set both:

```
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk ANDROID_HOME=$HOME/Android/Sdk
fleet-build gradle :core:test :repack:test    # unit tests
fleet-build gradle :agent:dex                 # our code through R8/D8
```

A whole APK, with a throwaway key (a large download):

```
python3 tools/fetch_fdroid.py ~/fdroid $(cat tools/fdroid-version)
fleet-build tools/build.sh ~/fdroid/base.apk ~/out/ralkalest.apk ~/signing/test.p12 [--harness]
```

`build.sh` hides Gradle's exit code. If it stops at a missing `repack` binary or `classes.dex`, the
Gradle output above that is the real error.

- Wrap every Gradle run in `fleet-build`. Never touch `~/.gradle` or run `gradle --stop`.
- `--harness` is for test builds only. It must never be in a phone build.

## Workflows

`pr.yml` runs on every pull request and push to `main`: unit tests and the dex build, no secrets. The rest are started by
hand, except that pushing to `test` also runs the emulator tests. For a change to what the app does, run
`test.yml` or `arm.yml` on the branch as well and link the run in the PR.

| Workflow | What |
|---|---|
| `test.yml` | Same code inside x86_64 Chromium builds on an emulator. Results go to `ci-test-*` branches |
| `arm.yml` | The phone's own arm64 code, in a container. `drive` runs in three jobs at once, and has to pass in all. Results are in the log and the `arm-results` artifacts |
| `phone.yml` | Signs with the real release key and publishes a `proof-a-N` prerelease |
| `version-check.yml` | Every day: a branch and an issue for a new F-Droid version, and an issue when F-Droid is over 7 days behind Chromium's Stable. See `docs/updates.md` |

A failed check turns the run red. In runs before December 31, 2026 it didn't (#6), so for those read the
"N of N passed" line in the log. `offscreen.py` only reports what it finds and has no checks to fail.

Neither test workflow proves anything about a real phone. Say in the PR what was and wasn't tried on one.

## Working here

- Work goes through a PR. All GitHub writes go through `/home/jmonk/git/urithiru/coder-bot/coderbot`,
  and the reviewer merges. Never merge with plain `gh`.
- Review tiers and triage rules are in urithiru, `workflows/review-policy.md` and
  `workflows/triage-policy.md`. Architecture, security, a new Chromium base, and any change to
  `phone.yml` or signing are tier 2.

## Phone builds

The agent may start `phone.yml` itself (Jason, 2026-12-30), from `main`, after the emulator and arm64 tests
passed on that commit. It publishes a public prerelease signed with the real key. Update its release notes
in the same workflow file first. For the early `proof-a` builds, a change to the notes' text alone doesn't need
Jason's OK (Jason, 2027-01-01), only the usual review. Anything else in that file is still tier 2.

## Hands off without Jason

- **UX.** Anything that changes what the person sees or how the app behaves for them needs Jason's approval before
  it's built, and an entry in `docs/ux-decisions.md`. See `.claude/rules/ux-changes.md`.
- **The signing key.** It is also Rouse Context's release key. In this repo it exists only as the
  Actions secrets `RELEASE_KEYSTORE` and `RELEASE_KEYSTORE_PASSWORD`. Never put either in the repo, logs, artifacts or
  caches. Never give the signing job checked-out code, third-party actions or a pull request trigger.
- **What the control service can reach.** The debug socket reaches every tab and cookie. Keeping to the
  tabs Claude opened, itself or by a click, is a rule in our code, so widening it, or the hand-back boundary, is a decision.
- **The Chromium base**, where it comes from, and how `tools/fetch_fdroid.py` verifies it.

## Easy to break

- Only `agent/…/boot` goes on Chromium's class path. Everything else loads separately, because
  Chromium's shrunk Kotlin and AndroidX would otherwise win.
- `:agent:dex` succeeding doesn't mean the shrunk code runs: R8 can drop things looked up by name.
  After changing `agent/shrink.pro` or `agent/build.gradle.kts`, run a test workflow too.

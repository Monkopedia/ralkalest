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
python3 tools/fetch_fdroid.py ~/fdroid 819506004
fleet-build tools/build.sh ~/fdroid/base.apk ~/out/ralkalest.apk ~/signing/test.p12 [--harness]
```

`build.sh` hides Gradle's exit code. If it stops at a missing `repack` binary or `classes.dex`, the
Gradle output above that is the real error.

- Wrap every Gradle run in `fleet-build`. Never touch `~/.gradle` or run `gradle --stop`.
- `--harness` is for test builds only. It must never be in a phone build.

## Workflows

All are started by hand, except that pushing to `test` also runs the emulator tests. **None runs on
pull requests**, so a PR with no checks isn't green. Name the build and test commands you ran, and
their results, in the PR.

| Workflow | What |
|---|---|
| `test.yml` | Same code inside x86_64 Chromium builds on an emulator. Results go to `ci-test-*` branches |
| `arm.yml` | The phone's own arm64 code, in a container. Results are in the log and the `arm-results` artifact |
| `phone.yml` | Signs with the real release key and publishes a `proof-a-N` prerelease |

**A green test run doesn't mean the tests passed** (#6). The test steps in `test.yml` and `arm.yml` drop the
scripts' exit codes, and `ci/drive.py` doesn't exit with an error when checks fail. Read the log or results:
`drive.py` ends with "N of N passed", and no such line means it didn't finish. `keyboard.py` prints a table
and `offscreen.py` its findings, with no pass count. Runs with 2 of 89 passing have shown as successful.

Neither test workflow proves anything about a real phone. Say in the PR what was and wasn't tried on one.

## Working here

- **Pull first.** A helper session outside kaladin still pushes straight to `main`. Check its recent
  commits before starting something, so as not to do it twice. Remove this line when Jason says it has stopped.
- Work goes through a PR. All GitHub writes go through `/home/jmonk/git/urithiru/coder-bot/coderbot`,
  and the reviewer merges. Never merge with plain `gh`.
- Review tiers and triage rules are in urithiru, `workflows/review-policy.md` and
  `workflows/triage-policy.md`. Architecture, security, a new Chromium base, and any change to
  `phone.yml` or signing are tier 2.

## Hands off without Jason

- **Dispatching `phone.yml`.** It publishes a release.
- **The signing key.** It is also Rouse Context's release key. In this repo it exists only as the
  Actions secrets `RELEASE_KEYSTORE` and `RELEASE_KEYSTORE_PASSWORD`. Never put either in the repo, logs, artifacts or
  caches. Never give the signing job checked-out code, third-party actions or a pull request trigger.
- **What the control service can reach.** The debug socket reaches every tab and cookie. Keeping to the
  tab Claude opened is a rule in our code, so widening it, or the hand-back boundary, is a decision.
- **The Chromium base**, where it comes from, and how `tools/fetch_fdroid.py` verifies it.

## Easy to break

- Only `agent/…/boot` goes on Chromium's class path. Everything else loads separately, because
  Chromium's shrunk Kotlin and AndroidX would otherwise win.
- `:agent:dex` succeeding doesn't mean the shrunk code runs: R8 can drop things looked up by name.
  After changing `agent/shrink.pro` or `agent/build.gradle.kts`, run a test workflow too.

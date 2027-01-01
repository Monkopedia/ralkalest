#!/usr/bin/env python3
"""Is there a newer F-Droid Chromium than the one we build on, and how far is F-Droid behind Chromium's Stable?

  version_check.py look <folder>    read F-Droid's signed index and Chromium's release list, write <folder>/found.json
  version_check.py report <found.json>    push a branch and open an issue for a new version, and keep the "F-Droid is behind" issue (needs gh, and a token that can write)
  version_check.py same             does phone.yml build the version in tools/fdroid-version?

`look` only ever names a version. Whether an APK is F-Droid's is decided by fetch_fdroid.py, every time one is built.
"""
import json, math, os, re, subprocess, sys, time, zipfile
import fetch_fdroid as fdroid
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PIN = f"{ROOT}/tools/fdroid-version"
RELEASES = "https://chromiumdash.appspot.com/fetch_releases?channel=Stable&platform=Android&num=50"
CODE, NAME = re.compile(r"[0-9]{9}"), re.compile(r"[0-9]{1,5}(\.[0-9]{1,5}){3}")
WARN_DAYS, STOP_DAYS = 7, 14
TITLE = "F-Droid is behind Chromium's security fixes"


def pinned():
    with open(PIN) as f: text = f.read().strip()
    if not CODE.fullmatch(text): sys.exit(f"{PIN} should hold one version code, not {text!r}")
    return int(text)


def index(out):
    """F-Droid's index, checked the same way as in fetch_fdroid.py: its key signed entry.jar, which has the index's hash."""
    jar, idx = f"{out}/entry.jar", f"{out}/index-v2.json"
    fdroid.get(f"{fdroid.REPO}/entry.jar", jar)
    r = subprocess.run(["jarsigner", "-verify", "-strict", jar], capture_output=True, text=True)
    if "jar verified" not in r.stdout: sys.exit("entry.jar signature: " + r.stdout)
    certs = subprocess.run(["keytool", "-printcert", "-jarfile", jar], capture_output=True, text=True, check=True).stdout
    prints = [p.replace(":", "") for p in re.findall(r"SHA256: ([0-9A-F:]{95})", certs)]
    if prints != [fdroid.REPO_KEY]: sys.exit(f"entry.jar signer {prints} is not F-Droid's key")
    with zipfile.ZipFile(jar) as z: entry = json.loads(z.read("entry.json"))["index"]
    fdroid.get(fdroid.REPO + entry["name"], idx)
    if fdroid.sha256(idx) != entry["sha256"]: sys.exit("index hash mismatch")
    with open(idx) as f: return json.load(f)


def newest(idx):
    """F-Droid's newest arm64 version: its code, name and when it was added."""
    vs = [v for v in idx["packages"][fdroid.PKG]["versions"].values() if "arm64-v8a" in v["manifest"].get("nativecode", [])]
    v = max(vs, key=lambda v: v["manifest"]["versionCode"]); m = v["manifest"]
    if not CODE.fullmatch(str(m["versionCode"])) or not NAME.fullmatch(m["versionName"]): sys.exit(f"odd version in the index: {m['versionCode']!r} {m['versionName']!r}")
    return {"code": m["versionCode"], "name": m["versionName"], "added": v["added"] // 1000}


def number(name): return tuple(int(x) for x in name.split("."))


def behind(releases, name, now):
    """The newest Stable version, and for how many days there has been one newer than `name`."""
    rs = [(number(r["version"]), r["time"] / 1000) for r in releases if NAME.fullmatch(r["version"])]
    if not rs: sys.exit("Chromium's release list is empty")
    newer = [t for v, t in rs if v > number(name)]
    return {"stable": ".".join(map(str, max(rs)[0])), "days": round((now - min(newer)) / 86400, 1) if newer else 0}


def decide(ours, theirs, lag):
    return {"ours": ours, "fdroid": theirs, **lag, "update": theirs["code"] > ours,
            "level": "stop" if lag["days"] > STOP_DAYS else "warn" if lag["days"] > WARN_DAYS else "ok"}


def look(out):
    os.makedirs(out, exist_ok=True); theirs = newest(index(out)); path = f"{out}/releases.json"
    fdroid.get(RELEASES, path)
    with open(path) as f: releases = json.load(f)
    found = decide(pinned(), theirs, behind(releases, theirs["name"], time.time()))
    with open(f"{out}/found.json", "w") as f: json.dump(found, f, indent=1)
    print(json.dumps(found, indent=1))


def branch(f): return f"fdroid-{f['fdroid']['code']}"


def request_text(f):
    failed = "" if os.environ.get("LOOK", "success") == "success" else f"**This version failed in the daily check, either the check that it's F-Droid's own APK or our repackaging:** {run_url()}\n\n"
    return failed + f"""F-Droid has Chromium {f['fdroid']['name']} (version code {f['fdroid']['code']}). We build on {f['ours']}. The branch `{branch(f)}` changes `tools/fdroid-version` and nothing else: open a pull request from it that closes this issue. Chromium's newest Stable version for Android is {f['stable']}.

Before this can merge:

- [ ] `phone.yml`: the same version code, and release notes. The checks stay red until it matches.
- [ ] `OffScreen.kt`: the minified name of CompositorView's field for {f['fdroid']['name']}, in `SURFACE_CONTROL_FLAG`.
- [ ] `arm.yml` on the branch after that, with `keyboard` and with `drive`.
- [ ] An independent review.

Do its [release notes](https://chromereleases.googleblog.com/) name a security fix? Then it ships once the above is done, without waiting for Jason (December 31, 2026, #4). If not, it waits for them as usual."""


def issue_text(f):
    rule = ("**More than 14 days: don't use the browser for sites you're signed in to until F-Droid catches up** (Jason, December 31, 2026, #4). "
            "The app doesn't enforce this." if f["level"] == "stop" else "After 14 days, the browser isn't used for signed-in sites until F-Droid catches up (#4).")
    return f"Chromium's newest Stable version for Android is {f['stable']}. F-Droid has {f['fdroid']['name']}. There has been a newer Stable version than F-Droid's for {f['days']:.0f} days.\n\n{rule}\n\nThe daily check keeps this up to date, and closes it when F-Droid has caught up."


def run_url(): return "/".join(os.environ.get(k, "") for k in ("GITHUB_SERVER_URL", "GITHUB_REPOSITORY")) + "/actions/runs/" + os.environ.get("GITHUB_RUN_ID", "")


def gh(*a, text=None): return subprocess.run(["gh", *a], input=text, text=True, stdout=subprocess.PIPE, check=True).stdout.strip()


def git(*a): return subprocess.run(["git", "-C", ROOT, *a], stdout=subprocess.PIPE, text=True, check=True).stdout.strip()


def issues(title, state):
    """This workflow's own issues with that title. Anyone can open one that only looks like it."""
    got = gh("issue", "list", "--app", "github-actions", "--state", state, "--search", f'in:title "{title}"', "--json", "number,title,body")
    return [i for i in json.loads(got) if i["title"] == title]


def trusted(path):
    """What `look` found. That job read the network and ran a build, so only numbers are taken from it, and the rest is worked out here."""
    with open(path) as f: f = json.load(f)
    code, name, stable, days = f["fdroid"]["code"], f["fdroid"]["name"], f["stable"], f["days"]
    if type(code) is not int or not CODE.fullmatch(str(code)) or any(type(n) is not str or not NAME.fullmatch(n) for n in (name, stable)): sys.exit("found.json doesn't hold version numbers")
    if type(days) not in (int, float) or not math.isfinite(days) or not 0 <= days < 10000: sys.exit("found.json doesn't hold a number of days")
    return decide(pinned(), {"code": code, "name": name}, {"stable": stable, "days": days})


def report(path):
    f = trusted(path); name = f["fdroid"]["name"]
    if f["update"]: propose(f)
    mine = issues(TITLE, "open")
    if f["level"] == "ok":
        for i in mine: gh("issue", "close", str(i["number"]), "--comment", f"F-Droid has {name}, and there's been no newer Stable version for over {WARN_DAYS} days.")
    elif not mine: gh("issue", "create", "--title", TITLE, "--body-file", "-", text=issue_text(f))
    else:
        stopped = "More than 14 days:" in mine[0]["body"]
        gh("issue", "edit", str(mine[0]["number"]), "--body-file", "-", text=issue_text(f))
        if f["level"] == "stop" and not stopped: gh("issue", "comment", str(mine[0]["number"]), "--body", "F-Droid is now more than 14 days behind: don't use the browser for signed-in sites until it catches up.")


def propose(f):
    """A branch, and an issue that names it. Each is made if it isn't there, so a run that failed halfway is made up for the next day."""
    b, title = branch(f), f"Chromium {f['fdroid']['name']} from F-Droid"
    pulls = json.loads(gh("pr", "list", "--state", "all", "--head", b, "--json", "number,isCrossRepository"))
    if any(not p["isCrossRepository"] for p in pulls) or issues(title, "all"): return print(f"{b} is reported already")
    if not git("ls-remote", "--heads", "origin", f"refs/heads/{b}"):
        with open(PIN, "w") as x: x.write(f"{f['fdroid']['code']}\n")
        git("checkout", "-q", "-b", b)
        git("-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com", "commit", "-qm", title, "--", "tools/fdroid-version")
        git("push", "-q", "origin", b)
    print(gh("issue", "create", "--title", title, "--body-file", "-", text=request_text(f)))


def same():
    with open(f"{ROOT}/.github/workflows/phone.yml") as f: codes = set(re.findall(r"fetch_fdroid\.py \S+ (\d+)", f.read()))
    if codes != {str(pinned())}: sys.exit(f"phone.yml builds {sorted(codes)}, and tools/fdroid-version says {pinned()}")
    print("phone.yml builds", pinned())


if __name__ == "__main__":
    what = sys.argv[1] if len(sys.argv) > 1 else ""
    if what == "look": look(sys.argv[2])
    elif what == "report": report(sys.argv[2])
    elif what == "same": same()
    else: sys.exit(__doc__)

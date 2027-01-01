"""python3 tools/test_version_check.py: what the daily check decides, without the network."""
import contextlib, io, json, os, subprocess, tempfile, unittest
import version_check as v

DAY = 86400
RELEASES = [{"version": n, "time": t * DAY * 1000} for n, t in
            (("159.0.8154.112", 108), ("160.0.8195.60", 107), ("159.0.8154.81", 106), ("160.0.8195.35", 100), ("158.0.8127.125", 99))]


def package(code, name, abi="arm64-v8a"): return {"added": 5000, "manifest": {"versionCode": code, "versionName": name, "nativecode": [abi]}}


class Decisions(unittest.TestCase):
    def test_newest_is_by_code_and_arm64_only(self):
        idx = {"packages": {v.fdroid.PKG: {"versions": {"a": package(819503504, "160.0.8195.35"), "b": package(819506004, "160.0.8195.60"), "c": package(819506009, "160.0.8195.60", "x86_64")}}}}
        self.assertEqual(v.newest(idx), {"code": 819506004, "name": "160.0.8195.60", "added": 5})

    def test_odd_names_are_refused(self):
        idx = {"packages": {v.fdroid.PKG: {"versions": {"a": package(819503504, "160.0.8195.35$(id)")}}}}
        self.assertRaises(SystemExit, v.newest, idx)

    def test_an_older_branch_published_later_is_not_newer(self):
        self.assertEqual(v.behind(RELEASES, "160.0.8195.60", 120 * DAY), {"stable": "160.0.8195.60", "days": 0})

    def test_days_count_from_the_first_newer_release(self):
        more = RELEASES + [{"version": "161.0.1.2", "time": 115 * DAY * 1000}]
        self.assertEqual(v.behind(more, "160.0.8195.35", 120 * DAY), {"stable": "161.0.1.2", "days": 13})

    def test_levels(self):
        d = {"code": 819506004, "name": "160.0.8195.60"}
        for days, level in ((0, "ok"), (7, "ok"), (7.1, "warn"), (14, "warn"), (14.1, "stop")):
            self.assertEqual(v.decide(819506004, d, {"days": days, "stable": "x"})["level"], level)
        self.assertTrue(v.decide(819503504, d, {"days": 0})["update"])
        self.assertFalse(v.decide(819506004, d, {"days": 0})["update"])
        self.assertFalse(v.decide(819999904, d, {"days": 0})["update"])


class Reports(unittest.TestCase):
    """What would be sent to GitHub: a local repository as `origin`, and a stand-in for gh."""
    def setUp(self):
        t = tempfile.TemporaryDirectory(); self.addCleanup(t.cleanup); self.dir = t.name; self.sent, self.issues, self.pulls, self.broken = [], [], [], False
        origin, seed = f"{t.name}/origin.git", f"{t.name}/seed"
        self.git("init", "-q", "--bare", "-b", "main", origin); self.git("init", "-q", "-b", "main", seed); os.mkdir(f"{seed}/tools")
        with open(f"{seed}/tools/fdroid-version", "w") as f: f.write("819506004\n")
        self.git("-C", seed, "add", "."); self.git("-C", seed, "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-qm", "start"); self.git("-C", seed, "push", "-q", origin, "main")
        old = v.gh, v.ROOT, v.PIN; v.gh = self.gh
        def restore(): v.gh, v.ROOT, v.PIN = old
        self.addCleanup(restore); self.runs = 0

    def git(self, *a): return subprocess.run(["git", *a], check=True, stdout=subprocess.PIPE, text=True).stdout.strip()

    def gh(self, *a, text=None):
        if a[:2] == ("pr", "list"): return json.dumps(self.pulls)
        if a[:2] == ("issue", "list"):
            self.assertEqual(a[a.index("--app") + 1], "github-actions"); state = a[a.index("--state") + 1]
            return json.dumps([i for i in self.issues if state == "all" or i["state"] == state])
        if self.broken: raise subprocess.CalledProcessError(1, "gh")
        self.assertEqual(a[0], "issue"); self.sent.append((a, text))
        if a[1] == "create": self.issues.append({"number": len(self.issues) + 1, "title": a[a.index("--title") + 1], "body": text, "state": "open"})
        elif a[1] != "comment":
            one = next(i for i in self.issues if str(i["number"]) == a[2])
            if a[1] == "edit": one["body"] = text
            else: one["state"] = "closed"
        return "url"

    def run_report(self, **k):
        """One day's run, in its own fresh checkout. Returns what it sent."""
        found = {"ours": 819506004, "fdroid": {"code": 819506004, "name": "160.0.8195.60"}, "stable": "161.0.1.2", "days": 0, "update": False, "level": "ok", **k}
        self.runs += 1; v.ROOT = f"{self.dir}/run{self.runs}"; v.PIN = f"{v.ROOT}/tools/fdroid-version"; self.git("clone", "-q", f"{self.dir}/origin.git", v.ROOT)
        with open(f"{self.dir}/f.json", "w") as f: json.dump(found, f)
        before = len(self.sent)
        with contextlib.redirect_stdout(io.StringIO()): v.report(f"{self.dir}/f.json")
        return self.sent[before:]

    def branches(self): return self.git("-C", f"{self.dir}/origin.git", "for-each-ref", "--format=%(refname:short)").split()

    NEW = {"code": 825000104, "name": "161.0.1.2"}

    def test_nothing_to_say(self): self.assertEqual(self.run_report(), []); self.assertEqual(self.branches(), ["main"])

    def test_behind_opens_one_issue_and_says_when_to_stop(self):
        a = self.run_report(days=9); self.assertEqual([c[0][1] for c in a], ["create"]); self.assertNotIn("**More than 14", a[0][1])
        self.assertEqual([c[0][1] for c in self.run_report(days=15)], ["edit", "comment"])
        self.assertEqual([c[0][1] for c in self.run_report(days=16)], ["edit"])
        self.assertEqual([c[0][1] for c in self.run_report()], ["close"])

    def test_new_version_is_a_branch_and_one_issue(self):
        a = self.run_report(fdroid=self.NEW); self.assertEqual([c[0][1] for c in a], ["create"])
        self.assertIn("Chromium 161.0.1.2 from F-Droid", a[0][0]); self.assertIn("`fdroid-825000104`", a[0][1]); self.assertIn("We build on 819506004", a[0][1])
        self.assertEqual(self.branches(), ["fdroid-825000104", "main"])
        self.assertEqual(self.git("-C", f"{self.dir}/origin.git", "diff", "--name-only", "main", "fdroid-825000104"), "tools/fdroid-version")
        self.assertEqual(self.git("-C", f"{self.dir}/origin.git", "show", "fdroid-825000104:tools/fdroid-version"), "825000104")
        self.assertEqual(self.run_report(fdroid=self.NEW), [])
        self.issues[0]["state"] = "closed"; self.assertEqual(self.run_report(fdroid=self.NEW), [])

    def test_a_branch_nobody_was_told_about_is_reported_the_next_day(self):
        self.broken = True; self.assertRaises(subprocess.CalledProcessError, self.run_report, fdroid=self.NEW)
        self.assertEqual((self.branches(), self.issues), (["fdroid-825000104", "main"], []))
        self.broken = False; self.assertEqual([c[0][1] for c in self.run_report(fdroid=self.NEW)], ["create"])
        self.assertEqual(self.run_report(fdroid=self.NEW), [])

    def test_a_pull_request_from_the_branch_counts_and_one_from_a_fork_does_not(self):
        self.pulls = [{"number": 9, "isCrossRepository": False}]; self.assertEqual(self.run_report(fdroid=self.NEW), [])
        self.pulls = [{"number": 9, "isCrossRepository": True}]; self.assertEqual(len(self.run_report(fdroid=self.NEW)), 1)

    def test_no_downgrade_whatever_the_file_says(self):
        self.assertEqual(self.run_report(fdroid={"code": 810000004, "name": "158.0.8100.0"}, update=True, ours=1), []); self.assertEqual(self.branches(), ["main"])

    def test_what_the_file_says_about_us_is_not_used(self):
        self.assertEqual(len(self.run_report(fdroid=self.NEW, update=False, ours=999999999)), 1)
        self.assertEqual(self.run_report(days=3, level="stop"), [])
        self.assertIn("**More than 14", self.run_report(days=15, level="ok")[0][1])

    def test_no_link_or_mention_gets_through(self):
        for bad in ("@someone", "[x](https://example.com)", "https://example.com", "161.0.1.2 @someone", "161.0.1.2\n@someone"):
            # The fields that are used stop the run. The others, and ones nobody knows, are ignored.
            for k in ({"fdroid": {"code": bad, "name": "161.0.1.2"}}, {"fdroid": {"code": 825000104, "name": bad}}, {"stable": bad}, {"days": bad}):
                self.assertRaises(SystemExit, self.run_report, **{"fdroid": self.NEW, **k})
            self.issues = []; self.git("-C", f"{self.dir}/origin.git", "update-ref", "-d", "refs/heads/fdroid-825000104")
            sent = self.run_report(fdroid={**self.NEW, "added": bad, "more": bad}, days=9, ours=bad, update=bad, level=bad, more=bad)
            self.assertEqual(len(sent), 2); self.assertNotIn("someone", str(sent)); self.assertNotIn("example.com", str(sent))

    def test_odd_numbers_are_refused(self):
        for days in (float("nan"), float("inf"), -1, 1e9, True, None, "9"): self.assertRaises(SystemExit, self.run_report, days=days)
        for code in (True, 8195060040, 819506004.0, "819506004"): self.assertRaises(SystemExit, self.run_report, fdroid={"code": code, "name": "161.0.1.2"})


if __name__ == "__main__": unittest.main()

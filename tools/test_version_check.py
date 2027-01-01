"""python3 tools/test_version_check.py: what the daily check decides, without the network."""
import json, os, tempfile, unittest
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
    """What would be sent to GitHub, with gh replaced."""
    def run_report(self, found, open_issues=()):
        calls, real = [], v.gh
        def gh(*a, text=None, check=True):
            calls.append((a, text)); return json.dumps(list(open_issues)) if a[:2] == ("issue", "list") else "url"
        v.gh = gh
        try:
            with tempfile.TemporaryDirectory() as d:
                p = os.path.join(d, "f.json")
                with open(p, "w") as f: f.write(json.dumps(found))
                v.report(p)
        finally: v.gh = real
        return [c for c in calls if c[0][:2] != ("issue", "list")]

    def found(self, **k): return {"ours": 819506004, "fdroid": {"code": 819506004, "name": "160.0.8195.60"}, "stable": "161.0.1.2", "days": 0, "update": False, "level": "ok", **k}

    def test_nothing_to_say(self): self.assertEqual(self.run_report(self.found()), [])

    def test_issue_opens_once_and_says_when_to_stop(self):
        a = self.run_report(self.found(days=9, level="warn")); self.assertEqual(a[0][0][:2], ("issue", "create")); self.assertNotIn("**More than 14", a[0][1])
        old = [{"number": 5, "title": v.TITLE, "body": a[0][1]}]
        b = self.run_report(self.found(days=15, level="stop"), old); self.assertEqual([c[0][1] for c in b], ["edit", "comment"])
        old[0]["body"] = b[0][1]
        self.assertEqual([c[0][1] for c in self.run_report(self.found(days=16, level="stop"), old)], ["edit"])
        self.assertEqual([c[0][1] for c in self.run_report(self.found(), old)], ["close"])

    def test_only_version_numbers_get_through(self):
        self.assertRaises(SystemExit, self.run_report, self.found(stable="1; rm"))
        self.assertRaises(SystemExit, self.run_report, self.found(fdroid={"code": "819506004\nx", "name": "160.0.8195.60"}))


if __name__ == "__main__": unittest.main()

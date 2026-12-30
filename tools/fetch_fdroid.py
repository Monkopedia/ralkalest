#!/usr/bin/env python3
"""Fetch F-Droid's Chromium APK, trusting only F-Droid's signed index.

entry.jar is checked against F-Droid's published repo key, entry.json gives the
hash of index-v2.json, and the index gives the hash of the APK.
"""
import hashlib, json, os, re, subprocess, sys, time, zipfile

REPO = "https://f-droid.org/repo"
# Published at https://f-droid.org/docs/Release_Channels_and_Signing_Keys/
REPO_KEY = "43238D512C1E5EB2D6569F4A3AFBF5523418B82E0A3ED1552770ABB9A9C9CCAB"
PKG = "org.chromium.chrome.fdroid"


def get(url, path):
    print("GET", url, flush=True)
    if os.path.exists(path):
        os.remove(path)
    # f-droid.org sometimes stalls partway: give up on a slow connection and carry on from there with a new one.
    for attempt in range(12):
        r = subprocess.run(["curl", "-fsSL", "--connect-timeout", "20", "--speed-limit", "500000", "--speed-time", "20",
                            "-C", "-", "-w", "%{remote_ip} %{size_download} bytes at %{speed_download}/s\\n", "-o", path, url])
        if r.returncode == 0:
            return
        print(f"attempt {attempt + 1}: curl exit {r.returncode}", flush=True)
        time.sleep(5)
    sys.exit(f"couldn't download {url}")


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def main(out, version_code=None, abi=None):
    os.makedirs(out, exist_ok=True)
    jar = f"{out}/entry.jar"
    get(f"{REPO}/entry.jar", jar)
    r = subprocess.run(["jarsigner", "-verify", "-strict", jar], capture_output=True, text=True)
    if "jar verified" not in r.stdout:
        sys.exit("entry.jar signature: " + r.stdout)
    certs = subprocess.run(["keytool", "-printcert", "-jarfile", jar], capture_output=True, text=True, check=True).stdout
    prints = [p.replace(":", "") for p in re.findall(r"SHA256: ([0-9A-F:]{95})", certs)]
    if prints != [REPO_KEY]:
        sys.exit(f"entry.jar signer {prints} is not F-Droid's key")
    print("entry.jar signed by F-Droid's repo key")
    with zipfile.ZipFile(jar) as z:
        entry = json.loads(z.read("entry.json"))
    idx = f"{out}/index-v2.json"
    get(REPO + entry["index"]["name"], idx)
    if sha256(idx) != entry["index"]["sha256"]:
        sys.exit("index hash mismatch")
    pkgs = json.load(open(idx))["packages"]
    for name in sorted(p for p in pkgs if "chromium" in p or "cromite" in p):
        for v in pkgs[name]["versions"].values():
            m = v["manifest"]
            print("INDEX", name, m["versionName"], m["versionCode"], m.get("nativecode"),
                  v["file"]["size"], v["file"]["name"], "target", m["usesSdk"])
    if PKG not in pkgs:
        sys.exit(f"{PKG} is not in the index")
    vs = list(pkgs[PKG]["versions"].values())
    if version_code:
        vs = [v for v in vs if str(v["manifest"]["versionCode"]) == version_code]
    if abi:
        vs = [v for v in vs if abi in v["manifest"].get("nativecode", [])]
    v = max(vs, key=lambda v: v["manifest"]["versionCode"])
    apk = f"{out}/base.apk"
    get(REPO + v["file"]["name"], apk)
    got = sha256(apk)
    if got != v["file"]["sha256"]:
        sys.exit(f"APK hash {got} is not the index's {v['file']['sha256']}")
    print("APK sha256 matches the index:", got)
    print("index signer:", v["manifest"].get("signer"))
    print("src:", v.get("src", {}).get("name"))
    json.dump({"versionName": v["manifest"]["versionName"], "versionCode": v["manifest"]["versionCode"],
               "sha256": got}, open(f"{out}/base.json", "w"))


if __name__ == "__main__":
    main(*sys.argv[1:])

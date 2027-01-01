"""Our own build of Chromium's Java as a difference from F-Droid's APK, since the whole is 300 MB.

  app.py pack <F-Droid's base.apk> <our unsigned APK> <app.zst>
  app.py unpack <F-Droid's base.apk> <app.zst> <out.apk>      the same files again, aligned but not signed

zstd takes F-Droid's files as its dictionary, all in one row, and writes ours after them. It checks the result itself.
"""
import json, os, struct, subprocess, sys, tempfile, zipfile
MORE = ["--long=31", "--no-progress", "-q", "-f"]


def row(apk, out):
    """All files of an APK one after another, not compressed, behind a list of them."""
    with zipfile.ZipFile(apk) as z, open(out, "wb") as f:
        # By name in both, so that each finds its match. The signature isn't part of it.
        files = sorted((i for i in z.infolist() if not (i.filename.startswith("META-INF/") and i.filename.endswith((".SF", ".RSA", ".MF")))), key=lambda i: i.filename)
        head = json.dumps([[i.filename, i.file_size, i.compress_type] for i in files]).encode(); f.write(struct.pack("<I", len(head)) + head)
        for i in files: f.write(z.read(i))


def main():
    what, base, a, b = sys.argv[1:]
    with tempfile.TemporaryDirectory(dir=os.environ.get("RUNNER_TEMP")) as t:
        row(base, f"{t}/base")
        if what == "pack":
            row(a, f"{t}/ours"); subprocess.run(["zstd", "-19", "-T0", *MORE, f"--patch-from={t}/base", f"{t}/ours", "-o", b], check=True); print(os.path.getsize(b), "bytes"); return
        subprocess.run(["zstd", "-d", *MORE, f"--patch-from={t}/base", a, "-o", f"{t}/ours"], check=True)
        with open(f"{t}/ours", "rb") as f, zipfile.ZipFile(f"{t}/a.apk", "w") as z:
            for name, size, how in json.loads(f.read(struct.unpack("<I", f.read(4))[0])):
                i = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)); i.compress_type = how; i.external_attr = 0o644 << 16; z.writestr(i, f.read(size))
        tools = f"{os.environ['ANDROID_HOME']}/build-tools"; newest = max(os.listdir(tools), key=lambda v: [int(x) if x.isdigit() else 0 for x in v.split(".")])
        subprocess.run([f"{tools}/{newest}/zipalign", "-f", "-P", "16", "4", f"{t}/a.apk", b], check=True)


main()

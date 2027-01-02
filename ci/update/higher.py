"""higher.py <in.apk> <out.apk>: the same app with a version code that's one higher, still to be aligned and signed."""
import struct, sys, zipfile
CODE = 819506004; old, new = struct.pack("<I", CODE), struct.pack("<I", CODE + 1)
with zipfile.ZipFile(sys.argv[1]) as a, zipfile.ZipFile(sys.argv[2], "w") as b:
    for i in a.infolist():
        if i.filename.startswith("META-INF/") and i.filename.endswith((".SF", ".RSA", ".MF")): continue
        data = a.read(i)
        if i.filename == "AndroidManifest.xml": assert data.count(old) == 1; data = data.replace(old, new)
        n = zipfile.ZipInfo(i.filename, (1980, 1, 1, 0, 0, 0)); n.compress_type = i.compress_type; n.external_attr = 0o644 << 16; b.writestr(n, data)

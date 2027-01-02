"""Breaks something on purpose, so that the checks have something to notice: mutants.py crash|page"""
import sys
p = "ci/app/drive.py"; s = open(p).read()
if sys.argv[1] == "crash":
    a = '    time.sleep(3); new = crashed(); known.update(new);'; assert s.count(a) == 1
    s = s.replace(a, '''    if not sh("pidof " + P): front()
    kills.append(state); pid = sh("pidof " + P).split()[0]; how = "am crash " + P if len(kills) % 2 else "kill -SEGV " + pid; sh(how); print("CRASHED ON PURPOSE:", state, how, flush=True); time.sleep(3)
''' + a).replace("known = set()\n", "known = set(); kills = []\n")
    b = 'note(state, "no crash", not new, " ".join(new.values()))\n'; assert s.count(b) == 1
    s = s.replace(b, b + "    front(); time.sleep(6)\n"); open(p, "w").write(s)
else:
    for f, a in (("pink", "#f0f"), ("lazy", "#8df")):
        t = open(f"ci/site/{f}.html").read(); assert a in t, f; open(f"ci/site/{f}.html", "w").write(t.replace(a, "#0a0"))

"""Breaks something on purpose, so that the checks have something to notice: mutants.py crash|page"""
import sys
p = "ci/app/drive.py"; s = open(p).read()
if sys.argv[1] == "crash":
    a = '    time.sleep(3); new = crashed(); known.update(new);'; assert s.count(a) == 1
    s = s.replace(a, '''    for _ in range(4):
        if sh("pidof " + P): break
        front(); time.sleep(5)
    kills.append(state); pid = sh("pidof " + P).split()[0]; how = "am crash " + P if len(kills) % 2 else "kill -SEGV " + pid; sh(how); print("CRASHED ON PURPOSE:", state, how, flush=True); time.sleep(3)
''' + a).replace("known = set()\n", "known = set(); kills = []\n")
    b = 'note(state, "no crash", not new, " ".join(new.values()))\n'; assert s.count(b) == 1
    s = s.replace(b, b + "    sh(\"am force-stop \" + P); front(); time.sleep(10)\n"); open(p, "w").write(s)
elif sys.argv[1] == "stays":  # the AI's tab isn't closed after all
    a = 'if how == "closed by the AI": direct("close", tab=lost)'; assert s.count(a) == 1
    open(p, "w").write(s.replace(a, 'if how == "closed by the AI": pass'))
else:
    for f, a in (("pink", "#f0f"), ("lazy", "#8df")):
        t = open(f"ci/site/{f}.html").read(); assert a in t, f; open(f"ci/site/{f}.html", "w").write(t.replace(a, "#0a0"))

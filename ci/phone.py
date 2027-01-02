"""What drive.py and tilt.py both ask Android. Each takes the caller's [sh], which runs a command on the phone and returns what it says."""
import re, subprocess, sys, time

def choose(asked, known):
    """Stops on a name that doesn't exist. Otherwise a mistyped one would count as passed."""
    wrong = [name for name in asked if name not in known]
    if wrong: sys.exit(f"::error::There's no {' or '.join(wrong)} here, only: {' '.join(known)}")
    return asked or None

def crashes(sh, package):
    """Every crash of ours that Android still has on record, Java or native, by process id. Other apps crash too: the container's Bluetooth does by itself."""
    log = sh("logcat -b crash -d && echo read in full"); assert "read in full" in log, f"Android's record of crashes can't be read: {log[-300:]!r}"
    ours = re.escape(package) + r"(?::\S+)?"; found = {}
    # A native crash is told twice. The short line comes first and is there without the long report too, but it cuts the name to its last 15 letters.
    for what, pattern in (("Java", rf"Process: {ours}, PID: (\d+)"), ("native", rf"pid: (\d+), tid: \d+, name: .*>>> {ours} <<<"), ("native", rf"Fatal signal .* pid (\d+) \({re.escape(package[-15:])}\)")):
        for m in re.finditer(pattern, log): found.setdefault(m.group(1), f"{what}: {log[m.start():m.start() + 300]}")
    return found

def in_front(sh):
    """The package of the app in front, or nothing if Android names none."""
    for _ in range(5):
        m = re.search(r"topResumedActivity=ActivityRecord\{\S+ \S+ ([^/\s]+)/", sh("dumpsys activity activities"))
        if m: return m.group(1)
        time.sleep(1)
    return ""

def wipe(sh, package):
    """
    Stops the app and clears its data. Android then gives its old task a second to go, and after that kills the app's process, also if
    that has just started anew. Nothing starts it again, so this waits until the task is gone and then twice as long.
    """
    sh(f"input keyevent HOME; am force-stop {package}; pm clear {package}"); gone = 0
    for _ in range(40):
        time.sleep(.5); tasks, running = sh("am stack list"), sh("pidof " + package).strip()
        gone = gone + 1 if "taskId=" in tasks and package not in tasks and not running else 0
        if gone == 4: return
    raise RuntimeError(f"Android still has the app's old task or process after 20 s: {running} {tasks[-600:]}")

def box(node):
    """Where the screen has this: left, top, right and bottom. Nothing if it isn't there."""
    m = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node); return m and tuple(map(int, m.groups()))

def reach(line, text, swipe, tall):
    """
    Swipes until the thing with this text is there at its full height and has stopped moving. Returns its middle, or nothing and the reason.
    One swipe can stop anywhere, and a cut-off button may lie under Android's bar. [line] returns what the screen says of a text.
    """
    for n in range(6):
        if n: swipe(); time.sleep(1)
        at = box(line(text))
        for _ in range(5):
            if not at or at[3] - at[1] < tall - 2: break
            last, at = at, box(line(text))
            if at == last: return ((at[0] + at[2]) // 2, (at[1] + at[3]) // 2), ""
    return None, f"{text!r} wasn't all on the screen after {n} swipes. " + (f"Last it was at {at}, and it's {tall} high" if at else "Last there was nothing of it")

def share(image, colour):
    """How much of a picture has this colour. Nothing, if it's no picture."""
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", "-", "-vf", "scale=64:64,format=rgb24", "-frames:v", "1", "-f", "rawvideo", "-"], input=image, capture_output=True).stdout
    return sum(all(abs(a - b) < 24 for a, b in zip(raw[n:n + 3], colour)) for n in range(0, len(raw), 3)) / (64 * 64)

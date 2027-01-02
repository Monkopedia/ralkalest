#!/bin/bash
# run.sh <tests...>: each on a fresh start of the app. The exit code says whether all passed.
cd "$(dirname "$0")"; R=0; python3 -m http.server 18766 --bind 127.0.0.1 -d site >/dev/null 2>&1 &
for t in "$@"; do
  echo "== $t"; export OUT=/tmp/r/$t; mkdir -p $OUT; timeout 1500 python3 $t.py 2>&1 | tee $OUT/said.txt; adb logcat -b main,system,crash -d | gzip > $OUT/logcat.txt.gz
  # Red only with the reason, which GitHub also shows on the run's page.
  if grep -q "^FAIL\|^Traceback" $OUT/said.txt; then R=1; grep "^FAIL\|^[A-Za-z.]*Error" $OUT/said.txt | cut -c1-300 | sed "s/^/::error::$t: /"; fi
  if ! grep -q "ok; crashes: \[\]$" $OUT/said.txt; then R=1; echo "::error::$t: $(grep "ok; crashes" $OUT/said.txt || echo "it didn't get to its end")"; fi
done; exit $R

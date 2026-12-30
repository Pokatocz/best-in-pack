#!/bin/bash
# The in-game self-test on every loader and game version, in installs like the ones players have (tools/prodcheck.sh).
# Usage: gametests.sh [display]      – start it two or three times with other displays (:99, :97) and they share the work
# Tests the *-selftest.jar files of tools/releasejars.sh, also while those are still being built: first the newest game
# version of every file (with JEI or REI where there is one), then the oldest one. $WORK (default /tmp/bip-work):
# results.txt (one line per test), self/*.out (what was checked), shots/<loader>-<version>-<viewer>/ (screenshots).
# A test that is there with "OK" in results.txt is not run again; to repeat one, delete its folder in locks/.
ROOT=$(dirname "$(dirname "$(realpath "$0")")"); cd "$ROOT" || exit 1
export WORK=${WORK:-/tmp/bip-work} TESTDISPLAY=${1:-:99}
export SELFDIR=$WORK/self PRODSHARED=$WORK/shared PRODDIR=$WORK/prod${TESTDISPLAY#:}
RES=$WORK/results.txt; V=$(cat VERSION)
mkdir -p "$PRODDIR" "$WORK/shots" "$WORK/locks"
queue() { python3 - <<'PY'
import sys; sys.path.insert(0, "tools")
from targets import ERAS, FORGE, NEOFORGE, loaders_for
first, second = [], []
for name, _c, versions in reversed(ERAS):
    for l in loaders_for(name):
        known = {"forge": FORGE, "neoforge": NEOFORGE}.get(l)
        mcs = [v for v in versions if known is None or v in known]
        first.append((l, name, mcs[-1], "viewer"))
        if len(mcs) > 1: second.append((l, name, mcs[0], "none"))
for r in first + second: print(*r)
PY
}
one() {   # loader, era, game version, viewer or none
  local L=$1 E=$2 MC=$3 W=$4 T0=$(date +%s) VIEWER=none M=$SELFDIR/mods-$1-$3 EXTRA= O S
  if [ $W = viewer ]; then   # JEI, else REI, else without
    for VIEWER in jei rei none; do
      [ $VIEWER = none ] && break
      rm -rf $M; mkdir -p $M; python3 tools/testmods.py $L $MC $M $([ $VIEWER = rei ] && echo rei) > $M.txt 2>&1
      ls $M/*.jar >/dev/null 2>&1 && { EXTRA=$M; break; }
    done
  fi
  O=$SELFDIR/$L-$MC-$W.out
  SELFTEST=true tools/prodcheck.sh $L $MC $SELFDIR/BestInPack-$L-$E-$V-selftest.jar $EXTRA > $O 2>&1 < /dev/null
  echo "$L $MC $W ($VIEWER): $(tail -1 $O | cut -c1-150) | PASS $(grep -c PASS $O) FAIL $(grep -c 'FAIL ' $O) | $(( $(date +%s) - T0 )) s" >> $RES
  S=$WORK/shots/$L-$MC-$W; rm -rf $S; cp -r $PRODDIR/$L-$MC/screenshots $S 2>/dev/null
  tail -1 $O | grep -q ": OK (" && rm -rf $PRODDIR/$L-$MC $M
}
queue > $WORK/queue-$$.txt
while :; do
  left= ran=
  while read L E MC W <&3; do
    grep -q "^$L $MC $W .*: OK (" $RES 2>/dev/null && continue
    [ -d $WORK/locks/$L-$MC-$W ] && continue
    [ -f $SELFDIR/BestInPack-$L-$E-$V-selftest.jar ] || { left=1; continue; }
    mkdir $WORK/locks/$L-$MC-$W 2>/dev/null || continue
    one $L $E $MC $W; ran=1; break
  done 3< $WORK/queue-$$.txt
  [ -n "$ran" ] && continue
  [ -n "$left" ] && pgrep -f releasejars.sh >/dev/null || break
  sleep 15
done
rm -f $WORK/queue-$$.txt; echo "$TESTDISPLAY finished" >> $RES

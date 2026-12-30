#!/bin/bash
# Builds every file of a release, and the same with the self-test inside for the in-game tests.
# Usage: releasejars.sh [loader [era...]]      – no arguments: all loaders and eras (tools/targets.py)
# Needs Gradle 9 (GRADLE, GRADLE_FABRIC), Gradle 8 (GRADLE8, for the older Forge and NeoForge plugins) and the JDKs
# JAVA21_HOME and JAVA25_HOME. Output in $WORK (default /tmp/bip-work): release/*.jar, self/*-selftest.jar, build.log.
# builds/<loader>-<era>/build/libs keeps the release JAR, so tools/package.py can never pick up one with test code.
ROOT=$(dirname "$(dirname "$(realpath "$0")")"); cd "$ROOT" || exit 1
WORK=${WORK:-/tmp/bip-work}; OUT=$WORK/release; SELF=$WORK/self; LOG=$WORK/build.log; mkdir -p "$OUT" "$SELF"
V=$(cat VERSION)
GRADLE=${GRADLE:-gradle}; GRADLE_FABRIC=${GRADLE_FABRIC:-$GRADLE}; GRADLE8=${GRADLE8:-gradle}
JAVA21_HOME=${JAVA21_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}; JAVA25_HOME=${JAVA25_HOME:-/usr/lib/jvm/java-25-openjdk-amd64}
export CI=true   # ModDevGradle then uses the patched game as it is instead of decompiling and compiling it again
say() { echo "$*" | tee -a "$LOG"; }
eras() { python3 -c "import sys; sys.path.insert(0,'tools'); from targets import ERAS, loaders_for; print(' '.join(e[0] for e in ERAS if '$1' in loaders_for(e[0])))"; }
build() {   # folder, java home, gradle, extra arguments
  local D=$1 J=$2 G=$3; shift 3
  ( cd "$D" && rm -rf build/libs && JAVA_HOME=$J JAVA_TOOL_OPTIONS= timeout 2400 "$G" build --console=plain -x test "$@" > build.log 2>&1 )
}
one() {   # loader, era
  local L=$1 E=$2 D=builds/$1-$2 T0=$(date +%s) G=$GRADLE J=$JAVA21_HOME ok= JAR
  python3 tools/gen.py $L $E >/dev/null || { say "$L $E GEN-FAIL"; return; }
  [ $L = fabric ] && { G=$GRADLE_FABRIC; J=$JAVA25_HOME; }
  grep -qE "net.minecraftforge.gradle' version '\[6|net.neoforged.gradle.userdev" $D/build.gradle && G=$GRADLE8
  JAR=$D/build/libs/BestInPack-$L-$V.jar
  for try in 1 2; do build $D "$J" "$G" && [ -f $JAR ] && { ok=1; break; }; cp $D/build.log $D/build-$try.log; done   # a download can break off
  [ -n "$ok" ] || { say "$L $E BUILD-FAIL"; grep -E "error:|What went wrong" -A4 $D/build.log | head -20; return; }
  unzip -l $JAR | grep -q client/SmokeTest && { say "$L $E: TEST CODE IN THE RELEASE JAR"; return; }
  cp $JAR "$OUT/BestInPack-$L-$E-$V.jar"
  build $D "$J" "$G" -PwithSelfTest && unzip -l $JAR | grep -q client/SmokeTest || { say "$L $E SELFTEST-BUILD-FAIL"; return; }
  cp $JAR "$SELF/BestInPack-$L-$E-$V-selftest.jar.part" && mv "$SELF/BestInPack-$L-$E-$V-selftest.jar.part" "$SELF/BestInPack-$L-$E-$V-selftest.jar"
  rm -f $D/build/libs/*.jar; cp "$OUT/BestInPack-$L-$E-$V.jar" $JAR
  say "$L $E built in $(( $(date +%s) - T0 )) s"
}
LOADERS=${1:-"fabric neoforge forge"}; [ $# -gt 0 ] && shift
for L in $LOADERS; do for E in ${@:-$(eras $L)}; do one $L $E; done; done
say "finished: $LOADERS"

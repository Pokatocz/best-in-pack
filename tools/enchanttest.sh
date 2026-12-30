#!/bin/bash
# The choice of the best enchantments, and the keys in a long list of them, with enchantments made for this test: some that
# do not go together, one that hits two kinds of mobs, one that adds armor (tools/testdata/enchantments.json).
# Usage: enchanttest.sh <self-test jar for Fabric> [game version, 1.21 or newer; default 1.21.1]
#        (the JAR is built with -PwithSelfTest, see releasejars.sh)
# They come into the game as a mod without code. The checks are in SmokeTestEnchantments.java.
TOOLS=$(dirname "$(realpath "$0")"); JAR=$(realpath "$1"); MC=${2:-1.21.1}; W=${PRODDIR:-/tmp/prodcheck}/enchanttest; rm -rf "$W"; mkdir -p "$W/mods"
python3 - "$TOOLS/testdata/enchantments.json" "$W/mods/bestinpacktest.jar" $MC <<'PY'
import json, sys, zipfile
base = {"weight": 1, "max_level": 1, "min_cost": {"base": 1, "per_level_above_first": 0}, "max_cost": {"base": 50, "per_level_above_first": 0}, "anvil_cost": 1}
with zipfile.ZipFile(sys.argv[2], "w") as z:
    z.writestr("fabric.mod.json", json.dumps({"schemaVersion": 1, "id": "bestinpacktest", "version": "1", "name": "Best in Pack Test"}))
    data = open(sys.argv[1]).read()
    game = tuple(int(x) for x in sys.argv[3].split("."))
    if game >= (1, 21, 2): data = data.replace("minecraft:generic.", "minecraft:")
    if game >= (26, 2): data = data.replace('"type": "minecraft:allay"', '"minecraft:entity_type": "minecraft:allay"').replace('"type": "minecraft:zombie"', '"minecraft:entity_type": "minecraft:zombie"')
    if game >= (26, 3): data = data.replace('"condition": ', '"type": ')
    for name, e in json.loads(data).items():
        z.writestr("data/bestinpacktest/enchantment/%s.json" % name, json.dumps(dict(base, description={"text": name.replace("_", " ").title()}, **e)))
PY
SELFTEST=true SELFTEST_ARGS="-Dbestinpack.packtest=true -Dbestinpack.enchanttest=true" "$TOOLS/prodcheck.sh" fabric $MC "$JAR" "$W/mods"

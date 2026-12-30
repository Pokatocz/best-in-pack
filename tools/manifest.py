"""List the JARs in dist/ for an upload to CurseForge: writes a manifest for buildkit/publish_jars.py (pokato-mods).
Usage: manifest.py [out.json]      – default dist/manifest.json; the changelog is this version's part of CHANGELOG.md.
Then:  CURSEFORGE_TOKEN=... python3 <pokato-mods>/buildkit/publish_jars.py dist/manifest.json --dry   (and without --dry)"""
import json, os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from targets import ERAS, FORGE, NEOFORGE, loaders_for

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VERSION = open(os.path.join(ROOT, "VERSION")).read().strip()
PROJECT = 1733311
NAMES = {"forge": "Forge", "fabric": "Fabric", "neoforge": "NeoForge"}


def changelog():
    text = open(os.path.join(ROOT, "CHANGELOG.md"), encoding="utf-8").read()
    m = re.search(r"^## %s\b[^\n]*\n(.*?)(?=^## |\Z)" % re.escape(VERSION), text, re.S | re.M)
    if not m: raise SystemExit("CHANGELOG.md has no part for " + VERSION)
    return m.group(1).strip() + "\n"


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "dist", "manifest.json")
    entries, missing = [], []
    for loader in ("forge", "fabric", "neoforge"):
        known = {"forge": FORGE, "neoforge": NEOFORGE}.get(loader)
        for name, _compile, versions in ERAS:
            if loader not in loaders_for(name): continue
            mcs = [v for v in versions if known is None or v in known]   # Forge skipped a few game versions
            shown = mcs[0] if len(mcs) == 1 else "%s–%s" % (mcs[0], mcs[-1])
            file = "BestInPack-%s-%s-%s.jar" % (loader, name, VERSION)
            src = os.path.join(ROOT, "dist", file)
            if not os.path.isfile(src): missing.append(file)
            both = loader == "forge" and "1.20.1" in mcs   # NeoForge for 1.20.1 is a Forge fork and takes the Forge file
            entries.append({"id": "%s-%s" % (loader, name), "mod_id": "bestinpack", "project": PROJECT, "src": src, "name": file,
                            "display": "Best in Pack %s – %s %s%s" % (VERSION, NAMES[loader], shown, " (also NeoForge 1.20.1)" if both else ""),
                            "mc": mcs, "loaders": [NAMES[loader]] + (["NeoForge"] if both else []), "env": ["Client"], "java": None,
                            "fabric_api": loader == "fabric", "changelog": changelog()})
    if missing: raise SystemExit("not in dist/: " + ", ".join(missing))
    json.dump(entries, open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("%d files in %s" % (len(entries), out))


if __name__ == "__main__":
    main()

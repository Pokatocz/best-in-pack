"""Download the newest file of Modrinth projects for a loader + game version into a folder (next to what is there).
Usage: modrinth.py <loader> <mc> <dir> <project>...   – prints one line per project; "no <project> ..." when there is none."""
import json, os, sys, urllib.parse, urllib.request
loader, mc, out = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(out, exist_ok=True)
UA = {"User-Agent": "bestinpack-test"}
for proj in sys.argv[4:]:
    q = "https://api.modrinth.com/v2/project/%s/version?game_versions=%s&loaders=%s" % (
        proj, urllib.parse.quote('["%s"]' % mc), urllib.parse.quote('["%s"]' % loader))
    vs = json.load(urllib.request.urlopen(urllib.request.Request(q, headers=UA)))
    if not vs:
        print("no", proj, "for", loader, mc); continue
    f = [x for x in vs[0]["files"] if x.get("primary")] or vs[0]["files"]
    with urllib.request.urlopen(urllib.request.Request(f[0]["url"], headers=UA)) as r, open(os.path.join(out, f[0]["filename"]), "wb") as o:
        o.write(r.read())
    print(proj, f[0]["filename"])

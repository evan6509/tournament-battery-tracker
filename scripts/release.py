"""Validate a manifest version against already published releases."""
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

android = "{http://schemas.android.com/apk/res/android}"
semver = re.compile(r"v?(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})")
def version(s):
    m = semver.fullmatch(s)
    return tuple(map(int,m.groups())) if m else None

manifest = ET.parse("AndroidManifest.xml").getroot()
name=manifest.attrib[android+"versionName"]
code=int(manifest.attrib[android+"versionCode"])
v=version(name)
assert v and not name.startswith("v") and code>0, "Manifest needs a stable X.Y.Z version and a positive versionCode"
if sys.argv[1]=="version":
    print(name)
elif sys.argv[1]=="validate":
    pages=json.loads(Path(sys.argv[2]).read_text())
    for page in pages:
        for rel in page:
            older=version(rel["tag_name"])
            if older is not None and not rel.get("draft") and not rel.get("prerelease"):
                assert v>older, "Version must be higher than every stable release"
                prior=re.search(r"<!-- battery-version-code: (\d+) -->",rel.get("body") or "")
                assert prior is not None and code>int(prior.group(1)), "Build code must be higher than every stable release"
    notes=Path(f".github/release-notes/v{name}.md").read_text()
    assert f"<!-- battery-version-code: {code} -->" in notes, "Release notes must record matching build code"
else:
    raise SystemExit("Use version or validate")

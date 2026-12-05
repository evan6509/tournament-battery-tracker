"""Plan the next stable APK without modifying tracked version files in Git."""
import argparse
import json
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ANDROID = "http://schemas.android.com/apk/res/android"
NAME, CODE = (f"{{{ANDROID}}}versionName", f"{{{ANDROID}}}versionCode")
STABLE = re.compile(r"v(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})\.(0|[1-9][0-9]{0,4})")
CODE_NOTE = re.compile(r"<!-- battery-version-code: (\d+) -->")
SHA_NOTE = re.compile(r"<!-- battery-source-sha: ([0-9a-f]{40}) -->")
SHA = re.compile(r"[0-9a-f]{40}")
def version(tag):
    m = STABLE.fullmatch(tag)
    return tuple(map(int,m.groups())) if m else None

def plan(pages, base_name, base_code, commit):
    if not SHA.fullmatch(commit):
        raise ValueError("Expected a full Git commit SHA")
    base = version("v" + base_name)
    if base is None or not 0 < base_code <= 2100000000:
        raise ValueError("Invalid baseline Android version")
    prior = []
    reserved = set()
    published = False
    for page in pages:
        for rel in page:
            tag = rel.get("tag_name","")
            v = version(tag)
            if v is None: continue
            reserved.add(v)
            if rel.get("draft") or rel.get("prerelease"): continue
            body = rel.get("body") or ""
            target = SHA_NOTE.search(body)
            if (target and target.group(1) == commit) or rel.get("target_commitish") == commit:
                published = True
            note = CODE_NOTE.search(body)
            if note is None:
                raise ValueError(f"{tag} is missing the Android versionCode marker")
            code = int(note.group(1))
            if not 0 < code <= 2100000000:
                raise ValueError(f"{tag} has an invalid Android versionCode")
            prior.append((v,code,tag))
    if published: return None
    if prior:
        latest = max(prior)
        high = max(latest[0], base)
        v = (*high[:2],high[2]+1)
        code = max(base_code, max(x[1] for x in prior))+1
        previous = latest[2]
    else:
        v,code,previous=base,base_code,""
    while v in reserved: v=(*v[:2],v[2]+1)
    name = ".".join(map(str,v))
    if version("v"+name) is None or code > 2100000000:
        raise ValueError("Version limit reached")
    return {"tag":"v"+name,"version":name,"code":code,"previous":previous}

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("releases",type=Path)
    parser.add_argument("commit")
    parser.add_argument("--plan-only",action="store_true")
    parser.add_argument("--output",type=Path)
    args=parser.parse_args()
    manifest=Path("AndroidManifest.xml")
    tree=ET.parse(manifest)
    root=tree.getroot()
    p=plan(json.loads(args.releases.read_text()),root.attrib[NAME],int(root.attrib[CODE]),args.commit)
    if p is None:
        print("This commit already has a stable release.")
        if args.output:
            with args.output.open("a") as out: print("skip=true",file=out)
        return
    print(f"Planned {p['tag']} (Android build {p['code']})")
    if args.output:
        with args.output.open("a") as out:
            for key,val in p.items(): print(f"{key}={val}",file=out)
    if not args.plan_only:
        ET.register_namespace("android",ANDROID)
        root.set(NAME,p["version"])
        root.set(CODE,str(p["code"]))
        tree.write(manifest,encoding="utf-8",xml_declaration=True)

if __name__=="__main__":
    try: main()
    except ValueError as e: sys.exit(str(e))

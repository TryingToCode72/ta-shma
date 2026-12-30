"""Describes a release to the app (Update.java).
Usage: update_json.py <gradle output-metadata.json> <apk> <release tag> <what's new file>"""
import hashlib, json, sys

meta, apk, tag, notes = sys.argv[1:]
built = json.load(open(meta))["elements"][0]
data = open(apk, "rb").read()
print(json.dumps({
    "code": built["versionCode"],
    "name": built["versionName"],
    "tag": tag,
    "size": len(data),
    "sha256": hashlib.sha256(data).hexdigest(),
    "notes": open(notes, encoding="utf-8").read().strip(),
}, ensure_ascii=False, indent=1))

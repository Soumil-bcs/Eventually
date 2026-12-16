#!/usr/bin/env bash
# Builds the browser extension from the web app's files: one zip for Chrome and Edge, one for Firefox.
# Usage: extension/package.sh <output folder>
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"; root="$here/.."; out="${1:-$root/site/downloads}"
mkdir -p "$out"; out="$(cd "$out" && pwd)"; work="$(mktemp -d)"
cp "$here"/{manifest.json,background.js,ext.js} "$work/"
cp "$root/site/app/"{app.js,app.css,match.js} "$work/"
cp "$root/site/app/icon-192.png" "$work/icon-128.png"; cp "$root/site/app/icon-180.png" "$work/icon-48.png"
sed -e 's#<link rel="manifest"[^>]*>##' -e 's#<link rel="icon"[^>]*>##' -e 's#<link rel="apple-touch-icon"[^>]*>##' \
    -e 's#<script src="match.js"></script>#<script src="match.js"></script><script src="ext.js"></script>#' \
    "$root/site/app/index.html" > "$work/popup.html"
(cd "$work" && rm -f "$out/eventually-chrome.zip" && zip -qr "$out/eventually-chrome.zip" .)
python3 - "$work/manifest.json" <<'PY'
import json,sys
p=sys.argv[1]; m=json.load(open(p))
m["background"]={"scripts":["match.js","background.js"]}
m["browser_specific_settings"]={"gecko":{"id":"eventually@soumil-bcs.github.io","strict_min_version":"121.0"}}
json.dump(m,open(p,"w"),indent=2)
PY
(cd "$work" && rm -f "$out/eventually-firefox.zip" && zip -qr "$out/eventually-firefox.zip" .)
rm -rf "$work"; ls -la "$out"/eventually-*.zip

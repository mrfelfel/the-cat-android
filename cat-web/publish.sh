#!/usr/bin/env bash
# Publish the Cat tab's page to the server, so every installed app downloads it
# instead of waiting for a new APK.
#
#   ./publish.sh                 # build, zip, drop into the prod volume
#   ./publish.sh --check         # only verify what cr0.ir is serving now
#   DEST=/some/dir ./publish.sh  # a different target directory
#
# Why a script and not three remembered commands: the archive must be written
# byte-for-byte as uploaded (the manifest's digest is what the app compares),
# and it must land in the directory the running telesrv reads — writing to the
# pod's per-pod `state` emptyDir publishes a page that vanishes on the next roll.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
DEST=${DEST:-/var/lib/telesrv/catpage-storage}
MANIFEST=${MANIFEST:-https://cr0.ir/catpage/api/bundle}

manifest() { curl -fsS --max-time 20 "$MANIFEST"; }

if [[ "${1:-}" == "--check" ]]; then
  echo "serving now:"
  manifest | python3 -m json.tool
  exit 0
fi

echo "→ building the page"
(cd "$HERE" && npm run build >/dev/null)

if [[ ! -f "$HERE/dist/index.html" ]]; then
  echo "dist/index.html missing — the build did not produce a shell" >&2
  exit 1
fi

# The shell references its hashed bundle by name; a zip that lost it is a blank
# tab with no way back, which is the one failure the app's bundle guard exists
# to prevent. Refuse here rather than publish something Adopt will reject.
BUNDLE=$(grep -oE 'assets/index-[A-Za-z0-9_-]+\.js' "$HERE/dist/index.html" | head -1)
if [[ -z "$BUNDLE" || ! -f "$HERE/dist/$BUNDLE" ]]; then
  echo "index.html does not name a bundle that exists ($BUNDLE)" >&2
  exit 1
fi

STAMP=$(date +%s)
ZIP="$DEST/cat-page-$STAMP.zip"

echo "→ writing $ZIP"
mkdir -p "$DEST"
# Copy the tree in its shipped shape: index.html beside assets/. `zip -r dir`
# prefixes every member with "dist/", which the app's lookup then cannot find.
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
cp -R "$HERE/dist/." "$TMP/"
(cd "$TMP" && zip -qr "$ZIP" .)

WANT=$(shasum -a 256 "$ZIP" | awk '{print $1}')
echo "→ uploaded sha256 $WANT"

# A publish is only real if cr0.ir's manifest names this digest. The pod reads
# the directory on boot; a running pod that has not restarted keeps serving the
# previous archive until it does, so say which of the two states this is.
echo "→ waiting for the manifest to name it (the pod must reload)"
for _ in $(seq 1 30); do
  GOT=$(manifest 2>/dev/null | python3 -c 'import json,sys;print(json.load(sys.stdin).get("digest",""))' 2>/dev/null || true)
  if [[ "$GOT" == "$WANT" ]]; then
    echo "✓ cr0.ir now serves this build"
    exit 0
  fi
  sleep 2
done

echo "✗ wrote $ZIP but cr0.ir still serves ${GOT:-nothing}"
echo "  The archive is in place; it goes live when the pod reloads (restart or roll)."
echo "  Verify afterwards with: $0 --check"

#!/usr/bin/env bash
# Publish the Cat tab's page to the server, so every installed app downloads it
# instead of waiting for a new APK.
#
#   ./publish.sh                 # build, zip, upload to the prod pod
#   ./publish.sh --check         # only verify what cr0.ir is serving now
#   ./publish.sh --local         # write into a directory on this machine
#   DEST=/some/dir ./publish.sh --local
#
# Why a script and not three remembered commands: the archive must be written
# byte-for-byte as uploaded (the manifest's digest is what the app compares),
# and it must land in the directory the running telesrv reads — writing to the
# pod's per-pod `state` emptyDir publishes a page that vanishes on the next roll.
#
# Upload path: the archive is pushed over SSH and copied into the pod with
# `kubectl exec`, because the volume is a local-path PV on the node and is not
# reachable from this machine. Doing it this way keeps the published bytes
# identical to the ones the local sha256 covers; streaming through a pipe into
# `kubectl exec` would still be byte-exact, but then a dropped connection
# leaves a half-written file where the loader picks the newest zip by mtime.
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
DEST=${DEST:-/var/lib/telesrv/catpage-storage}
MANIFEST=${MANIFEST:-https://cr0.ir/catpage/api/bundle}
# Where the upload lands before it is moved into the volume. /tmp on the node
# is writable by the SSH user; the volume itself is root-owned.
HOST=${CAT_PAGE_HOST:-catroomdev@62.220.127.238}
NAMESPACE=${CAT_PAGE_NAMESPACE:-the-cat-prod}
POD_SELECTOR=${CAT_PAGE_POD_SELECTOR:-app.kubernetes.io/name=telesrv}
CONTAINER=${CAT_PAGE_CONTAINER:-telesrv}
LOCAL=0

manifest() { curl -fsS --max-time 20 "$MANIFEST"; }

if [[ "${1:-}" == "--check" ]]; then
  echo "serving now:"
  manifest | python3 -m json.tool
  exit 0
fi
if [[ "${1:-}" == "--local" ]]; then
  LOCAL=1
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
NAME="cat-page-$STAMP.zip"
ZIP="$DEST/$NAME"
mkdir -p "$DEST"
echo "→ zipping"
# Copy the tree in its shipped shape: index.html beside assets/. `zip -r dir`
# prefixes every member with "dist/", which the app's lookup then cannot find.
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
cp -R "$HERE/dist/." "$TMP/"
# Same rewrite copy-to-android.cjs applies for the APK: a module script carries
# CORS and module-resolution rules the WebView's synthetic origin has no reason
# to satisfy, and the bundle is a single IIFE either way. Publishing the build's
# raw shell would ship a page nobody ran.
python3 - "$TMP/index.html" <<'PY'
import re, sys
p = sys.argv[1]
s = open(p, encoding='utf-8').read()
s = re.sub(r'<script type="module" crossorigin src="([^"]+)"></script>',
           r'<script defer src="\1"></script>', s)
open(p, 'w', encoding='utf-8').write(s)
PY
(cd "$TMP" && zip -qr "$ZIP" .)

WANT=$(shasum -a 256 "$ZIP" | awk '{print $1}')
echo "→ sha256 $WANT"

if [[ "$LOCAL" == "1" ]]; then
  echo "→ written $ZIP"
  KEEP=1
else
  KEEP=0
  # The volume is a local-path PV on the node, so it is reachable only through
  # the pod. Upload to the node's /tmp first, then move it into the volume from
  # inside the pod: a pipe straight into the volume would put a partial file
  # there if the connection dropped, and the loader takes the newest zip by
  # mtime, so a truncated one would win.
  POD=$(ssh -o ConnectTimeout=20 "$HOST" \
    "k3s kubectl -n $NAMESPACE get pods -l $POD_SELECTOR -o jsonpath='{.items[0].metadata.name}'")
  [[ -n "$POD" ]] || { echo "no pod matched $POD_SELECTOR in $NAMESPACE" >&2; exit 1; }

  echo "→ uploading to $HOST:/tmp/$NAME"
  ssh -o ConnectTimeout=20 "$HOST" "cat > /tmp/$NAME" < "$ZIP"

  echo "→ moving into $DEST on $POD"
  ssh -o ConnectTimeout=20 "$HOST" \
    "k3s kubectl -n $NAMESPACE cp /tmp/$NAME $POD:$DEST/$NAME -c $CONTAINER && rm -f /tmp/$NAME"

  # The copy must be the same bytes; if it is not, the app would download an
  # archive whose digest never matches the manifest and refresh forever.
  REMOTE=$(ssh -o ConnectTimeout=20 "$HOST" \
    "k3s kubectl -n $NAMESPACE exec $POD -c $CONTAINER -- sha256sum $DEST/$NAME 2>/dev/null | cut -d' ' -f1")
  if [[ "$REMOTE" != "$WANT" ]]; then
    echo "copy is not byte-exact (remote ${REMOTE:-nothing})" >&2
    exit 1
  fi
  echo "→ verified in place"
fi

[[ "$KEEP" == "1" ]] || rm -f "$ZIP"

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

#!/usr/bin/env bash
# The Cat — one-shot release APK build for the CAFE BAZAAR flavor (macOS).
#
#   scripts/release-apk-bazaar.sh             build + sign + verify BOTH flavors
#   scripts/release-apk-bazaar.sh --arm       only the ARM-only (small) build
#   scripts/release-apk-bazaar.sh --fat       only the all-ABIs build
#   scripts/release-apk-bazaar.sh --arm --brand=vibe
#                                             Vibe brand pack, store build only
#   scripts/release-apk-bazaar.sh --skip-build   re-sign existing APKs only
#                                                (combine with --arm/--fat)
#
# Produces, per selected ABI flavor, a store build AND a dev build:
#   dist/TheCat-<version>-Bazaar-ZeroHub.apk      (afat: all 4 ABIs)
#   dist/TheCat-<version>-Bazaar-ARM-ZeroHub.apk  (aarm: armeabi-v7a + arm64-v8a,
#                                                  ~19 MB smaller)
#   dist/TheCat-<version>-DEV-Bazaar[-ARM]-ZeroHub.apk
# With --brand=<id> only the store build is produced, named after the brand:
#   dist/Vibe-<version>-Bazaar-ARM-ZeroHub.apk
#
# The two store files share a versionCode and keystore, so either installs over
# the other in place. The DEV build is a different applicationId
# (com.thecat.messenger.dev), talks to the dev server on :30098, and installs
# alongside the store app rather than replacing it.
#
# This is the same flow as scripts/release-apk.sh, pointed at
# :TMessagesProj_AppBazaar instead of the standalone flavor. The Bazaar flavor
# is the one with Poolakey / Cafe Bazaar in-app billing; the standalone one
# keeps the Google/invoice path. applicationId and keystore are shared.
#
# Environment quirks this script papers over:
#   - ~/.gradle/gradle.properties may point at a dead SOCKS proxy -> disabled via -D
#   - dl.google.com is unreachable from some networks -> Aliyun mirror init script
#   - Gradle's own signing step has produced unsigned APKs under disk pressure
#     -> we ALWAYS re-sign the output with apksigner and verify before shipping

set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

# --- Config (kept in sync with gradle.properties) ---
# Release signing credentials live in ~/.gradle/gradle.properties (kept OUT of the
# repo), so fall back there when the project gradle.properties omits them.
prop() {
    local v=""
    v="$(grep "^$1=" gradle.properties 2>/dev/null | head -1 | cut -d= -f2-)"
    if [ -z "$v" ] && [ -f "$HOME/.gradle/gradle.properties" ]; then
        v="$(grep "^$1=" "$HOME/.gradle/gradle.properties" 2>/dev/null | head -1 | cut -d= -f2-)"
    fi
    printf '%s' "$v"
}
VERSION="$(prop APP_VERSION_NAME)"
KEY_ALIAS="$(prop RELEASE_KEY_ALIAS)"
KEY_PASS="$(prop RELEASE_KEY_PASSWORD)"
STORE_PASS="$(prop RELEASE_STORE_PASSWORD)"

SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
APKSIGNER="$SDK/build-tools/36.0.0/apksigner"
APKANALYZER="$SDK/cmdline-tools/latest/bin/apkanalyzer"
NDK_DIR="$SDK/ndk/27.2.12479018"
KEYSTORE="TMessagesProj/config/release.keystore"
OUT_DIR="dist"
APK_DIR="TMessagesProj_AppBazaar/build/outputs/apk"
# flavor -> output file (store build)
declare -A OUT_NAME=(
    [afat]="TheCat-${VERSION}-Bazaar-ZeroHub.apk"
    [aarm]="TheCat-${VERSION}-Bazaar-ARM-ZeroHub.apk"
)
# flavor -> output file (dev build, separate applicationId + icon)
declare -A OUT_NAME_DEV=(
    [afat]="TheCat-${VERSION}-DEV-Bazaar-ZeroHub.apk"
    [aarm]="TheCat-${VERSION}-DEV-Bazaar-ARM-ZeroHub.apk"
)

fail() { echo "ERROR: $*" >&2; exit 1; }
step() { echo; echo "==> $*"; }

# --- Flavor selection: default both; --arm / --fat narrow it; --brand=<id>
#     picks a brand pack (ARM store build only, like the standalone script) ---
FLAVORS=(afat aarm)
SKIP_BUILD=0
WITH_DEV=1
BRAND=""
for arg in "$@"; do
    case "$arg" in
        --arm)        FLAVORS=(aarm) ;;
        --fat)        FLAVORS=(afat) ;;
        --brand=*)    BRAND="${arg#--brand=}" ;;
        --skip-build) SKIP_BUILD=1 ;;
        *) fail "Unknown option: $arg (use --arm, --fat, --brand=<id>, --skip-build)" ;;
    esac
done

GRADLE_EXTRA=()
if [ -n "$BRAND" ]; then
    # A brand ships as the ARM store build; there is no branded dev-server APK.
    FLAVORS=(aarm)
    WITH_DEV=0
    [ -f "brands/$BRAND/brand.json" ] || fail "No brand pack at brands/$BRAND/brand.json"
    [ -d "brands/$BRAND/build/res" ] \
        || fail "brands/$BRAND/build/res missing — run: python3 scripts/brand-assets.py brands/$BRAND"
    BRAND_META="$(PYTHONUNBUFFERED=1 python3 -I -c "
import json,sys
d=json.load(open(sys.argv[1]))
print(d['name_en']); print(d['application_id'])" "brands/$BRAND/brand.json")"
    BRAND_NAME="$(printf '%s' "$BRAND_META" | sed -n 1p)"
    BRAND_APPID="$(printf '%s' "$BRAND_META" | sed -n 2p)"
    GRADLE_EXTRA+=("-Pbrand=$BRAND")
    OUT_NAME=(
        [aarm]="${BRAND_NAME}-${VERSION}-Bazaar-ARM-ZeroHub.apk"
        [afat]="${BRAND_NAME}-${VERSION}-Bazaar-ZeroHub.apk"
    )
    OUT_NAME_DEV=(
        [aarm]="${BRAND_NAME}-${VERSION}-DEV-Bazaar-ARM-ZeroHub.apk"
        [afat]="${BRAND_NAME}-${VERSION}-DEV-Bazaar-ZeroHub.apk"
    )
fi

# JDK: Gradle 8.11 supports Java 17..23 — newer (e.g. Homebrew openjdk 27
# after a brew upgrade) breaks :buildSrc config. Honor RELEASE_JAVA_HOME,
# else scan candidates and take the first whose major version is 17..23.
jdk_major() {
    "$1/bin/java" -version 2>&1 | sed -n 's/.*version "\([0-9][0-9]*\).*/\1/p' | head -1
}
JAVA_HOME="${RELEASE_JAVA_HOME:-}"
if [ -z "$JAVA_HOME" ]; then
    for cand in /opt/homebrew/opt/openjdk@21 /opt/homebrew/opt/openjdk \
                /opt/homebrew/Cellar/openjdk/* /Library/Java/JavaVirtualMachines/*/Contents/Home; do
        [ -x "$cand/bin/java" ] || continue
        ver="$(jdk_major "$cand")"
        if [ -n "$ver" ] && [ "$ver" -ge 17 ] && [ "$ver" -le 23 ]; then
            JAVA_HOME="$cand"
            break
        fi
    done
fi
if [ -z "$JAVA_HOME" ]; then
    JAVA_HOME="$(/usr/libexec/java_home 2>/dev/null || true)"
    ver="$(jdk_major "$JAVA_HOME")"
    if [ -n "$ver" ] && [ "$ver" -gt 23 ]; then
        fail "java_home JDK is $ver but Gradle 8.11 needs <= 23 (set RELEASE_JAVA_HOME)"
    fi
fi
[ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ] || fail "No JDK found (set RELEASE_JAVA_HOME)"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# Dead SOCKS proxy in ~/.gradle/gradle.properties breaks every download.
GRADLE_FLAGS=(-DsocksProxyHost= -DsocksProxyPort=)

# --- Preflight ---
step "Preflight"
[ -x "$JAVA_HOME/bin/java" ] || fail "JDK not found at $JAVA_HOME (set RELEASE_JAVA_HOME)"
"$JAVA_HOME/bin/java" -version 2>&1 | head -1

[ -d "$SDK/platforms/android-36" ] || fail "Platform android-36 missing (sdkmanager 'platforms;android-36')"
[ -d "$SDK/build-tools/36.0.0" ]   || fail "Build-tools 36.0.0 missing"
[ -x "$APKSIGNER" ]                || fail "apksigner missing at $APKSIGNER"
[ -d "$NDK_DIR" ]                  || fail "NDK 27.2.12479018 missing"
[ -f "$KEYSTORE" ]                 || fail "Keystore missing: $KEYSTORE"
[ -f TMessagesProj/lib/jlatexmath/jlatexmath/build.gradle ] \
    || fail "Submodules not initialized — run: git submodule update --init --recursive"

echo "sdk.dir=$SDK" > local.properties

# Gradle cannot reach dl.google.com on some networks; route Google Maven
# through the Aliyun mirror via a user-level init script (idempotent).
if ! curl -sI -m 5 https://dl.google.com/dl/android/maven2/ >/dev/null 2>&1; then
    MIRROR="$HOME/.gradle/init.d/google-mirror.gradle"
    if [ ! -f "$MIRROR" ]; then
        step "Installing Aliyun Google-Maven mirror (dl.google.com unreachable)"
        mkdir -p "$HOME/.gradle/init.d"
        cat > "$MIRROR" <<'EOF'
// Auto-added by scripts/release-apk.sh: dl.google.com unreachable here.
def aliyunGoogle = { repos ->
    try {
        repos.maven { m -> m.name = 'aliyun-google-mirror'
            m.url = 'https://maven.aliyun.com/repository/google' }
    } catch (Throwable ignored) {}
}
settingsEvaluated { settings ->
    try { settings.pluginManagement.repositories.gradlePluginPortal() } catch (Throwable ignored) {}
    aliyunGoogle(settings.pluginManagement.repositories)
    try { aliyunGoogle(settings.dependencyResolutionManagement.repositories) } catch (Throwable ignored) {}
}
allprojects { project ->
    aliyunGoogle(project.buildscript.repositories)
    aliyunGoogle(project.repositories)
}
EOF
        echo "    wrote $MIRROR"
    fi
fi

# Disk pressure corrupted Gradle's signing once; warn before starting.
FREE_KB="$(df -Pk "$REPO_ROOT" | awk 'NR==2{print $4}')"
if [ "$FREE_KB" -lt $((5 * 1024 * 1024)) ]; then
    fail "Less than 5 GB free on the build volume ($((FREE_KB / 1024 / 1024)) GB) — clean up first"
fi

# --- Build ---
# task name helpers, one pair per flavor:
#   afat -> assembleAfatStoreBazaar  + assembleAfatDevBazaar
#   aarm -> assembleAarmStoreBazaar  + assembleAarmDevBazaar
cap_of() { echo "$(tr '[:lower:]' '[:upper:]' <<< "${1:0:1}")${1:1}"; }
GRADLE_TASKS=()
for flavor in "${FLAVORS[@]}"; do
    cap="$(cap_of "$flavor")"
    GRADLE_TASKS+=(":TMessagesProj_AppBazaar:assemble${cap}StoreBazaar")
    if [ "$WITH_DEV" = 1 ]; then
        GRADLE_TASKS+=(":TMessagesProj_AppBazaar:assemble${cap}DevBazaar")
    fi
done

if [ "$SKIP_BUILD" = 1 ]; then
    step "Skipping build (--skip-build)"
    for flavor in "${FLAVORS[@]}"; do
        [ -f "$APK_DIR/${flavor}Store/bazaar/app.apk" ] \
            || fail "No APK at $APK_DIR/${flavor}Store/bazaar/app.apk — run without --skip-build first"
        if [ "$WITH_DEV" = 1 ]; then
            [ -f "$APK_DIR/${flavor}Dev/bazaar/app.apk" ] \
                || fail "No APK at $APK_DIR/${flavor}Dev/bazaar/app.apk — run without --skip-build first"
        fi
    done
else
    step "Building ${GRADLE_TASKS[*]}"
    ./gradlew "${GRADLE_TASKS[@]}" "${GRADLE_EXTRA[@]}" "${GRADLE_FLAGS[@]}"
fi

# --- Sign + verify each selected flavor (always re-sign; Gradle's signature is not trusted) ---
mkdir -p "$OUT_DIR"
sign_and_copy() { # <variant-dir> <output file> <label>
    local src="$APK_DIR/$1/bazaar/app.apk"
    local out="$OUT_DIR/$2"
    [ -f "$src" ] || fail "Build produced no APK at $src"

    step "Signing $3 with $KEYSTORE (alias: $KEY_ALIAS)"
    local signed
    signed="$(mktemp -t thecat-bazaar-apk).apk"
    "$APKSIGNER" sign \
        --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
        --ks-pass "pass:$STORE_PASS" --key-pass "pass:$KEY_PASS" \
        --out "$signed" "$src"
    cp "$signed" "$src"
    rm -f "$signed"

    step "Verifying $3"
    "$APKSIGNER" verify --verbose --print-certs "$src" | grep -E \
        'Verifies$|Verified using v[123] scheme|certificate DN|key size' \
        || fail "Verification failed: $src"

    if [ -n "$BRAND" ]; then
        local got_id
        got_id="$("$APKANALYZER" manifest application-id "$src" 2>/dev/null | tr -d '[:space:]')"
        [ "$got_id" = "$BRAND_APPID" ] \
            || fail "$src applicationId is '$got_id', expected '$BRAND_APPID' (brand $BRAND)"
        echo "    brand=$BRAND appId=$got_id"
    fi

    cp "$src" "$out"
    echo "DONE  $(du -h "$out" | cut -f1)  ->  $out"
}

for flavor in "${FLAVORS[@]}"; do
    sign_and_copy "${flavor}Store" "${OUT_NAME[$flavor]}"     "Bazaar $flavor"
    if [ "$WITH_DEV" = 1 ]; then
        sign_and_copy "${flavor}Dev" "${OUT_NAME_DEV[$flavor]}" "Bazaar $flavor DEV"
    fi
done

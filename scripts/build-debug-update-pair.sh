#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
VERSION_FILE="$REPO_ROOT/version.properties"
OUT_DIR="$REPO_ROOT/build/debug-update-pair"
APK_SOURCE="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
DEBUG_PACKAGE="knitipka.frogreader.debug"
DEVICE_UPDATES_DIR="/sdcard/Android/data/${DEBUG_PACKAGE}/files/debug-updates"

INSTALL_V1=false
PUSH_V2=false
ADB_SERIAL=""

usage() {
    cat <<EOF
Usage: $(basename "$0") [options]

Builds a pair of locally signed debug APKs (v1 and v2 with debug.code + 1) to test
the full in-app update flow on a real device or emulator without touching GitHub
or mutating version.properties.

Options:
  --install-v1      Install v1 APK onto the connected adb device (adb install -r)
  --push-v2         Push v2 APK to ${DEVICE_UPDATES_DIR}
  --deploy          Shorthand for --install-v1 --push-v2
  -s <serial>       Target a specific adb device serial
  -h, --help        Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --install-v1) INSTALL_V1=true; shift ;;
        --push-v2) PUSH_V2=true; shift ;;
        --deploy) INSTALL_V1=true; PUSH_V2=true; shift ;;
        -s)
            if [[ $# -lt 2 ]]; then
                echo "Error: -s requires a device serial" >&2
                exit 1
            fi
            ADB_SERIAL="$2"
            shift 2
            ;;
        -h|--help) usage; exit 0 ;;
        *)
            echo "Unknown option: $1" >&2
            usage >&2
            exit 1
            ;;
    esac
done

if [[ ! -f "$VERSION_FILE" ]]; then
    echo "Error: version.properties not found at $VERSION_FILE" >&2
    exit 1
fi

if [[ -z "${JAVA_HOME:-}" && -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]]; then
    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
fi

BACKUP_FILE="$(mktemp)"
cp "$VERSION_FILE" "$BACKUP_FILE"

restore_version_properties() {
    if [[ -f "$BACKUP_FILE" ]]; then
        cp "$BACKUP_FILE" "$VERSION_FILE"
        rm -f "$BACKUP_FILE"
    fi
}
trap restore_version_properties EXIT INT TERM

V1_CODE="$(awk -F= '$1=="debug.code"{print $2}' "$VERSION_FILE" | tr -d '[:space:]')"
V1_NAME="$(awk -F= '$1=="debug.name"{sub(/^debug\.name=/, ""); print}' "$VERSION_FILE" | tr -d '\r')"

if [[ -z "$V1_CODE" || ! "$V1_CODE" =~ ^[0-9]+$ ]]; then
    echo "Error: Could not parse integer debug.code from $VERSION_FILE" >&2
    exit 1
fi

V2_CODE="$((V1_CODE + 1))"
if [[ "$V1_NAME" =~ ^(.*[^0-9])([0-9]+)$ ]]; then
    V2_NAME="${BASH_REMATCH[1]}$((BASH_REMATCH[2] + 1))"
else
    V2_NAME="${V1_NAME} (v${V2_CODE})"
fi

mkdir -p "$OUT_DIR"
V1_APK="$OUT_DIR/FrogReader-debug-v${V1_CODE}.apk"
V2_APK="$OUT_DIR/FrogReader-debug-v${V2_CODE}.apk"

echo "==> Building v1 debug APK (debug.code=${V1_CODE}, debug.name='${V1_NAME}')..."
(cd "$REPO_ROOT" && ./gradlew :app:assembleDebug)
cp "$APK_SOURCE" "$V1_APK"

echo "==> Temporarily bumping debug.code to ${V2_CODE} (debug.name='${V2_NAME}')..."
awk -v v2code="$V2_CODE" -v v2name="$V2_NAME" '
    BEGIN { FS="=" }
    $1=="debug.code" { print "debug.code=" v2code; next }
    $1=="debug.name" { print "debug.name=" v2name; next }
    { print }
' "$BACKUP_FILE" > "$VERSION_FILE"

echo "==> Building v2 debug APK (debug.code=${V2_CODE}, debug.name='${V2_NAME}')..."
(cd "$REPO_ROOT" && ./gradlew :app:assembleDebug)
cp "$APK_SOURCE" "$V2_APK"

restore_version_properties
trap - EXIT INT TERM

echo ""
echo "Built debug update pair cleanly (version.properties restored):"
echo "  v1: $V1_APK"
echo "  v2: $V2_APK"

adb_cmd() {
    if [[ -n "$ADB_SERIAL" ]]; then
        adb -s "$ADB_SERIAL" "$@"
    else
        adb "$@"
    fi
}

if [[ "$INSTALL_V1" == true ]]; then
    echo ""
    echo "==> Installing v1 onto device..."
    adb_cmd install -r "$V1_APK"
fi

if [[ "$PUSH_V2" == true ]]; then
    echo ""
    echo "==> Pushing v2 to ${DEVICE_UPDATES_DIR}..."
    adb_cmd shell mkdir -p "$DEVICE_UPDATES_DIR"
    adb_cmd push "$V2_APK" "${DEVICE_UPDATES_DIR}/$(basename "$V2_APK")"
fi

if [[ "$INSTALL_V1" == false && "$PUSH_V2" == false ]]; then
    echo ""
    echo "Next steps to test on a connected device:"
    echo "  adb install -r \"$V1_APK\""
    echo "  adb shell mkdir -p \"$DEVICE_UPDATES_DIR\""
    echo "  adb push \"$V2_APK\" \"${DEVICE_UPDATES_DIR}/$(basename "$V2_APK")\""
    echo "Then launch FrogReader Debug -> Settings -> Updates."
fi

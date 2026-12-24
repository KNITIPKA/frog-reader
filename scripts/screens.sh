#!/bin/sh
# Render real app screens on this Mac, no phone needed. See docs/ui-verification.md.
# Usage: scripts/screens.sh [all|library,stats,book,...] [Midnight|Light|Beige|Dusk|all]
set -eu
cd "$(dirname "$0")/.."
: "${JAVA_HOME:=/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
export JAVA_HOME
theme="${2:-Midnight}"
[ "$theme" = all ] && theme='*'
./gradlew -q -PabiFilter=arm64-v8a :app:testDebugUnitTest -Pscreens="${1:-all}" \
    --tests "com.example.frogreader.screens.${theme}ScreensTest"
ls -d app/build/screens/*/

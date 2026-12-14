#!/usr/bin/env bash
# Builds the browser version and serves it to this Mac and to phones on the same Wi-Fi.
#   web/serve.sh               build, then serve on port 8138 with config.js (your Firebase project)
#   web/serve.sh --emulator    the same, but against the local Firebase emulators
#                              (firebase emulators:start --only database,auth --project demo-puttogether)
#   add --no-build to serve the last build
# Stop with Ctrl+C. macOS may ask once whether python3 may accept incoming connections: allow it.
set -euo pipefail
cd "$(dirname "$0")/.."

build=1
flags=()
for arg in "$@"; do
    case "$arg" in
        --no-build) build=0 ;;
        --emulator) flags+=(--emulator) ;;
        *) echo "Unknown option: $arg" >&2; exit 2 ;;
    esac
done

if [[ $build == 1 ]]; then
    # Same recipe as the Android build on this Mac: Android Studio's JDK, and IPv4 for downloads.
    export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:--Djava.net.preferIPv4Stack=true}"
    ./gradlew :web:wasmJsBrowserDistribution --console=plain -q
fi

dist=web/build/dist/wasmJs/productionExecutable
port=8138
ip=$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null || echo localhost)
echo
echo "  On this Mac:              http://localhost:$port"
echo "  On a phone (same Wi-Fi):  http://$ip:$port"
echo "  Room links work too:      http://localhost:$port/r/ABCDEF"
echo
exec python3 web/devserver.py "$dist" --port "$port" "${flags[@]+"${flags[@]}"}"

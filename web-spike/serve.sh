#!/usr/bin/env bash
# Builds the web test and serves it to phones and laptops on the same Wi-Fi.
#   web-spike/serve.sh          build, then serve on port 8137
#   web-spike/serve.sh --no-build
# Stop with Ctrl+C. macOS may ask once whether python3 may accept incoming connections: allow it.
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ "${1:-}" != "--no-build" ]]; then
    # Same recipe as the Android build on this Mac: Android Studio's JDK, and IPv4 for downloads.
    export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:--Djava.net.preferIPv4Stack=true}"
    ./gradlew :web-spike:wasmJsBrowserDistribution --console=plain -q
fi

dist=web-spike/build/dist/wasmJs/productionExecutable
port=8137
ip=$(ipconfig getifaddr en0 2>/dev/null || ipconfig getifaddr en1 2>/dev/null || echo localhost)
echo
echo "  On this Mac:          http://localhost:$port"
echo "  On a phone (same Wi-Fi): http://$ip:$port"
echo "  Add ?bench to start the benchmark straight away, ?pieces=1000 for a bigger puzzle."
echo
exec python3 -m http.server "$port" --bind 0.0.0.0 --directory "$dist"

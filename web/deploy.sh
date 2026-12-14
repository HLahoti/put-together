#!/usr/bin/env bash
# Builds the browser version and uploads it to Cloudflare Pages (free plan).
#   web/deploy.sh               build, then deploy to the "puttogether" Pages project
#   web/deploy.sh --no-build    deploy the last build
# Needs web/src/wasmJsMain/resources/config.js (see web/README.md) and a one-time
# `npx wrangler login`. Set PAGES_PROJECT to deploy to a different Pages project.
set -euo pipefail
cd "$(dirname "$0")/.."

project="${PAGES_PROJECT:-puttogether}"
build=1
for arg in "$@"; do
    case "$arg" in
        --no-build) build=0 ;;
        *) echo "Unknown option: $arg" >&2; exit 2 ;;
    esac
done

if [[ ! -f web/src/wasmJsMain/resources/config.js ]]; then
    echo "web/src/wasmJsMain/resources/config.js is missing: copy config.example.js and fill it in (web/README.md)." >&2
    exit 1
fi

if [[ $build == 1 ]]; then
    export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
    export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:--Djava.net.preferIPv4Stack=true}"
    ./gradlew :web:wasmJsBrowserDistribution --console=plain -q
fi

# Stage only what the site serves: no source map, no example config.
dist=web/build/dist/wasmJs/productionExecutable
stage=web/build/deploy
rm -rf "$stage"
mkdir -p "$stage"
rsync -a --exclude '*.map' --exclude 'config.example.js' "$dist/" "$stage/"

export NODE_OPTIONS="${NODE_OPTIONS:---dns-result-order=ipv4first}"
export WRANGLER_HIDE_BANNER=true
# --branch main: production, whatever git branch this is built from.
npx --yes wrangler pages deploy "$stage" --project-name "$project" --branch main --commit-dirty=true

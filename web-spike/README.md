# Web spike: can option A work?

A throwaway browser test of the web plan's option A: Compose Multiplatform on
Wasm, using the same `:core` engine as the Android app. It answers three
questions before anything real is built:

1. **Same pieces?** Does a browser cut bit-identical pieces and starting
   layouts to Android? Every player cuts their own copy from the room's spec,
   so this must hold or rooms break.
2. **Fast enough?** Can a phone browser draw and drag 500 pieces (the online
   maximum) smoothly?
3. **Small enough?** Is the download acceptable for "tap a link and join"?

It has no Firebase, no photo import and no rooms. It shows a drawn landscape
cut into pieces that you can drag, snap and zoom, plus a stats panel.

## Run it

```sh
web-spike/serve.sh            # builds, then serves on port 8137 to your Wi-Fi
```

It prints two addresses: one for this Mac and one for phones on the same
Wi-Fi. macOS may ask once whether `python3` may accept incoming connections;
allow it. Stop it with Ctrl+C.

URL options: `?bench` starts the benchmark once loaded, and `?pieces=1000`
starts with a bigger puzzle.

## What to try on each device

- **The green line** should say "✓ Pieces and layout identical to Android".
  If it says MISMATCH, take a screenshot: that's the most important result.
- **Drag pieces with one finger**, and drop one next to its neighbour to see it snap.
- **Pinch to zoom and pan** on empty table. Check that the browser itself
  doesn't zoom the page or scroll it.
- **Tap "Run benchmark"** (8 s), with 500 and then 1000 pieces.
- **Take a screenshot of the panel**: it holds every number, plus the browser
  version.

The browser needs WebAssembly GC: Chrome or Edge 119+, Firefox 120+, Safari
18.2+ (iOS 18.2+). Older browsers get a message saying so instead of a blank page.

## Results so far (14 Dec 2026, run by Claude on this Mac)

| | Chromium 160 (headless) | WebKit 27.2 (Safari's engine) | WebKit, iPhone 15 viewport | Android emulator Chrome 133 |
| --- | --- | --- | --- | --- |
| Pieces and layout identical to Android | ✓ | ✓ | ✓ | ✓ |
| Playable after opening the page | 1.2–1.5 s | 1.1–1.2 s | 1.1–1.2 s | 2.1–2.5 s |
| Benchmark, 494 pieces | 60 fps (p95 17 ms) | 60 fps (p95 18 ms) | 60 fps (p95 18 ms) | 60 fps* |
| Benchmark, 972 pieces | 34 fps (software GL) | 60 fps (p95 17 ms) | 60 fps | n/a |
| Mouse drag picks up and moves a piece | ✓ | ✓ | n/a | n/a |
| Touch drag (real `adb input swipe`) | n/a | n/a | n/a | ✓ |

\* The headless emulator can't display WebGL at all (a bare WebGL page stays
blank too), so its frame rate says nothing about phones. The page's own report
still showed the pieces matching Android, the board loading and touch dragging working.

Also:
- `:core`'s 31 tests (frozen geometry and starting layout, convergence,
  online session) pass on the JVM and on Wasm in Node.
- Firefox wasn't run: its headless build wouldn't start on this Mac.

**Download** (production build): 2.9 MB with brotli, 3.6 MB gzip.

| File | Brotli |
| --- | --- |
| Skia graphics engine (`*.wasm`, the large one) | 2.3 MB |
| The app plus Compose (`*.wasm`, the small one) | 0.5 MB |
| `spike.js` | 0.08 MB |

Static hosts compress automatically, and browsers cache it after the first visit.

**On real devices (14 Dec 2026):** everything works in the Mac's browser and
in Chrome on a Galaxy A56: dragging, snapping, pinch zoom and the benchmark.
**Verdict: option A passes; go ahead with phase 1.** Still worth checking
before launch: a real iPhone (Safari 18.2+) and Firefox.

## Findings for the real build

- **Fonts.** Compose fetches a fallback font from `fonts.gstatic.com` for
  symbols (✓ ▾) that its default font lacks. The real app should bundle its
  fonts, so the page never calls Google's servers and works offline.
- **Sprite building runs on the browser's single main thread.** It pauses every
  24 pieces so the progress line can paint. For big puzzles on slow phones, a
  Web Worker with OffscreenCanvas could take it off the main thread.
- **The Android sprite code ports almost line for line to Skia**
  (`SpriteAtlas.kt` against `PieceSprites.kt`), which is what a shared
  `PieceRenderer` interface needs.
- **`:core` needed only small changes for Wasm:**
  - `TreeMap` in `OpLog` became a sorted key list.
  - `sortedSetOf` in `BoardState` became a sorted, de-duplicated list.
  - `SecureRandom` became an `expect`/`actual` pair (`crypto.getRandomValues` in browsers).
  - `System.nanoTime` became `Random`.
  - `String(CharArray)` became `concatToString()`.
  - Tests moved from JUnit to `kotlin.test`.

## Deleting it

Remove `include(":web-spike")` from `settings.gradle.kts` and delete this
folder. Keep the `:core` multiplatform changes: the real web build needs them,
and Android builds unchanged.

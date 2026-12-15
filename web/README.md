# Put Together in the browser

The browser version is the whole app, for people without an Android phone: solo
puzzles from your own photos or the samples, a library that keeps your progress,
hosting rooms and joining them, "Keep a copy" and settings. Browser and Android
players share rooms: either can host, and the other joins with the code or by
opening `https://<site>/r/CODE`.

An "Android app" button on the home screen (the Android robot, beside
Settings; just the robot on phones) tells browser players about the app. It
opens a card with a download link to the latest APK on GitHub Releases and a
link to the install steps in the main README. Its addresses are
`AppConfig.Online.APK_URL` and `INSTALL_HELP_URL`; the Android app doesn't show
the button.

It uses the same puzzle engine (`:core`), the same screens and view models
(`:ui`: home, new puzzle, play, lobby, room, settings) and the same Firebase
database and rules as the Android app. Only the parts
that touch the platform are written separately for the browser (see
[How it fits together](#how-it-fits-together)).

Browsers need WebAssembly GC: Chrome or Edge 119+, Firefox 120+, Safari 18.2+
(iOS 18.2+). Older browsers see a message saying so instead of a blank page.
If the app fails while starting, the page shows the error (and the browser's
details) on its dark background instead of going white, so a screenshot says
what went wrong. Once the first screen is drawn, errors stay in the console.

**Safari 27.2 workaround.** Safari 27.2 (Mac and iPhone, and so every iPhone
browser) can pass zeros or NaN instead of numbers through Skiko's JavaScript
forwarders to Skia once it has optimised them (WebKit bug 329421, JetBrains
CMP-10986). Skia then refuses to make blurs or images ("Can't wrap nullptr"),
and the page used to stay white. `webpack.config.d/safari-skiko-forwarders.js`
rewrites every forwarder in the bundle so its call sits in a `try` block, which
Safari doesn't mis-optimise; the build fails if it finds none to rewrite. Remove
it once a shipped Safari has the WebKit fix. Playwright's WebKit doesn't have the
bug, so check real Safari when touching this.

## Try it locally

Against the local Firebase emulators (no Firebase project needed):

```sh
firebase emulators:start --only database,auth --project demo-puttogether    # terminal 1
web/serve.sh --emulator                                                     # terminal 2
./gradlew :app:installDebug -PfirebaseEmulatorHost=10.0.2.2                 # optional: Android emulator
adb reverse tcp:9000 tcp:9000 && adb reverse tcp:9099 tcp:9099              # ...and this, see below
```

Open `http://localhost:8138` and host a room, or join one hosted in the Android
emulator at `http://localhost:8138/r/CODE`. The `adb reverse` line matters
after the app has left a room: the database emulator tells clients its address
is 127.0.0.1, and the Android SDK reconnects there, which inside the emulator is
the emulated phone itself. Without it, hosting or joining again times out with
"Couldn't reach rooms". Real Firebase isn't affected. `serve.sh` also prints an address for phones on the same Wi-Fi.
Add `--no-build` to serve the last build without rebuilding.

Against your real Firebase project: create `config.js` (step 2 below), then
run `web/serve.sh` without `--emulator`.

## Putting it online (free)

The site is static files, so any static host works. These steps use
Cloudflare Pages: its free plan has no bandwidth limit, and it serves the
`_redirects` and `_headers` files in `src/wasmJsMain/resources/`.

1. **Register a web app in Firebase.** Firebase console → Project settings →
   Your apps → Add app → Web (</>). Give it a nickname. You don't need Firebase
   Hosting. Copy the `firebaseConfig` values it shows.

2. **Create `web/src/wasmJsMain/resources/config.js`** from `config.example.js`
   next to it, and paste in those values. If `databaseURL` is missing, copy it
   from the top of the console's Realtime Database page (it's also
   `firebase_url` in `app/google-services.json`); a database outside the US,
   such as asia-southeast1, ends in `.firebasedatabase.app`. The file is gitignored. The values aren't
   secret (the database rules protect the data, as with
   `google-services.json`), but they belong to your project.

3. **Create a free Cloudflare account**, then log in once: `npx wrangler login`.

4. **Create the Pages project** (once):

   ```sh
   npx wrangler@3 pages project create puttogether --production-branch main
   ```

   Use wrangler 3 for this step. Wrangler 4 tries to set the folder up as a
   Worker instead, which needs an account-wide `workers.dev` name.

   Then **build and deploy**, now and after every change:

   ```sh
   web/deploy.sh
   ```

   It builds, leaves out the source map and the example config, and uploads to
   the `puttogether` project as production, whatever git branch you're on.
   The site is live at `https://puttogether.pages.dev`; each deploy also gets
   its own preview address.

5. **Point the Android app at it.** `AppConfig.Online.WEB_URL` (in
   `ui/src/commonMain/.../config/AppConfig.kt`) holds the site's address, and
   takes effect with the next Android release. "Share code" then sends:

   ```
   Let's do a jigsaw together in Put Together!
   Join room ABC DEF: https://puttogether.pages.dev/r/ABCDEF
   ```

   The link opens the room in the app if it's installed, and on the website
   otherwise. With `WEB_URL` empty, Android shares just the code.

6. **Room links open the app (Android App Links).** The app claims
   `https://<webHost>/r/…` (`manifestPlaceholders["webHost"]` in
   `app/build.gradle.kts`), and Android checks that claim against
   `src/wasmJsMain/resources/.well-known/assetlinks.json`, which lists the
   SHA-256 fingerprint of the release signing certificate. A tapped link opens
   Together with the code filled in, and joins at once if the player has a
   name. A link that arrives while the player is in a room leaves them there:
   only the room's own Leave step leaves a room.
   - To read the fingerprint from a signed APK:
     `apksigner verify --print-certs app-release.apk` (in the SDK's build-tools).
   - To check the site: Google's
     [asset links checker](https://developers.google.com/digital-asset-links/tools/generator),
     or on a device `adb shell pm get-app-links com.harshlahoti.puttogether`
     (should say `verified`).
   - Debug builds are signed with a debug key, so their links aren't verified
     and open the website. Release builds open the app.

7. **Optional: your own domain.** Add it in the Pages project under Custom
   domains. Set `WEB_URL`, `webUrl` in `config.js` and `webHost` in
   `app/build.gradle.kts` to it. Keep serving `assetlinks.json` there.
   (`webUrl` is the base of the links that browser players share; it defaults
   to the address the page was opened from.)

Nothing needs changing in the database rules or in Firebase Authentication:
browser players sign in anonymously, just like the app. If sign-in ever fails
with `auth/unauthorized-domain`, add the site's domain under Authentication →
Settings → Authorized domains.

### Free-plan limits to keep in mind

Every player, in the app or in a browser, holds one database connection while
in a room. The Spark plan allows **100 at once** across all rooms; see
`SETUP.md` for the other limits. A browser player downloads or uploads a room's
picture once, just as an app player does. Solo puzzles never touch Firebase:
the browser keeps them in its own storage (IndexedDB), and asks the browser to
keep that storage even when space runs low.

## Download size

A first visit downloads about **4.5 MB** over the network (the join-only
version measured 4.4 MB on `puttogether.pages.dev` with Cloudflare's brotli);
browsers cache it after that. Sizes by file for the full app, compressed locally
at maximum settings:

| File | Raw | Brotli | Gzip |
| --- | --- | --- | --- |
| Skia graphics engine (the large `*.wasm`) | 7.4 MB | 2.4 MB | 3.0 MB |
| App, Compose and Firebase glue (the small `*.wasm`) | 3.9 MB | 0.97 MB | 1.3 MB |
| `puttogether.js` (including the Firebase JS SDK) | 1.2 MB | 0.19 MB | 0.24 MB |
| Fonts (Roboto ×3, Roboto Mono) | 0.43 MB | 0.22 MB | 0.26 MB |
| **Total** | **13 MB** | **≈3.8 MB** | **≈4.8 MB** |

The fonts are bundled so the page never fetches anything from Google's font
servers. The `.wasm` files have content-hash names, so `_headers` lets browsers
cache them permanently; `config.js` is re-checked on every visit.

## How it fits together

```
core/            puzzle engine, board, sync, SHA-256. Kotlin Multiplatform: JVM + Wasm
ui/              everything on screen, shared by Android and browser: home, new puzzle,
                 play, lobby, room and settings screens and their view models; the
                 puzzle library (StoredPuzzleLibrary), sample pictures, logo, theme, glass
online-firebase/ OnlineClient/RoomSession on Firebase RTDB
  commonMain       RtdbSchema, RtdbWire: what is written where, shared by both
  androidMain      Firebase Android SDK
  wasmJsMain       Firebase JS SDK (npm "firebase"), through small hand-written externals in js/
app/             Android only: AppContainer, navigation, photo picker, files, bitmaps, haptics
web/             browser only: WebContainer, navigation and addresses, photo picker,
                 IndexedDB, Skia painting and encoding, fonts, config
```

Each platform has **one wiring point** that picks the implementations:
`AppContainer` on Android, `WebContainer` in the browser. The swappable seams:

| Interface (in `:core` / `:ui`) | Android | Browser |
| --- | --- | --- |
| `OnlineClient`, `RoomSession` | `RtdbOnlineClient` | `WebRtdbOnlineClient` |
| `BoardPainters` (sprite building and drawing) | `SpriteBoardPainter` (android.graphics) | `SkiaBoardPainter` (Skia) |
| `PictureCodec` (decode, crop, scale, WebP) | `AndroidPictureCodec` | `SkiaPictureCodec` |
| `Photo` (a picked photo, decoded upright) | `UriPhoto` (content resolver, EXIF) | `BrowserPhoto` (`createImageBitmap`) |
| `BlobStore` (the library's files) | `FileBlobStore` (app files) | `IndexedDbBlobStore` |
| `KeyValueStore` (settings, name) | `SharedPreferencesStore` | `LocalStorageStore` |
| `Haptics` | `Feedback`: `VibratorHaptics` + sounds | `Feedback`: sounds only (settings hide the haptics rows) |
| `SoundPlayer` (sound effects) | `SoundPoolPlayer` | `WebAudioPlayer` (Web Audio, `sound.js`) |
| `RoomSharing` | Android share sheet | share sheet on phones, copy link on computers |
| `RoomKeeper` ("Keep a copy first") | `LibraryRoomKeeper` | `LibraryRoomKeeper` |
| Back button (`PlatformBackHandler`) | Android back | browser back, via `WebNavigator` |

`PuzzleLibrary` itself is shared: `StoredPuzzleLibrary` keeps each puzzle as
`{id}/image.webp`, `thumb.webp`, `puzzle.json` and `board.json` in whichever
`BlobStore` it's given, so Android's existing files load unchanged.

Moving off Firebase later means a new `OnlineClient` implementation per
platform, or one in `commonMain` if the new backend has a plain HTTP or
WebSocket API, plus a change to each container. Nothing in `:ui`, `:app` or
`:web` needs to change.

### Addresses and the back button

Each screen has an address, so reloading or sharing a link lands in the same
place: `/` home, `/new` new puzzle, `/play/ID` a solo puzzle, `/together` the
lobby, `/r/CODE` a room, `/settings`. `_redirects` (and `devserver.py`
locally) serve the app for all of them. The browser's back button goes back a
screen, and in a room it asks "Leave the room?" first, as on Android.

## Tests and checks

```sh
./gradlew :core:allTests :ui:allTests :online-firebase:allTests
# engine on JVM + Wasm; the library on the JVM; RtdbWire on Android + Wasm
```

Checked by hand on 14 Dec 2026, with the Firebase emulators and their real rules,
in Chromium (desktop size) and WebKit (iPhone 13 size, touch):
- **A new puzzle from a photo**: a 4000×3000 phone-camera JPEG stored sideways
  (EXIF orientation 6) comes in upright; crop, wheel zoom, pieces and shape work;
  Start saves it.
- **Solo play saves**: moves survive going home and back, a reload of
  `/play/ID`, and closing the browser. Samples, thumbnails, long-press
  Delete and Start over work. Settings show the version and no haptics rows.
- **Rooms both ways**: the browser hosts from its library and Android joins by
  code; Android hosts and the browser joins by link. Moves sync both ways.
  Browser back in a room asks before leaving; "Keep a copy first" saves to the
  browser's library; the last one out deletes the room.
- **Android after the move to shared screens**: home, new puzzle, solo play,
  lobby and hosting work as before. Upgrading over 1.1 keeps the library.
  The release build (R8) creates, saves and reopens puzzles.

From the earlier spike (on real devices: a Mac browser and Chrome on a Galaxy
A56): pieces and layouts are bit-identical to Android, and 500 pieces drag at
60 fps. Not yet tried: a real iPhone, and Firefox.

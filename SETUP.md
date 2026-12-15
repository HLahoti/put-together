# Setting up Put Together

Solo play works as soon as the app builds. **Together** (rooms) needs a free
Firebase project, which takes about ten minutes to set up.

## 1. Build and run

Open the folder in Android Studio and run the `app` configuration.

- It compiles against Android SDK platform **37.2** (Compose 1.13 and the glass
  library need it). If Android Studio asks to install it, accept.
- If Gradle can't download anything and you see `SSLHandshakeException` or
  "Broken pipe", Java is failing over IPv6 on your network. Building from a
  terminal with `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true` fixes it.

Without Firebase, the Together screen says rooms aren't set up yet.

## 2. Firebase for Together (Spark, the free plan)

1. In the [Firebase console](https://console.firebase.google.com), create a project.
   Google Analytics isn't needed. Stay on the **Spark** plan.
2. **Build → Authentication → Get started → Sign-in method:** enable **Anonymous**.
3. **Build → Realtime Database → Create database:** pick a location and start in
   **locked mode**. The rules in this repo replace the locked rules in step 6.
4. **Project settings → Your apps → Add app → Android**, package name
   `com.harshlahoti.puttogether`. No SHA-1 is needed.
5. Download **google-services.json** and put it in `app/`. It's in `.gitignore`.
   - Do this *after* step 3, so the file includes the database URL. If you created
     the database later, download the file again, or paste the URL into
     `AppConfig.Online.DATABASE_URL`.
6. Deploy the database rules from the project folder:
   ```sh
   firebase login
   firebase use --add            # pick the project; writes .firebaserc
   firebase deploy --only database
   ```
7. Rebuild and install on two phones. Host a puzzle on one and join with the
   code on the other.

### What the free plan allows, and what the app does about it

| Limit (Spark) | How the app stays inside it |
| --- | --- |
| 100 simultaneous connections | Connects only while in a room or the Together lobby; goes offline when you leave |
| 10 GB/month downloaded | The room's copy of the photo is ≤1600 px WebP, downloaded once and cached; moves are tiny; live drag is capped at 6 updates/s |
| 1 GB stored | The last player out deletes the room; the cleanup script removes abandoned rooms |
| No Cloud Functions / Storage / TTL | Not used: photos are stored as chunks in the database; cleanup runs from your computer |

Tune the numbers in `AppConfig.Online` and `AppConfig.Pieces.MAX_ONLINE`. Check
the console's **Realtime Database → Usage** tab after a few games.

## 3. Cleaning up abandoned rooms (optional, recommended)

Rooms whose players vanish (phone died, app uninstalled) stay in the database
until something deletes them. Run the cleanup script now and then:

1. **Project settings → Service accounts → Generate new private key.** Keep the
   file outside this repo, e.g. `~/secrets/puttogether-service-account.json`.
2. Run it:
   ```sh
   cd tools/room-cleanup && npm install
   node cleanup.js --key ~/secrets/puttogether-service-account.json --url https://<your-db>.firebasedatabase.app            # dry run
   node cleanup.js --key ~/secrets/puttogether-service-account.json --url https://<your-db>.firebasedatabase.app --delete
   ```
   It deletes rooms idle for 12 hours (`--idle-hours` to change), along with any
   leftover pictures, moves and presence data.

## 4. Trying rooms without a Firebase project

The local emulators run the real rules:

```sh
firebase emulators:start --only database,auth --project demo-puttogether
./gradlew :app:installDebug -PfirebaseEmulatorHost=10.0.2.2        # Android emulator
```

The browser version joins the same emulator rooms: run `web/serve.sh --emulator`
and open `http://localhost:8138/r/CODE` (see `web/README.md`, which also covers
putting the browser version online).

For a physical phone, run `adb reverse tcp:9000 tcp:9000 && adb reverse tcp:9099 tcp:9099`
and build with `-PfirebaseEmulatorHost=127.0.0.1`. This only affects debug
builds; release builds always use the real project.

## 5. Tests

```sh
./gradlew :core:allTests                              # puzzle engine, board, snapping, sync (31 tests, JVM + Wasm)
./gradlew :online-firebase:allTests                   # what rooms write to the database (Android + Wasm)
cd rules-tests && npm install && npm test             # database rules on the emulator (32 tests)
cd tools/room-cleanup && npm install && npm test      # cleanup script on the emulator (4 tests)
```

## 6. Release builds

Release signing works as in ReversiApp. `keystore.properties` in the project
root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) points at
`app/puttogether-release.jks`. Both are git-ignored. **Back both up
somewhere safe:** installed copies only accept updates signed with this key.
Without it, release builds are signed with the debug key.

To publish a new version:

1. Bump `versionCode` (it must go up every time) and `versionName` in `app/build.gradle.kts`.
   `versionName` must match the release tag (`versionName = "1.2"` → tag `v1.2`): installed apps
   compare the two to decide whether to offer an update, so a mismatch would keep offering it.
2. Build with `./gradlew :app:assembleRelease`, then install it on a phone and test it.
   R8 shrinks release builds, so a release can fail where a debug build works.
3. Publish it:
   ```sh
   cp app/build/outputs/apk/release/app-release.apk build/PutTogether.apk
   gh release create vX.Y build/PutTogether.apk --title "Put Together X.Y" --notes "..."
   ```
   https://github.com/HLahoti/put-together/releases/latest/download/PutTogether.apk
   always points at the newest release. The website's "Android app" button links to it.
4. Installed apps (1.2 and later) notice the new release within about six hours, the next time they're
   opened, and offer it on the home screen (`UpdateChecker`, which reads GitHub's
   `releases/latest`). That needs the APK attached as `PutTogether.apk`. Drafts and
   pre-releases (`gh release create --prerelease`) aren't offered, so use one to test a build first.

Room links (`https://puttogether.pages.dev/r/CODE`) open the app because
`web/src/wasmJsMain/resources/.well-known/assetlinks.json` lists this
signing key's SHA-256 fingerprint (see `web/README.md`, step 6). If the
key ever changes, or the app moves to Google Play with Play App Signing,
add the new fingerprint there and redeploy the site, or links will open
in the browser instead.

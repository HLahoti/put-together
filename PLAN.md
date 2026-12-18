# Put Together: implementation plan

An Android jigsaw app. You can play solo or with friends in rooms, using your
own photos, and you control the piece count and how varied the piece shapes
are. It uses haptics and a minimal, translucent liquid-glass UI, and is meant
to be calm to use.

It's built in Kotlin and Jetpack Compose, with the same structure as ReversiApp
(`/Users/hal/Computers/projects/ReversiApp`): interfaces with one-line swaps,
one config object for tunables, and Firebase kept behind the online interfaces.
**Firebase stays on the free Spark plan throughout.**

## Status (14 Dec 2026)

Built and running: M0–M3 and M5 in full, most of M4. Setup steps are in `SETUP.md`.

- **Tests:** 30 `:core` tests (determinism golden hashes, tiling, board reducer,
  snapping, out-of-order convergence, online session with echoes and refusals),
  32 database-rules tests, and 4 cleanup-script tests. The last two sets run on
  the Firebase emulator.
- **Checked on an emulator (API 36):** create from a sample, live cut preview,
  drag, join, frame lock, tray, peek, and the settings screen. A full room
  lifecycle was run with the rules enforced: host, a scripted second player
  joins, moves go both ways, presence and live drag show, keep a copy, and the
  last player out deletes the room.
- **Changes from the plan below:**
  - Rooms keep the whole op log and write no snapshots. A 500-piece game is
    roughly 150 KB of ops, cheap for joiners to download, and dropping
    snapshots removes the rebase/trim race. `OpLog.rebase` stays for later.
  - The glass library is Kyant Backdrop 2.0.2, which is now stable, so compileSdk is 37.2.
  - No `RoomTracker` sweep on launch and no "rounds" yet. Abandoned rooms are
    removed by `tools/room-cleanup`.
- **Web (branch `spike/web-compose`):** the whole app runs in the browser: solo puzzles
  from photos or samples, the library, hosting and joining rooms, keeping a copy, settings.
  Compose Multiplatform on Wasm (option A, which passed a spike on real devices).
  - `:core` and `:online-firebase` are Kotlin Multiplatform. `:ui` holds every screen and
    view model (home, new puzzle, play, lobby, room, settings) and the puzzle library,
    shared by Android and browser; `:app` and `web/` keep only platform code.
  - `web/` has its own wiring point, `WebContainer`: IndexedDB for the library, Skia for
    pictures, the browser's file picker for photos, and one address per screen. It runs on
    Cloudflare Pages (free) against the same Firebase project and rules.
  - See `web/README.md` for setup, the interface-by-platform table, sizes and test results.
  - Live at https://puttogether.pages.dev (deployed with `web/deploy.sh`). `WEB_URL` is set,
    so the next Android release shares browser links. Still to try: a real iPhone, and Firefox.
- **Not done yet:**
  - Colour sorting in the tray. (Edge-piece helpers were removed by choice: finding the
    edges is part of the puzzle.)
  - Play-screen "⋯" sheet. The timer and the table are in Settings.
  - Share image on completion.
  - Remote Config kill-switch.
  - Reduced-motion cross-fades.
  - Instrumented UI tests.

---

## 0. Key decisions

| Area | Decision | Why |
| --- | --- | --- |
| UI | Compose, single activity, type-safe Navigation Compose | Same as ReversiApp |
| Structure | 3 Gradle modules: `:core` (pure Kotlin), `:online-firebase`, `:app` | The compiler keeps game logic free of Android and Firebase, and keeps Firebase out of the UI |
| Wiring | One `AppContainer` picks every implementation | Swapping a backend, renderer or haptics engine is a one-line change in one file |
| Pieces | Our own seeded cut generator. A puzzle is a `PuzzleSpec` (seed + parameters) plus the image | Every device regenerates the same pieces, so only a few hundred bytes of spec and the photo go over the network |
| Sync | An op log folded by a deterministic reducer. Joins are a grow-only union, and positions are last-writer-wins | It converges without locks. Soft "holding" claims avoid most clashes |
| Online backend | **Realtime Database** (not Firestore) plus anonymous Auth | Spark-friendly for a chatty real-time game (see §8.1). Gives free presence via `onDisconnect` and makes live drag affordable |
| Shared photos | A downscaled WebP, split into chunks in the database | Cloud Storage isn't available on Spark |
| Glass | Kyant's Backdrop library behind our own `GlassSurface`, with tiers down to a tinted fallback | Real blur and refraction on API 31+/33+, and it still looks right on API 24 |
| Haptics | Semantic events (pick up, snap, place, complete…) mapped to vibration primitives in `AppConfig` | Can be tuned per device, like ReversiApp's `Haptics` |

---

## 1. What a jigsaw app needs

These features come up again and again in the store listings and reviews of
popular jigsaw apps (Jigsaw Puzzle⁺, Jigsaws Galore, Jigsaw Bug, Everyday Jigsaw,
Pure Jigsaw):

| Feature | Plan |
| --- | --- |
| Puzzles from your own photos | v1 |
| Choice of piece count | v1: 12 to 1000 (500 online) |
| Shape styles and variation | v1: Classic, Gentle, Square, plus a Variation slider. Later: Organic, Whimsy |
| Rotation on/off (difficulty) | v1 |
| Edge pieces only | Dropped: players find the edges themselves |
| Tray on/off (pieces start in a tray, or scattered) | v1 |
| Ghost image with adjustable opacity | Dropped: Peek shows the picture |
| Peek at the full picture | v1 (press and hold) |
| Snap together, lock into the frame | v1 |
| Autosave and resume, library of puzzles | v1 |
| Pinch zoom and pan | v1 |
| Table background colour (contrast with the photo) | v1 |
| Sort tray by colour | Later |
| Hints ("where does this go?") | Later, off by default |
| Undo (solo) | Later |
| Timer and stats | Shown on the completion card. A live timer is on by default and can be switched off |
| Multiplayer co-op | v1 (milestone M5) |
| Race mode (same photo, separate boards) | Later, via `PuzzleSession` |

Things reviewers complain about, to avoid: redesigns that removed features and
forced one tray style (MobilityWare), pieces freezing in place (Jigsaw
Puzzles Epic), and low piece-count caps (Pure Jigsaw stops at 400).

---

## 2. What carries over from ReversiApp

**Keep (copy and adapt):**
- `OnlineClient` / `OnlineSession` split, `OnlineError`, `OnlineScope`,
  `SessionHandoff`.
- `RoomCode` / `RoomCodes`: 6 characters from an unambiguous alphabet, drawn from a CSPRNG.
- `RoomTracker` plus the sweep on launch.
- `PlayerProfile` and `DisplayNames`.
- `Haptics` going to `Vibrator` directly, which still works when the system
  touch-feedback switch is off. Also the lesson that `PRIMITIVE_TICK` is too
  faint on some phones.
- `AppConfig` holding every tunable in sections, and `UserSettings` (StateFlow + SharedPreferences).
- An optional Google Services plugin, so the app builds without `google-services.json`.
- The rules discipline: every write matches exactly one narrow rule, rooms can't be
  listed, and there's an emulator test suite (`firestore-tests/`, which becomes `rules-tests/`).
- `tools/room-cleanup` for orphaned rooms. Spark has no TTL policies and no Cloud
  Functions, so cleanup stays client-side plus this manual script.

**Change:**
- Registries spread across `MainActivity` become one `AppContainer`.
- `GameViewModel` branches on `isOnline` and has grown to ~1000 lines. Here,
  solo and online both implement `PuzzleSession`, so the play view-model never
  knows which one it has.
- Two seats (`hostUid` / `guestUid`) become 8 seat slots.
- Turn-ordered `seq` moves become ops ordered by push key, because players act at the same time.
- Firestore becomes Realtime Database (§8.1).
- `GlassPanel`'s gradient becomes real backdrop glass. The gradient stays as the fallback tier.

---

## 3. Architecture

### 3.1 Modules

```
:core              Kotlin Multiplatform library (JVM + Wasm). No Android, no Firebase.
                   Cut generation, board model, snapping, sessions, online interfaces.
:online-firebase   Android library depending on :core. The only module that imports Firebase.
:app               Android app: Compose UI, rendering, photo import, storage, haptics, AppContainer.
```

Why split it this way:
- The engine is unit-tested quickly on the JVM.
- The code that has to give identical results on every device is kept apart.
- Kotlin Multiplatform (iOS, web) stays possible later without a rewrite.

### 3.2 Swap points

| Interface | Default | Could swap for |
| --- | --- | --- |
| `CutGenerator` | `ClassicCutGenerator`, `SquareCutGenerator` | Organic (wavy) cuts, Whimsy shapes |
| `PieceRenderer` | `SpriteAtlasRenderer` | Shader-filled paths (less memory, more GPU) |
| `ImageImporter` | Photo Picker + crop | Share-sheet intake, camera |
| `PuzzleLibrary` | JSON files in `filesDir` | Room DB, cloud sync (draft in §15) |
| `PuzzleSession` | `LocalPuzzleSession`, `OnlinePuzzleSession` | Race mode, spectator |
| `OnlineClient` / `RoomSession` | `RtdbOnlineClient` | Firestore, own WebSocket server |
| `SharedImageStore` | RTDB chunks | Firestore chunks (separate free quota pool), Cloud Storage if ever on Blaze |
| `PresenceChannel` | RTDB presence with `onDisconnect` | Anything that can broadcast small updates |
| `PlayerProfile` | Name kept on the device | Google sign-in (draft in §15) |
| `Haptics` | `VibratorHaptics` | No-op, haptics + sound |
| Glass tier | Liquid / Frosted / Tinted | Another glass library, or Compose built-ins |

```kotlin
// AppContainer.kt: the one place implementations are chosen.
class AppContainer(app: Application) {
    val settings = UserSettings(app)
    val profile: PlayerProfile = LocalPlayerProfile(app)
    val haptics: Haptics = VibratorHaptics(app, settings)
    val cuts = CutGenerators(ClassicCutGenerator(), SquareCutGenerator())
    val library: PuzzleLibrary = LocalPuzzleLibrary(File(app.filesDir, "puzzles"))
    val importer: ImageImporter = PhotoPickerImporter(app)
    val renderer: PieceRenderer = SpriteAtlasRenderer(MemoryBudget.of(app))
    val online: OnlineClient = RtdbOnlineClient(app, profile, RtdbImageStore(), RtdbPresence())
}
```

The container lives in a custom `Application`, and view-models get it through a
factory. There's no DI framework.

### 3.3 Package layout

```
core/src/main/kotlin/…/core/
  rng/        SplitMix64 (own PRNG, see §4.4)
  model/      PuzzleSpec, CutSpec, PieceShape, PuzzleCut, Transform
  cut/        CutGenerator, ClassicCutGenerator, SquareCutGenerator, GridSizer
  board/      BoardState, Group, BoardOp, reducer, SnapEngine, SpatialIndex, ScatterLayout
  session/    PuzzleSession, LocalPuzzleSession, OpLog
  online/     OnlineClient, RoomSession, RoomCode(s), RoomState, OnlineError, PresenceChannel, SharedImageStore

online-firebase/src/main/kotlin/…/firebase/
  RtdbOnlineClient, RtdbRoomSession, RtdbSchema (paths/keys only), RtdbImageStore, RtdbPresence

app/src/main/java/…/puttogether/
  PutTogetherApp.kt, AppContainer.kt, MainActivity.kt
  config/     AppConfig
  data/       LocalPuzzleLibrary, UserSettings, RoomTracker
  image/      PhotoPickerImporter, ImageNormalizer, CropState
  render/     PieceSpriteFactory, SpriteAtlas, PathAdapter (core outlines → android Path)
  haptics/    Haptics, HapticEvent, VibratorHaptics
  profile/    PlayerProfile, LocalPlayerProfile
  ui/theme/   Theme, Palette
  ui/glass/   GlassSurface, GlassPill, GlassButton, GlassSheet, GlassSlider, GlassChip
  ui/home/ ui/create/ ui/play/ ui/together/ ui/complete/ ui/settings/

database.rules.json, firebase.json, rules-tests/, tools/room-cleanup/
```

---

## 4. Puzzle engine (`:core`)

### 4.1 PuzzleSpec

```kotlin
@Serializable data class PuzzleSpec(
    val imageHash: String,        // SHA-256 of the image bytes this puzzle uses
    val aspect: Float,            // width / height after cropping
    val rows: Int, val cols: Int,
    val cut: CutSpec,
    val rotation: Boolean,
    val frame: Boolean,           // pieces lock into an outline on the table
    val start: StartLayout,       // TRAY or SCATTER
    val layoutSeed: Long,         // where pieces start, so no initial ops are needed
)
@Serializable data class CutSpec(
    val style: CutStyle,          // CLASSIC, GENTLE, SQUARE
    val generatorVersion: Int,
    val seed: Long,
    val variation: Float,         // 0..1, the one user-facing knob
    val advanced: CutTuning? = null,
)
```

The same spec and the same image give the same puzzle on every device, and in every
app version that supports that `generatorVersion`.

### 4.2 Piece count → grid

`cols = round(√(N·aspect))`, `rows = round(N / cols)`, both at least 2. This keeps
pieces close to square. The slider snaps to 12, 24, 48, 96, 150, 252, 400, 600,
800 and 1000, and shows the exact result (e.g. "96 pieces · 12 × 8"). The maximum
comes from `AppConfig`, is lowered on low-memory devices, and is 500 online.

### 4.3 Classic cut generation

1. **Lattice.** Start with (rows+1)×(cols+1) points. Interior points move randomly by up to
   `warp × 0.2 cell`, and border points slide only along the border. Rows and
   columns then wander, so pieces differ in outline as well as in their tabs.
2. **Edges.** Each interior edge is generated once, as a tab template of three
   cubic Béziers (shoulder → neck → head) in edge-local coordinates. Each edge
   gets its own random values for: side (in/out), position along the edge (centre ±
   jitter), tab size, neck width, head roundness and skew. Border edges are straight.
3. **Pieces.** Each outline walks its 4 edges, reversing them where needed. Neighbours
   share the exact same edge geometry, so every tab fits its blank.
4. **Guards.** Tab size is capped at a fraction of the shorter of edge length and cell size,
   and tab centres are kept away from corners. A test runs many seeds and checks
   that no outline self-intersects.

How the controls map to parameters:
- **Variation slider:** 0 gives a regular grid of near-identical tabs, 1 gives a
  wandering lattice with strongly varied tabs. `AppConfig.Cut` holds the warp,
  jitter and tab-size ranges this maps to.
- **Re-roll:** picks a new seed.
- **"More":** exposes warp, jitter and tab size as separate controls.

Styles:
- **Classic:** the cut described above.
- **Gentle:** smaller, rounder tabs that are easier to read.
- **Square:** no tabs, for kids or very large counts.
- Later, **Organic** (curved, sinusoidally warped grid lines) and **Whimsy** (a few
  specially shaped pieces) are just more `CutGenerator`s.

### 4.4 Determinism

- **Own PRNG.** Use our own SplitMix64 or PCG32. Kotlin's `Random(seed)` only promises the same sequence on
  the same Kotlin runtime version. If two players' app versions disagreed, they'd get different pieces.
- **Plain-data output.** Generator output is plain data: `PieceShape(id, row, col, outline: List<Cubic>,
  bounds, neighbours, isEdge, isCorner)`, in *puzzle units* (1 unit = one cell
  width). Nothing depends on screen or image resolution. Turning outlines into
  `android.graphics.Path` happens in `:app`.
- **Golden tests.** These pin hashes of the generated geometry for fixed seeds. Any change to the generator
  bumps `generatorVersion`, and the old versions stay for old saves and mixed-version rooms.
  A room records its version, and an app that's too old is told to update before joining.

---

## 5. Board model and snapping

**Each group has one transform.** A group of joined pieces has a single transform
(translation + rotation in 90° steps), applied to the *solved* layout. A piece's
position on the table is its group's transform applied to the piece's solved position.

What follows from that:
- Joining two groups means giving them the same transform, and relative positions are
  correct by construction.
- "In the frame" means the transform is the identity.
- Solved means one group (and if the frame is on, that group sits at the identity).

```kotlin
data class Group(val pieces: IntSet, val t: Transform, val locked: Boolean, val inTray: Boolean)
sealed interface BoardOp {
    data class Move(val piece: Int, val t: Transform) : BoardOp
    data class Join(val piece: Int, val with: List<Int>, val t: Transform) : BoardOp
    data class Lock(val piece: Int) : BoardOp
    data class ToTray(val piece: Int) : BoardOp
    data class FromTray(val piece: Int, val t: Transform) : BoardOp
}
fun BoardState.apply(op: BoardOp): BoardState   // pure and deterministic
```

- **Ops name a member piece, not a group id.** Groups merge underneath players who
  are acting at the same time.
- **Stacking order comes from op order.** The group touched most recently is drawn on top.
- **Reducer rules:**
  - Joins union groups and never split them. The merged group takes the op's transform.
  - Locked groups ignore moves. Anything joined to a locked group becomes locked at the identity.
  - A move of a piece that's now part of a bigger group moves the whole group.

**Snap engine** (runs on the dragging device when a piece is dropped):
- For each piece in the dropped group, look at its neighbours outside the group that
  have the same rotation (up to 4 each). If the transforms differ by less than the
  tolerance, join: the dropped group takes the stationary group's transform. Repeat,
  because one drop can close several gaps.
- If the frame is on and the transform is within tolerance of the identity, lock.
- Tolerance is set in dp (`AppConfig`, default ~18 dp) and converted to puzzle units at
  the current zoom, so it feels the same at any zoom. A "Snap strength" setting scales it.
- A spatial hash grid handles hit-testing and neighbour lookups. Each drop costs work
  proportional to the group's perimeter.

---

## 6. Rendering and input (`:app`)

### Rendering
- **One canvas.** A single Compose `Canvas` draws, from bottom to top:
  - the table;
  - the frame outline;
  - the locked area, cached as one bitmap and redrawn only when it grows;
  - loose groups in stacking order;
  - the piece you've lifted;
  - other players' held pieces, with a coloured outline and their name.
- **Pre-rendered sprites.** Pieces are rendered once, off the main thread, with a shimmer
  shown the first time. Each sprite is the photo clipped to the outline, with a subtle
  bevel (lighter top-left edge, shaded bottom-right) for a cardboard feel. A small
  blurred mask provides the drop shadow. Sprites are packed into a few 2048² atlas
  pages so drawing stays cheap, and cached on disk per puzzle so reopening is instant.
- **Memory budget.** The budget comes from `ActivityManager.memoryClass` and decides sprite
  resolution for the piece count. For example, 1000 pieces from a 2560 px photo take about 40 MB.
- **Target.** 60/120 fps while dragging with 1000 pieces on a mid-range phone,
  measured with Macrobenchmark from M2 on.

### Input
- **One finger on a piece:** picks it up (lifts to 1.04× with a deeper shadow and a
  haptic), drags it, and on release snaps it.
- **Camera gestures:** one finger on the empty table pans, two fingers pinch-zoom
  and pan, and a double tap zooms to fit (or back).
- **Edge pan:** dragging near a screen edge pans the view automatically.
- **Rotation mode:** tap a piece to turn it 90°.
- **Small pieces:** hit targets expand to at least 48 dp by picking the nearest piece.
- **Pieces someone else is holding** can't be picked up. They give a small wiggle
  and a soft "denied" haptic.

---

## 7. Photos, library, saving

- **Import.**
  - The Photo Picker (`PickVisualMedia`) needs no storage permission and is backported
    to older Android versions through Play services.
  - A few bundled sample photos give first-time users something to start with.
  - Later: "Share → Put Together".
- **Crop.** Our own Compose crop: pinch and drag the photo under a fixed frame. Aspect
  presets are Original, 4:3, 3:2, 1:1, 16:9 and Fit screen.
- **Normalize.**
  - Decode with `ImageDecoder` (API 28+), or `BitmapFactory` + `ExifInterface`
    rotation on older versions.
  - Downscale to at most 3072 px on the long edge and re-encode as WebP.
  - Re-encoding drops EXIF data, so **GPS location never leaves the device** when a
    photo goes to a room.
- **Library.** Each puzzle gets a folder `filesDir/puzzles/{id}/` with:
  - `image.webp` and `thumb.webp`;
  - `puzzle.json` (spec, created, last played, progress);
  - `board.json` (state).

  It uses kotlinx.serialization, like ReversiApp's `GameStore`, and corrupt files are dropped on read.
- **Autosave** runs 1 s after each drop and in `onStop`. There's no Save button.
- **Solo never touches Firebase**, unless the player signs in to sync (draft in §15).

---

## 8. Multiplayer ("Together") on the free tier

### 8.1 Why Realtime Database and not Firestore

**Spark limits** (firebase.google.com/pricing):

| | Free allowance | What happens at the limit |
| --- | --- | --- |
| Firestore | 50K reads, 20K writes, 20K deletes per day; 1 GiB stored | The quota resets daily |
| Realtime Database | 1 GB stored; 10 GB/month downloaded (enforced as ~360 MB/day); **100 simultaneous connections** | The 101st connection is refused |
| Cloud Storage | Not available | n/a |
| Cloud Functions | Not available | n/a |

On Spark, going over any limit switches that service off until the quota resets.

**Rough cost of one 500-piece, 4-player game (~1 hour):**

| | Firestore | Realtime Database |
| --- | --- | --- |
| Cost | ~1–2K writes and ~8–12K reads. Every op is a billed read for each player, and every holding claim adds more | ~2–7 MB downloaded in total (photo ~0.3 MB × joiners, ops ~0.5 MB, presence and live drag the rest) |
| Games/day for all users together | About 5 | Roughly 50–150 |
| Live drag (seeing others move pieces) | Not affordable | Affordable at a throttled rate |
| Presence when someone's phone dies | Heartbeats and guesswork | `onDisconnect` clears it at once |

A co-op jigsaw sends many tiny, frequent updates to every player. Firestore bills
each of them per document, while Realtime Database bills bandwidth, and the updates
are tiny. Using one database also means one rule set and one emulator.

**The costs of this choice:**
- The 100-connection cap means at most ~100 people in rooms at once, across all users.
  The app only connects while on the Together screens or in a room, calls
  `goOffline()` when you leave, and shows "Rooms are busy, try again in a minute" if refused.
- Database rules are less expressive than Firestore's (no counting children). The schema works around that below.

The `OnlineClient` interface keeps a Firestore version possible if this ever changes.

### 8.2 How a session works
- **Co-op, drop-in.** The host picks a puzzle (from the library, or a new one), the
  photo uploads, and the host starts playing at once. Friends join with the 6-character
  code whenever they like, with no waiting room.
- **Up to 8 players.** Each seat comes with a colour, used for that player's outlines,
  avatar dot and live-drag ghost.
- **Ending.** A room ends when the last player leaves. Anyone can keep a copy (photo +
  current board) in their own library to finish solo.
- **Another puzzle in the same room.** Like ReversiApp's rematch, a `round` field
  starts the next one, and ops are tagged with it.

### 8.3 Interfaces (`:core`)

```kotlin
interface OnlineClient {
    suspend fun ensureSignedIn(displayName: String? = null): PlayerIdentity  // anonymous Auth
    suspend fun createRoom(puzzle: SharedPuzzle): RoomSession               // spec + image bytes
    suspend fun joinRoom(code: RoomCode): RoomSession
    suspend fun sweepTrackedRooms()
}
interface RoomSession {
    val code: RoomCode
    val state: StateFlow<RoomState>   // status, seats/players, holds, live drags, spec, error
    val ops: StateFlow<OpLog>         // snapshot base + ordered ops
    suspend fun image(): ByteArray    // cached locally by hash
    suspend fun submit(op: BoardOp)
    fun hold(piece: Int?)             // soft claim; null = released
    fun dragTo(t: Transform?)         // throttled live drag; null = not dragging
    suspend fun leave()
    fun close()
}
```

`OnlinePuzzleSession` turns a `RoomSession` into a `PuzzleSession`, so the play
screen is the same code as solo.

### 8.4 Sync model
- **Order.** The durable state is the op log, ordered by Realtime Database push key.
  Push keys are generated on the device, corrected by the server's clock offset, and
  sortable. Every device sorts them the same way, so every device folds the same log
  through the same reducer and gets the same board.
- **Optimistic.** Your own op applies right away. If another player's op with an
  earlier key arrives late, the device re-folds from the last snapshot (milliseconds).
- **Why this converges without locks.** Joins are a grow-only union, so their order
  doesn't matter. Positions are last-writer-wins per group. The worst a race can do
  is make a piece jump to the other player's drop spot.
- **Soft claims.** Picking a piece up writes `hold` to your presence node. Others see your
  colour on it and can't grab it. If two people grab at once, the earlier claim wins and
  the other player's piece floats back. `onDisconnect` clears holds, so a phone that
  dies mid-drag never leaves a stuck piece.
- **Live drag.** While you drag, your transform goes to presence at ≤ 6 Hz
  (`AppConfig.Online.LIVE_DRAG_HZ`, 0 turns it off). Others see your piece glide between updates.
- **Remote drops** animate with a ~250 ms spring instead of teleporting.
- **Snapshots** *(deferred: see Status)*. Every ~200 ops a player writes a compact board snapshot, and older ops
  are trimmed. Joiners download one snapshot plus recent ops.

### 8.5 Database layout (`RtdbSchema.kt` holds paths and keys only, like ReversiApp's `FirestoreSchema.kt`)

```
rooms/{code}/meta          hostUid, createdAt, lastActive, status: preparing|open|finished,
                           round, generatorVersion
rooms/{code}/spec          PuzzleSpec fields, pieces (rows×cols), imageChunks, imageBytes
rooms/{code}/seats/{0..7}  uid                 ← claimed with "!data.exists()": a hard cap of 8
rooms/{code}/members/{uid} seat, name, joinedAt
images/{code}/{i}          base64 chunk ≤ 256 KB (members read; host writes while "preparing")
ops/{code}/{pushKey}       r (round), by, k (kind), p (piece), w (with[]), x, y, o (rotation)
snapshots/{code}           round, upTo (push key), board (packed base64)
presence/{code}/{uid}      hold, drag {x, y, o}, at   ← onDisconnect().removeValue()
```

Images, ops, snapshots and presence are separate top-level trees keyed by room code.
That way read rules don't cascade from `rooms/{code}`, which anyone with the code may
read in order to join. The photo and the moves stay visible to members only.

### 8.6 Shared photo
- Before uploading, the host re-encodes the photo to ≤ 1600 px WebP (~200–350 KB) and
  splits it into chunks. The spec carries the hash of this shared copy, and since
  geometry is in puzzle units, resolution doesn't matter.
- Joiners download it once, check the SHA-256 and cache it by hash, so rejoining
  costs nothing. Only members can read it, and it's deleted with the room.
- A one-line notice when hosting: "This photo is shared with people in this room and
  deleted when the room closes."

### 8.7 Security rules (`database.rules.json`) highlights
- **Reading.** `rooms` can't be read as a whole, so codes can't be listed. A single
  `rooms/{code}` can be read by any signed-in user, which is how joining works.
- **Creating a room.** The code must be valid and not already exist. The creator must be
  the host and the holder of seat 0, status must be `preparing`, and the spec must be in
  range (rows and cols ≤ 50, pieces ≤ the online max, a known style and version).
- **Joining.** One multi-path update claims an empty seat and writes `members/{uid}` with a
  matching `seat`. Only your own uid is allowed, and only while the room is open.
- **Ops.** Members only and create-only. `by == auth.uid`, the piece must be < `spec/pieces`,
  coordinates must be within the table bounds, rotation must be 0–3, and the round must
  match `meta/round`.
- **Presence.** Only your own node.
- **Deleting a room.** Allowed when every other seat is empty or yours, written as 8
  explicit seat checks because rules can't count. The admin script handles the rest.
- **Indexes.** `.indexOn: lastActive` for the cleanup query.
- **Tests.** `rules-tests/` uses `@firebase/rules-unit-testing` against the Realtime
  Database emulator, with one test per allow path and one per expected denial.

### 8.8 Cleanup (no Functions, no TTL on Spark)
- Any member bumps `meta/lastActive` every ~2 minutes.
- When the last player leaves, their device deletes the room's trees in one multi-path update.
- `RoomTracker` sweeps on launch: it leaves or deletes rooms from earlier sessions.
- `tools/room-cleanup` (Admin SDK, run by hand or from a local cron, which is free)
  deletes rooms whose `lastActive` is older than N hours, along with their image, ops,
  snapshot and presence trees. This matters because 1 GB of storage is the other limit.

### 8.9 Staying under the limits
- **Hard caps in `AppConfig`:** 500 pieces online, 8 players, 1600 px shared photo, live drag ≤ 6 Hz.
- **Connections:** connect only while needed and keep listeners attached for the life of
  the room. Re-attaching downloads the data again.
- **Measure:** check the console's Usage tab during M5 and tune the numbers above.
- **Optional kill-switch:** Firebase Remote Config (free on Spark), behind a small
  `RemoteFlags` interface. It can turn off live drag or online play, or set a minimum
  app version, without shipping an update.

---

## 9. UI and UX

### 9.1 Principles
1. **The puzzle is the interface.** The board fills the screen. Controls float on small glass
   pills and fade to ~30% while you drag, then come back when you lift.
2. **One primary action per screen.** Everything else is one tap away in a glass sheet.
3. **Preview, don't configure.** The sliders redraw cut lines over your photo live.
4. **Quiet feedback.** Haptics and motion, not dialogs or toasts. No scores, streaks or
   nags unless you switch them on. The timer shows by default and can be switched off.
5. **Gestures first, each with a visible fallback.** Zoom-to-fit is also in the menu.
6. **Calm colour.** The photo is the only saturated thing. The table is muted, there's one
   accent colour, spacing is generous and corner radii are consistent.
7. **Nothing to lose.** Autosave means leaving a solo puzzle needs no confirmation. Only
   destructive actions (deleting a puzzle, leaving a room) ask first.

### 9.2 Screens

**Home (library)**
- A grid of puzzle cards showing the thumbnail, a progress ring and the piece count.
  On first run, it shows sample photos.
- A floating glass bar: **+ New** · **Together** · Settings.

**Create (one screen)**
- Your photo fills the screen with a live cut-line overlay. Tap it to pick another
  photo or to crop.
- A glass card at the bottom holds:
  - the **Pieces** slider;
  - **Shape** chips (Classic / Gentle / Square);
  - the **Variation** slider with a re-roll button;
  - **More** (rotation, tray vs scattered, frame on/off, advanced shape controls);
  - **Start**.

**Play**
- **Top left:** back.
- **Bottom bar:** Peek (press and hold shows the whole picture on glass), next to the tray and
  fit buttons. **Top right:** "⋯", a sheet with:
  table colour, frame, restart, show timer.
- **Bottom:** a glass tray handle. Swipe up for the tray, with filter chips (colour
  colour sorting later). Drag pieces out onto the table.
- **Together:** avatar dots in their seat colours at the top centre. Tap them for the code,
  sharing and the player list.

**Together**
- Two large glass actions: **Host a puzzle** (pick from the library or make a new one)
  and **Join with code** (6 boxes; pasting fills them).
- Rooms you're still in (from `RoomTracker`), to rejoin.

**Complete**
- Seams and bevels fade so the photo becomes whole, the frame outline dissolves and a
  rising haptic plays.
- A glass card shows time and piece count, with **Try more pieces**, **Share** and **Done**.
  Together adds "Keep a copy" and "Next puzzle".

**Settings**
- Haptics (on/off, strength).
- Appearance: theme, table colour, and glass (Liquid / Frosted / Solid, which also
  serves as "reduce transparency").
- Play defaults: snap strength, rotation, tray.
- Name.
- About.

### 9.3 Glass system
- **Components.** `GlassSurface(shape, style)` plus a small kit: `GlassPill`,
  `GlassButton`, `GlassSheet`, `GlassSlider`, `GlassChip`. All tokens (blur, refraction,
  tint, rim highlight, radii) live in `AppConfig.Glass`.
- **How it samples.** The board, or the home grid, is registered as the backdrop layer,
  and glass surfaces sample it.
- **Library.** Kyant's Backdrop library is Apache-2.0: blur via `RenderEffect`, refraction
  ("lens") and vibrancy via AGSL. Use its latest stable 1.x when setting up; 2.0 is a
  Compose Multiplatform alpha. Compose's own blur, including the progressive blur in the
  November '26 release, only blurs a composable's own content, so a backdrop library is
  still needed.
- **Tiers, chosen at runtime:**
  - **Liquid** (API 33+): blur, lens, vibrancy and rim highlight.
  - **Frosted** (API 31–32): blur only.
  - **Tinted** (API 24–30, or when "reduce transparency" is on): ReversiApp's translucent
    gradient and border.
- **Constraints.** Keep glass surfaces small (pills, sheets), because blurring a moving
  board costs GPU time. Test text legibility over bright, busy photos (tint + vibrancy +
  slightly heavier type).

### 9.4 Motion and accessibility
- **Motion.** Springs everywhere: lift, snap (~120 ms settle), remote glide (~250 ms),
  sheets. With the system's "Remove animations" on, use cross-fades instead.
- **Accessibility.**
  - 48 dp touch targets, content descriptions on every glass button, and menus that scale with text size.
  - Reduce transparency, and high-contrast table colours.
  - Dragging pieces isn't TalkBack-friendly, but the menus and library are.

---

## 10. Haptics

`Haptics.play(event)`, with the event → effect table in `AppConfig.Haptics` so it can be
tuned per device. It uses composition primitives on API 30+ (some need 31+), checked
with `areAllPrimitivesSupported`, and falls back to predefined effects and one-shots on
older versions, as ReversiApp does.

| Event | Feel | Primitive |
| --- | --- | --- |
| UI tap | Light tick | CLICK at low scale (TICK is too faint on some phones) |
| Pick up | Soft lift | LOW_TICK, or CLICK at 0.4 |
| Drop, no fit | Nothing (quiet by design) | none |
| Snap to a neighbour | Crisp click | CLICK at 0.8 |
| Several snaps in one drop | One firmer double click, not a burst | CLICK + CLICK |
| Lock into the frame | Solid thud | THUD |
| Border finished | Small flourish | QUICK_RISE → CLICK |
| Puzzle complete | Slow rise and settle | SLOW_RISE → CLICK → CLICK |
| Can't pick up (held by someone) | Soft double tick | LOW_TICK × 2 |
| Player joined | Single soft tick | LOW_TICK |

Effects are spaced at least 30 ms apart. Settings has on/off and strength.

### Sound effects

The same events also play a sound (`Feedback` sends each event to the haptics and to
`Sounds`), which matters most in browsers, where there is no vibration. Players get only
Sounds on/off and Volume; which sound each event plays is ours to choose, in
`AppConfig.Sound.CUES` (clip or group of takes, loudness, pitch, pitch variation, delay).
Clips are Kenney's CC0 packs in `shared-assets/sounds` (`tools/sounds/import-kenney.sh`),
shipped as Android assets and served by the site at `/sounds/`. Android plays them through
`SoundPool`, browsers through Web Audio (`web/.../resources/sound.js`).

To choose sounds, Settings → Sound lab, in Android debug builds and local web builds
(`web/serve.sh`) only: hear each event, try any clip, tune it, then "Copy as code" and
paste over `CUES`. Release APKs and the published site have no lab and ignore its saved
changes.

---

## 11. Settings model

`UserSettings` (StateFlow + SharedPreferences, as in ReversiApp) holds:
- haptics on/off and strength;
- theme, table colour, glass tier;
- snap strength;
- default rotation and default start (tray or scattered);
- show timer.

Compile-time tunables stay in `AppConfig`.

---

## 12. Testing

- **`:core` (JVM, fast):**
  - golden geometry hashes per seed;
  - tab/blank fit;
  - no self-intersection across many seeds;
  - grid sizing, the reducer and the snap engine;
  - serialization round-trips;
  - **a convergence test:** N simulated players with random latency and late,
    out-of-order ops all end up with identical boards.
- **`FakeOnlineClient`** (in-memory, several players, adjustable latency) for
  `OnlinePuzzleSession` and UI tests. No Firebase needed.
- **Rules:** a Realtime Database emulator suite covering every allow and deny path.
- **UI:** Compose tests for Create (moving the slider updates the count text) and Play
  (drag → snap → the haptic event is recorded by a fake `Haptics`).
- **Performance:** Macrobenchmark frame times while dragging at 300 and 1000 pieces,
  and a memory check on a low-end phone.

---

## 13. Milestones

**M0 Foundation**
- `git init`.
- Convert the template to Compose: remove the XML layout, AppCompat and ConstraintLayout.
- Bring `libs.versions.toml` in line with ReversiApp, then move to current stable versions.
- Add `:core` and `:online-firebase`, plus `AppContainer`, `AppConfig` and the theme.
- Prototype the glass kit on a static backdrop, and add `Haptics`.
- *Done when:* the app opens to an empty glass Home, and `./gradlew :core:test` runs.

**M1 Puzzle engine**
- PRNG, `GridSizer`, the Classic, Gentle and Square generators.
- The board state, ops, reducer, snap engine, spatial index and scatter layout, with tests.
- *Done when:* the golden and convergence tests pass, and a debug screen draws the
  outlines for any seed and variation.

**M2 Playable board**
- Sprite factory, board canvas and camera.
- Drag, drop, snap and lock, with haptics, frame and ghost image, and completion
  detection, on a bundled photo.
- *Done when:* a 100-piece puzzle can be solved start to finish, and 1000 pieces drag
  at ≥ 60 fps on the target phone.

**M3 Solo app**
- Photo Picker, crop and normalize.
- The Create screen with live preview.
- The library with autosave and resume, and the completion screen.

**M4 Play aids and settings**
- The tray, Peek and rotation mode.
- Table colours, the Settings screen, glass tiers and reduce transparency.

**M5 Together**
- Create a new Spark project with anonymous Auth and Realtime Database.
- Write the rules and their tests first.
- `RtdbOnlineClient` and `RoomSession`, image chunks, ops and snapshots, presence,
  holds and live drag.
- The lobby and avatar dots, `RoomTracker`, the cleanup script and the usage check.
- *Done when:*
  - three phones solve a 200-piece puzzle together and their boards never disagree;
  - the rules suite passes;
  - killing the app mid-drag releases the hold;
  - an abandoned room is cleaned up.

**M6 Polish and release**
- A performance pass on a low-end phone, plus glass-legibility and motion passes.
- Icon, a download page (`docs/`, like ReversiApp), update checker and release signing.

**Later:** colour sorting, hints, undo (solo), Organic and Whimsy cuts, race mode,
share-sheet import, Kotlin Multiplatform / iOS.

---

## 14. Decisions for you (and the defaults I'll use)

1. **Firebase project.** *Default: a new Spark project, not ReversiApp's.* Spark quotas
   (including the 100-connection cap) are per project, so sharing one would split
   the free allowance between the two apps. Rules are per project too.
2. **Realtime Database instead of Firestore.** *Default: yes* (§8.1). This is the one place
   this app departs from ReversiApp's backend.
3. **Limits.** *Default: 1000 pieces solo, 500 online, 8 players, live drag at 6 Hz.*
4. **minSdk.** *Default: 24, as in ReversiApp,* with the glass tiers covering older
   phones. Moving to 31 would simplify glass and haptics but drop older devices.
5. **Name and applicationId.** "Put Together". Set the applicationId before the first release.

---

## 15. Accounts and sync (draft, 18 Dec 2026)

Not built yet. Sync needs Cloud Storage, which needs the paid Blaze plan, so going ahead
with this ends "Firebase stays on the free Spark plan". Blaze keeps the Spark allowances,
so a quiet month still costs about nothing.

### 15.1 Goals
- **Optional.** Everything works without an account, as now. Signing in adds one thing:
  your library (puzzles, photos, progress) on every device you sign in on, which also
  backs it up. That matters most in the browser, where Safari may clear a site's IndexedDB
  after a week without a visit.
- **One identity.** Signing in upgrades the anonymous user the device already has for
  rooms, so rooms keep the same uid.
- **Calm.** You sign in from Settings and nowhere else. There are no sign-in walls or reminders.
- **Swappable.** Accounts and the cloud library sit behind interfaces, chosen in
  `AppContainer` and `WebContainer` like everything else.

Not in v1: syncing settings (a phone and a laptop want different tables and volumes),
sharing puzzles between accounts, and playing one solo puzzle on two devices at the same moment.

### 15.2 Sign-in

| Provider | When | How |
| --- | --- | --- |
| Google | v1 | Android: Credential Manager's "Sign in with Google" button flow; its ID token becomes a Firebase credential. Browser: `signInWithPopup` |
| Apple | With an iOS app | App Store rule 4.8 asks for a privacy-friendly option next to Google |
| Email link | If players ask | Passwordless, and free in Firebase Auth |

Skipped: passwords (resets, leaks) and phone numbers (each SMS costs money).

- **Linking, not replacing.** The device is already signed in anonymously for rooms.
  Signing in calls `linkWithCredential` (Android) or `linkWithPopup` (browser), so the uid
  stays the same and nothing has to move.
- **The account already exists** because the player signed in on another device first.
  Linking fails with `credential-already-in-use`, so the device signs in with that
  credential instead and takes the account's uid:
  - Puzzles already on the device are uploaded to the account. They're local files, so nothing is lost.
  - A room this device is in under the old uid is left first, because seats belong to `auth.uid`.
- **A different account than last time** on this device (a shared computer) asks before
  uploading the puzzles already there.
- **Browser popups.** Like the file picker (`PhotoConsent.agree`), the popup has to open
  from inside the click. Use the popup, not a redirect: redirects break in browsers that block
  third-party storage, because the site (`pages.dev`) and Firebase's `authDomain`
  (`firebaseapp.com`) differ.
- **Android setup.** Add the debug and release SHA-1 and SHA-256 fingerprints to the Firebase app.
  Sign-in works for sideloaded installs on phones with Google Play services.
- **Name.** If the player hasn't chosen a name, their Google first name fills it in (they can still
  change it). The name syncs; other settings don't.
- **Signing out** goes back to a new anonymous user. It asks whether to keep the puzzles on this
  device (the default) or remove them, for shared computers.

### 15.3 Where the data goes

Rooms stay on Realtime Database. The library goes to Firestore and Cloud Storage.

| Data | Store | Why |
| --- | --- | --- |
| Rooms (ops, presence, the room's photo) | Realtime Database, as now | Chatty and short-lived (§8.1) |
| Puzzle records and boards | Firestore, one document per puzzle | Many small documents, rarely read. Firestore stores them for ~$0.18/GiB-month against RTDB's $5/GB, and can return "what changed since X" without keeping a connection open |
| Photos and thumbnails | Cloud Storage | Files, not database rows. Blaze only |

```
Firestore
users/{uid}                        name, createdAt
users/{uid}/puzzles/{id}           record (PuzzleRecord JSON), board (SavedBoard JSON), imageHash,
                                   boardEpoch, savedAt (device clock), updatedAt (server time),
                                   deleted (tombstone)

Cloud Storage
users/{uid}/images/{sha256}.webp   the puzzle's photo: the exact bytes whose hash is spec.imageHash
users/{uid}/thumbs/{sha256}.webp   its 512 px library thumbnail
```

- **Photos are stored by hash.** Two puzzles from one photo share a file. Files never change,
  and every download is checked against its hash, as rooms already do.
- **The stored photo goes up, not the 1600 px room copy.** The stored photo (3072 px at quality 90, roughly
  1–2 MB; to be measured on real photos) is what `spec.imageHash` names. A smaller copy would
  give the same puzzle a different spec on each device.
- **The board is one string field, exempt from indexing.** At 1000 pieces it's under ~100 KB of
  JSON, well inside Firestore's 1 MiB per document.

### 15.4 Sync

`SyncedPuzzleLibrary` wraps `StoredPuzzleLibrary` and implements `PuzzleLibrary`, so screens
don't change. Each device's own library stays the source of truth, and the cloud is how
devices catch up with each other.

- **Push.** A local save marks the puzzle as changed. Changes upload at most once a minute while
  playing (`AppConfig.Sync.PUSH_INTERVAL_MS`), and at once when a puzzle is closed, solved,
  reset or deleted, and on `onStop` or `pagehide`. A new puzzle uploads its photo and
  thumbnail before its document, so a document never names a missing photo. The list of
  changed puzzles is kept on the device, so it survives a restart.
- **Pull.** Pulls run at launch (once sign-in is restored), when the app comes back after a minute or more,
  and for one puzzle just before it opens. A pull asks for documents whose `updatedAt` is later
  than the last pull, minus a minute of overlap, since applying a change twice is harmless.
  There are no listeners, so solo play never holds a connection.
- **Photos download when needed.** A pulled puzzle arrives with its thumbnail. Its photo downloads the
  first time it's opened, behind the same progress ring rooms use. Offline, the card says
  "Connect to download this puzzle". A new phone with 30 puzzles fetches about 1.5 MB of
  thumbnails, not 30–60 MB of photos.
- **Deleting** writes a tombstone (`deleted: true`), so another device's copy isn't uploaded
  again. Tombstones are kept, since they're tiny. The photo is deleted once no other live puzzle
  of the player names its hash.
- **Conflicts** happen when the same puzzle is played on two devices between syncs:
  - v1: the board saved last (`savedAt`) wins whole.
  - Then: merge them. Boards already behave like the rooms' sync model (§8.4): joins only grow. The
    merged board joins every piece joined on either device, locks every group locked on
    either, and takes positions from the newer save. This is a pure `SavedBoard.merge` in
    `:core`, tested like the convergence test.
  - A reset bumps `boardEpoch`, and a newer epoch wins outright, so a deliberate restart
    isn't merged back into the old progress.
- **First sign-in on a device with puzzles** uploads them all, after the notice in §15.8.
  If two devices both had puzzles, both end up with both libraries.

### 15.5 Interfaces

Both live in `:core`, next to `OnlineClient`. `CloudLibrary` carries the record and board as
JSON strings, so `:online-firebase` never needs the library's types (like `RtdbWire`).

```kotlin
interface AccountService {
    /** Null while the player has only the anonymous identity that rooms use. */
    val account: StateFlow<Account?>
    /** What this build offers, e.g. [GOOGLE]. Empty hides Settings → Account. */
    val providers: List<SignInProvider>
    /** Links the current anonymous user if it can, otherwise signs in to the existing account. */
    suspend fun signIn(provider: SignInProvider): Account
    suspend fun signOut()
    /** Deletes the cloud library, then the user. May ask the player to sign in again first. */
    suspend fun deleteAccount()
}
data class Account(val uid: String, val name: String?, val email: String?, val provider: SignInProvider)
enum class SignInProvider { GOOGLE, APPLE, EMAIL_LINK }

/** The signed-in player's library in the cloud. */
interface CloudLibrary {
    suspend fun changesSince(cursor: String?): CloudChanges   // changed documents and the next cursor
    suspend fun get(id: String): CloudPuzzle?
    suspend fun put(puzzle: CloudPuzzle)
    suspend fun putPicture(hash: String, image: ByteArray, thumb: ByteArray, onProgress: (Float) -> Unit)
    suspend fun picture(hash: String, onProgress: (Float) -> Unit): ByteArray
    suspend fun thumbnail(hash: String): ByteArray
    suspend fun deletePictureIfUnused(hash: String)
}
class CloudPuzzle(
    val id: String, val record: String, val board: String?, val imageHash: String,
    val boardEpoch: Int, val savedAt: Long, val deleted: Boolean,
)
```

- **Changes to `PuzzleLibrary`:**
  - `imageBytes` can now download, so it takes an optional progress callback.
  - The list marks puzzles whose photo isn't on this device yet.
  - `PuzzleRecord` gains `boardEpoch`.
- **Firebase, in `:online-firebase`:**
  - `FirebaseAccountService`: Credential Manager and FirebaseAuth on Android, `firebase/auth` in the browser.
  - `FirestoreCloudLibrary`: Firestore and Storage on Android. In the browser it uses `firebase/firestore/lite`,
    which has no listeners or offline cache (this design needs neither) and is much smaller,
    plus `firebase/storage`.
  - Check how much the Firestore SDK adds to the APK.
- **Browser downloads** with `getBytes` need a CORS rule on the bucket for the site's address
  (and localhost, for `serve.sh`).

### 15.6 Rules
- **Firestore.**
  - Everything under `users/{uid}` is readable and writable only when `request.auth.uid == uid` and
    the sign-in provider isn't anonymous, so anonymous room players can't fill the storage.
  - A puzzle document needs a UUID id and `updatedAt == request.time`. The board must be
    ≤ 200 KB and the record must pass the same spec checks as rooms. `boardEpoch` never goes down.
- **Storage.**
  - `users/{uid}/images/…` and `thumbs/…` are for their owner only, not anonymous.
  - Names must be 64 hex characters plus `.webp`, and `contentType` must be `image/webp`.
  - Photos may be up to 8 MB and thumbnails up to 256 KB.
  - Files can be created and deleted, never overwritten.
- **Tests.** `rules-tests/` adds the Firestore and Storage emulators, with one test per allow
  path and one per expected denial, as now.
- **App Check** on Firestore, Storage and RTDB:
  - Android uses Play Integrity. Its default requires an app recognized by Play, so for sideloaded APKs set the
    console to check device integrity instead, or ship on Play first.
  - The browser uses reCAPTCHA.
- **Limits.** Rules can't cap how much one player stores. App Check, the per-file caps and a budget alert
  cover that for now. A nightly function that totals storage per player can come later.

### 15.7 Deleting an account

Google Play requires a way to delete an account from inside the app and from a web page, and the
deletion must cover the account's data.
- **Settings → Account → Delete account** asks once. It then deletes every puzzle document,
  photo and thumbnail, then `users/{uid}`, then the user. Firebase may ask the player to sign in again first.
- **The web page** is the same screen on the site, which is the whole app:
  `https://puttogether.pages.dev/settings`. That's the link for Play's Data safety form.
- **Backstop.** The Delete User Data extension (Blaze) deletes `users/{UID}` (recursively) and
  the `users/{UID}` Storage folder when a user is deleted, so a deletion cut off halfway still finishes.

### 15.8 Screens
- **Settings → Account**, at the top of Settings, shown only when a backend is set up:
  - Signed out: "Keep your puzzles on all your devices" and **Sign in with Google**.
  - Signed in:
    - name and email;
    - one status line ("Backed up just now", "Uploading 3 of 12…", "Waiting for a connection");
    - **Sign out** and **Delete account**.
- **Before the first sign-in**, a notice like the photo notice: "Signing in backs up your
  puzzles and their photos to your account, so they're on every device you sign in on. Only
  you can see them. They're deleted when you delete the puzzle or your account."
  **I agree** · **Not now**.
- **Home.**
  - A puzzle whose photo isn't here yet shows its thumbnail with a small cloud mark.
  - When signed in, deleting a puzzle asks "Delete from all your devices?".
- **Nowhere else.** No banners and no reminders (§9.1).
- **README.** Its Privacy section changes when this ships: a signed-in player's photos stay until
  they delete them.

### 15.9 Cost

Here is an example: 10,000 signed-in players with 30 puzzles each. Photo sizes are estimates, and the
prices are the list prices on 18 Dec 2026.

| | Amount | Per month |
| --- | --- | --- |
| Photos | 300K × ~1.5 MB ≈ 450 GB | ~$12 at $0.026/GB |
| Thumbnails | 300K × ~40 KB ≈ 12 GB | < $1 |
| Puzzle documents | 300K × ~20 KB ≈ 6 GB | ~$1 |
| Board uploads | ~60 writes per hour played. 2,000 player-hours a day is ~120K writes | ~$3–5 (20K writes a day are free) |
| Downloads | Thumbnails on new devices, photos when opened | Mostly inside Storage's free 100 GB a month |
| Sign-in | | Free up to 50K monthly active users |

That's about $20 a month, or $0.002 per player. Photos make up most of it. If that grows, Cloudflare
R2 ($0.015/GB and no download fees) can store them behind the same `CloudLibrary`.

### 15.10 M7 Accounts and sync
- **First:** Blaze with a budget alert, and App Check enforced.
- **Then, in order:**
  1. The Firestore and Storage rules, and their tests.
  2. `AccountService` with Google on both platforms: linking, the existing-account case,
     signing out, and Settings → Account.
  3. `CloudLibrary`, `SyncedPuzzleLibrary`, the notice, downloading photos when they're opened, and tombstones.
  4. Deleting an account, in the app and on the site, plus the extension.
  5. `SavedBoard.merge` in place of last-writer-wins.
- *Done when:*
  - a puzzle started on the phone carries on in the browser, at the same board, after signing in on both;
  - deleting it on one device removes it from the other, and it doesn't come back;
  - signing in on a second device that has its own puzzles leaves both libraries on both;
  - a puzzle played offline on two devices keeps every join from both (after step 5);
  - after deleting the account, nothing is left under `users/{uid}` in Firestore or Storage
    (checked on the emulators);
  - the rules suite passes, including that an anonymous user can't write under `users/`.

### 15.11 Decisions for you (and the defaults I'll use)
1. **Blaze for this.** *Default: yes, when sync is built,* with a budget alert. Spark has no Cloud Storage.
2. **Firestore for the library, RTDB stays for rooms.** *Default: yes* (§15.3).
3. **Which photo goes up.** *Default: the stored 3072 px photo.* The 1600 px room copy
   would cost a fraction as much to keep, but gives each device a different spec.
4. **Providers.** *Default: Google now, and Apple with an iOS app.*
5. **Signing out.** *Default: keep the puzzles on the device.*
6. **What syncs.** *Default: the library and the player's name, not settings.*

---

## Sources

- Jigsaw app features: [Jigsaw Puzzle⁺](https://apps.apple.com/app/id1571760112),
  [Jigsaws Galore](https://apps.apple.com/us/app/jigsaws-galore/id426250075?mt=12),
  [Jigsaw Bug](https://apps.apple.com/us/app/id804982722),
  [Everyday Jigsaw](https://apps.apple.com/app/everyday-jigsaw/id479491701),
  [Pure Jigsaw](https://apps.apple.com/us/app/-/id1513816072),
  [Jigsaw Puzzle (MobilityWare)](https://apps.apple.com/us/app/jigsaw-puzzle/id495583717),
  [Jigsaw Puzzles Epic](https://apps.apple.com/us/app/id796882776)
- Piece generation: [draradech generator discussion](https://community.glowforge.com/t/jigsaw-puzzle-generator/9284),
  [puzzle-paths (tab size and jitter ranges)](https://docs.rs/puzzle-paths/latest/src/puzzle_paths/lib.rs.html),
  [jigsawR](https://pjt222.github.io/jigsawR/gallery/random.html),
  [seeded spline cut patent](https://image-ppubs.uspto.gov/dirsearch-public/print/downloadPdf/6733384),
  [McNeel forum thread](https://discourse.mcneel.com/t/anyone-for-a-jigsaw-puzzle/214096)
- Multiplayer: [claim-based piece locking code lab](https://roomescapeartist.com/2021/06/06/how-build-multiplayer-jigsaw-web-app-code-lab/),
  [Jigly (CRDT jigsaw)](https://github.com/calvincheng/jigly),
  [Puzzel.org team jigsaw](https://puzzel.org/en/jigsaw/create),
  [Foony group moves](https://foony.com/games/jigsaw-puzzle-online)
- Firebase free tier: [Firebase pricing](https://firebase.google.com/pricing),
  [RTDB billing](https://firebase.google.com/docs/database/usage/billing),
  [RTDB limits](https://firebase.google.com/docs/database/usage/limits),
  [Firestore quotas](https://firebase.google.com/docs/firestore/quotas),
  [Cloud Storage Blaze requirement](https://firebase.google.com/docs/storage/faqs-storage-changes-announced-sept-2024),
  [Pricing plans](https://firebase.google.com/docs/projects/billing/firebase-pricing-plans)
- Glass: [Backdrop (Kyant0/AndroidLiquidGlass)](https://central.sonatype.com/artifact/io.github.kyant0/backdrop),
  [Backdrop docs](https://kyant.gitbook.io/backdrop),
  [KMP port (API-level table)](https://github.com/Kashif-E/KMPLiquidGlass),
  [Compose November '26 release](https://developer.android.com/blog/posts/jetpack-compose-november-2026-release)
- Accounts and sync (§15): [Firebase redirect best practices](https://firebase.google.com/docs/auth/web/redirect-best-practices),
  [Firestore pricing](https://firebase.google.com/docs/firestore/pricing),
  [Identity Platform pricing](https://cloud.google.com/identity-platform/pricing),
  [Play account deletion](https://support.google.com/googleplay/android-developer/answer/13327111),
  [Delete User Data extension](https://firebase.google.com/docs/extensions/official/delete-user-data),
  [App Check with Play Integrity](https://firebase.google.com/docs/app-check/android/play-integrity-provider),
  [App Review Guidelines 4.8](https://developer.apple.com/app-store/review/guidelines/#login-services),
  [R2 pricing](https://developers.cloudflare.com/r2/pricing)
- Minimal game UI: [Apple HIG: designing for games](https://developer.apple.com/design/human-interface-guidelines/designing-for-games.md),
  [Unity: game UI/UX basics](https://unity.com/blog/video-game-ui-ux-basics),
  [Google Play: building games with people in mind](https://medium.com/googleplaydev/how-to-build-mobile-games-with-people-in-mind-cdc480967fcc),
  [Gentle guidance in a minimalist puzzle game](https://contra.com/p/LXFPlXsr-okay-designing-gentle-guidance-for-frustrated-players)

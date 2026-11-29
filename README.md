# SONORA – Spotify lyrics inside your Minecraft world

Client-side **Fabric** mod for **Minecraft Java 26.2**. Detects what you're playing on Spotify, fetches timestamped
lyrics (LRCLIB or your own `.lrc` files), and floats them in your world in sync with the song. Song title fades into
the sky, a notification announces each new track, and a dark control panel (default key: **Up Arrow**) configures it all.

> ## Read this first – honest status
> The Java source in this folder is complete, but **it has never been compiled against the real Minecraft 26.2 jar or
> run inside the game.** It was produced in an environment with no internet access, so Gradle could not download
> Minecraft/Fabric.
>
> What *was* verified (run `dev-tests/run.sh`): everything that doesn't touch Minecraft – config, LRC parsing, sync clock,
> PKCE login, token encryption, lyric cache, polling, and end-to-end sync **against local fake Spotify/LRCLIB servers** –
> plus a crash/NaN/draw-count smoke test of the renderer and panel **through hand-written API stubs**.
>
> What was *not* verified: that the real Minecraft 26.2 / Fabric API signatures match my stubs, how anything actually
> looks, real Spotify/LRCLIB responses, in-game performance. Expect to fix a few compile errors on first build –
> see "If the build fails". They are confined to 7 small files.

## What changed in the final pass
* Build config now matches Fabric's official 26.2 post: Loom 1.17, Gradle 9.5.1, Loader 0.19.3, and Fabric API 0.156.0+26.2
  (a release that exists on Modrinth). Newer patch releases may exist; bump them from https://fabricmc.net/develop/template/.
* 26.2 moved screen handling from `Minecraft` to `Gui`. `McCompat` now resolves both API shapes by name at runtime and
  `SonoraMod` no longer touches `Minecraft#screen` directly (that read would not have compiled on 26.2).
* Removed placeholder URLs. Self-tests re-run: 106 core checks and the renderer/panel smoke test pass.
* No `gradlew` script or wrapper jar is included (they can't be generated without Gradle); run `gradle wrapper --gradle-version 9.5.1` once.
* Not provided: a compiled `.jar`. It has to be built on a machine with internet access (see Build).

## Build

Requirements: **JDK 25**, internet access.

```sh
gradle wrapper --gradle-version 9.5.1      # once, if you don't have the wrapper jar (or open the folder in IntelliJ)
./gradlew build
```
The mod is `build/libs/sonora-1.0.0+mc26.2.jar`. (`*-sources.jar` is for source distribution, don't install it.)
Test in a dev client with `./gradlew runClient`.

If Gradle can't resolve a version in `gradle.properties`, get current values from https://fabricmc.net/develop/template/
(Minecraft 26.2) and paste them in.

### If the build fails
All Minecraft/Fabric calls live in these files; everything else is plain Java and shouldn't need changes:

| File | Guesses to check |
|---|---|
| `mc/Gfx.java` | `GuiGraphicsExtractor` methods: `fill`, `fillGradient`, `text(Font, Component, x, y, color, shadow)`, `blit(...)` (12-int overload + colour), `enableScissor`, `pose()` (`pushMatrix/translate/scale/popMatrix`), `guiWidth/guiHeight` |
| `mc/McCompat.java` | screen open/read is resolved **reflectively** (`Gui#setScreen`/`Gui#screen()` per Fabric's 26.2 docs, falling back to `Minecraft#setScreenAndShow`), so it needs no change; still check: clipboard methods on `keyboardHandler`, `Util.getPlatform().openUri/openPath`, `player.getViewYRot/XRot`, `options.fov()`, `getCameraType()`, `isWindowActive()` |
| `mc/ArtTexture.java` | `NativeImage.read`, `new DynamicTexture(Supplier<String>, NativeImage)`, `TextureManager.register/release` |
| `mc/SonoraSounds.java` | `Registry.register`, `SoundEvent.createVariableRangeEvent`, `SimpleSoundInstance.forUI(event, pitch, volume)` |
| `mc/SonoraScreen.java`, `mc/HudEditScreen.java` | Screen overrides: `extractRenderState`, `mouseClicked(MouseButtonEvent, boolean)`, `mouseReleased`, `mouseDragged`, `mouseScrolled`, `keyPressed(KeyEvent)`, `charTyped(CharacterEvent)`, `onFilesDrop` |
| `mc/Keybinds.java` | `KeyMapping` constructor / `KeyMapping.Category.register`, `KeyMappingHelper.registerKeyMapping` |
| `SonoraMod.java` | `HudElementRegistry.addLast`, `DeltaTracker.getGameTimeDeltaPartialTick`, tick/lifecycle events |

The names assumed come from Fabric's 26.x porting guide (`Identifier`, `GuiGraphicsExtractor`, `KeyMappingHelper`, …).
If a call differs, fix it in that one bridge method.

## Spotify setup (once)
1. Go to https://developer.spotify.com/dashboard and create an app. Choose **Web API**.
2. Add the Redirect URI exactly: `http://127.0.0.1:8898/callback` (if you change the port in SONORA's Settings, change it here too).
3. Copy the app's **Client ID** (no secret is needed or used – SONORA uses PKCE).
4. In Minecraft press **Up Arrow → Settings**, paste the Client ID (Ctrl+V works), press **Connect**, approve in your browser.
5. Spotify apps in *development mode* only work for accounts you add under **User Management** in the dashboard
   (including yours), and Spotify's rules for new apps change – check the dashboard/docs if you get a 403.

Your login is stored encrypted (AES-GCM) in `config/sonora/spotify.dat` with the key in `config/sonora/secret.key`.
That keeps it out of plain-text configs and exports; it does not protect against malware running as your OS user.
Delete both files (or press Disconnect) to forget the login.

## Lyrics
* Default provider: **LRCLIB** (free, timestamped). Results are cached on disk (`config/sonora/cache/lyrics`).
* If no *synced* lyrics exist, SONORA says so on the Overview page and shows nothing – it never fakes timing.
* **Your own lyrics:** drop `Artist - Title.lrc` into `config/sonora/lrc/`, or copy LRC text and press *Import LRC from
  clipboard* (Settings), or drag a `.lrc` file onto the open panel. Imports win over everything else.
* *Sync offset* (Lyrics page) nudges timing ±3 s.
* Pause/seek are noticed at the next Spotify poll (default 1.5 s; Performance → Update frequency). Lyrics may briefly
  run ahead after a pause and then correct themselves – that's the cost of polling Spotify's API.

## Using it
* **Up Arrow** opens the panel (rebind in Settings or Minecraft Controls). The game keeps running behind it.
* Pages: Overview, Skies (title), Lyrics, Styles (11 presets), HUD (visibility, **drag-and-resize layout editor**,
  HUD sounds), Performance, Settings (Spotify, lyrics, keybind, import/export/reset), Information.
* The menu is silent. Sounds (all original, generated, CC0-style – see below) play only for: lyric appearing, song change,
  title appearing, notification – each individually toggleable with its own volume, rate-limited, and never on seek/resync.
* Config: `config/sonora/config.json`. Export/import via Settings (the Client ID is excluded from exports).

## How "floating in the world" works
Lyrics and the sky title are text drawn in screen space, **positioned from the world direction you're looking** (camera yaw/pitch + FOV).
Lyrics trail your view with a soft spring; the sky title is pinned to a fixed compass direction, so it slides across the
sky as you turn. This works identically in first and third person and is robust to rendering API changes, but it is not
true 3D geometry (no occlusion by terrain). "Font" offers Default/Bold/Italic/Bold-Italic; Blur Fade is an
approximation (layered soft copies), and glow/outline are drawn the same way.

## Modrinth publishing
1. Create a project at https://modrinth.com/dashboard/projects (type **Mod**, client-side only, license MIT).
2. Upload `build/libs/sonora-1.0.0+mc26.2.jar` as version `1.0.0`; loader **Fabric**; game version **26.2**; dependency **Fabric API (required)**.
3. Use the description from this README; add screenshots (the project icon is `assets/sonora/icon.png`).
4. Before publishing, check the project slug matches `https://modrinth.com/mod/sonora` (used in `fabric.mod.json`, `ui/Ui.java` and the User-Agent sent to LRCLIB). Add your issue tracker URL under `contact.issues` if you have one.
5. Tell users it needs their own Spotify Client ID (above).
Test the jar in a real 26.2 client first.

## Project layout
```
src/main/java/dev/sonora/
  config/   settings, presets, atomic debounced saving, import/export/reset
  spotify/  PKCE auth, encrypted token store, adaptive polling, drift-correcting SyncClock
  lyrics/   LRC parser, LRCLIB client, disk/memory cache, manual imports
  engine/   SonoraEngine (current line, seek/pause logic), album art decoding
  render/   transitions, glow/outline text, lyrics/title views, world projection, HUD
  ui/       widget toolkit, 8 pages, layout editor      mc/  the Minecraft bridge (see table)
dev-tests/  run.sh – self-tests that need only a JDK
```
Sound effects were synthesised for this project (sine/harmonic tones with echo) – no third-party audio. Not affiliated with Spotify.

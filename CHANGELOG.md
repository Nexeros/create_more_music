# Changelog

All notable changes to **Create: More Music** are documented in this file.

## [1.0.2] - 2026-12-26

### Added
- **Windows `ffmpeg` Auto-Detection & Client Config:**
  - Robust `ffmpeg` executable lookup across `PATH`, WinGet, Scoop, Chocolatey, standard install directories (`C:\ffmpeg\bin`, etc.), fresh Windows Registry `PATH` queries, `<game_dir>/ffmpeg.exe`, and `where.exe`.
  - New client config option `ffmpegPath` in `config/create_more_music-client.toml` to manually point to a custom `ffmpeg` binary if needed.
  - Added unit tests covering `resolveFfmpegExecutable()` and converting an MP3 with attached cover art into valid mono `.ogg`.

### Fixed
- **Album Art Conversion Failure:** Added `-vn -map 0:a:0` to the `ffmpeg` command so embedded cover-art streams in `.mp3`/`.flac` files no longer break `.ogg` muxing.
- **Clearer Conversion Errors:** Separated missing-`ffmpeg` errors from actual audio conversion failures in the Linked Jukebox GUI.
- **Gradle / CI Dependency Resolution:** Configured Create's Maven dependency as non-transitive and declared Ponder, Flywheel, and Registrate explicitly so both local builds and GitHub Actions release builds resolve cleanly.

## [1.0.1] - 2026-12-26

### Added
- Authentic Create-style hover tooltips via `TooltipModifier` (`ItemDescription.Modifier` + short hover line expanding into `_highlighted_` summary and numbered `Condition`/`Behaviour` usage guides on **Shift**), localized in both `en_us` and `pl_pl`.
- GitHub Actions release workflow (`.github/workflows/release.yml`) to build and publish JARs automatically on `v*` tags.

## [1.0.0] - 2026-12-26

### Added
- **Items & Data Component:**
  - `create_more_music:track_info` data component (`UUID trackId`, `String title`, `String fileName`, `int durationSeconds`) with full `Codec` & `StreamCodec`.
  - `empty_disk`, `unpressed_disk`, and `pressed_disk` items with custom track title/duration tooltips and `create:pressing` Mechanical Press recipe preserving `TrackInfo` via `RecipeApplierMixin`.
- **Blocks & Wireless Linking:**
  - `linked_jukebox` (16-slot playlist, 1 burner slot, redstone rising-edge play/pause, comparator output, Create-styled GUI, Sequential/Shuffle order, Off/Loop Playlist/Loop Single modes, 0–100% volume slider).
  - `linked_speaker` with smart horizontal/Shift-vertical placement, active state texture, and actionbar frequency readout on right-click.
  - Reuses Create's `LinkBehaviour` / `ValueBoxTransform.Dual` for Blue & Red frequency slots matching strictly by `Item` + `DataComponents.CUSTOM_NAME`.
- **Visuals & 3D Models:**
  - Thin 1 px brass-framed front panels with shaded **Blue (upper)** and **Red (lower)** inner backgrounds shared across both `linked_speaker` and `linked_jukebox`.
  - Subtle 3D recessed cavities (`0.75` px linking sockets on both blocks; `1.0` px top disc slot on `linked_jukebox`) with `cullface` disabled on interior faces and `minecraft:block/block` parent for crisp 3D inventory icons.
  - Custom `AudioLinkBlockEntityRenderer` sampling exterior front-face light so inserted link-slot items are never darkened by interior AO.
  - Full English (`en_us`) and Polish (`pl_pl`) localizations.
- **Audio Pipeline & Contraption / Aeronautics Support:**
  - Client-side native OS file picker (`TinyFileDialogs`) + async `ffmpeg` conversion to mono 44.1 kHz Ogg Vorbis (`.mp3`, `.wav`, `.flac`), 32 KB chunked upload/download, and local client cache.
  - Single-source-per-jukebox OpenAL + `STBVorbis` engine with stereo→mono PCM downmix, `AL_SEC_OFFSET` sync, and `SpatialAudioBlender` for smooth energy-weighted multi-speaker L/R panning with near-field softening and exponential smoothing.
  - Fixed `STBVorbis` native buffer deallocation using `LibCStdlib.nfree(MemoryUtil.memAddress0(pcm))`.
  - `AudioNetworkManager` (`SavedData`) with 5-tick grace period for seamless Create Contraption assembly/disassembly migration, plus soft-compat **Create: Aeronautics / Sable 2.x** sub-level transforms.

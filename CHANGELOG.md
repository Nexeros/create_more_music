# Changelog

All notable changes to **Create: More Music** are documented in this file.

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
  - Authentic Create-style hover tooltips via `TooltipModifier` (`ItemDescription.Modifier` + short hover line expanding into `_highlighted_` summary and numbered `Condition`/`Behaviour` usage guides on **Shift**).
  - Full English (`en_us`) and Polish (`pl_pl`) localizations.
- **Audio Pipeline & Contraption / Aeronautics Support:**
  - Client-side native OS file picker (`TinyFileDialogs`) + async `ffmpeg` conversion to mono 44.1 kHz Ogg Vorbis (`.mp3`, `.wav`, `.flac`) + 32 KB chunked upload/download + local client cache.
  - Single-source-per-jukebox OpenAL + `STBVorbis` engine with stereo→mono PCM downmix, `AL_SEC_OFFSET` sync, and `SpatialAudioBlender` for smooth energy-weighted multi-speaker L/R panning with near-field softening and exponential smoothing.
  - Fixed `STBVorbis` native buffer deallocation using `LibCStdlib.nfree(MemoryUtil.memAddress0(pcm))`.
  - `AudioNetworkManager` (`SavedData`) with 5-tick grace period for seamless Create Contraption assembly/disassembly migration, plus soft-compat **Create: Aeronautics / Sable 2.x** sub-level transforms.

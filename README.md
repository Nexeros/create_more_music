# Create: More Music

A **Create 6.x** addon for **Minecraft 1.21.1 (NeoForge)** that adds wireless **Linked Jukeboxes**, **Linked Speakers**, custom pressable **Music Disks**, smooth multi-speaker 3D spatial audio, and full **Create Contraption** & **Create: Aeronautics** airship support.

---

## Features

- **Custom Music Disks (`.ogg`, `.mp3`, `.wav`, `.flac`):**
  - Craft an **Empty Disk**, load it into a **Linked Jukebox**, enter a song title, and pick any audio file from your OS file picker.
  - Non-OGG formats (`.mp3`, `.wav`, `.flac`) are converted asynchronously **client-side** to mono 44.1 kHz Ogg Vorbis via local `ffmpeg` — the server only ever receives, validates (`OggS`), stores, and serves `.ogg` files.
  - Press the resulting **Unpressed Disk** under a **Create Mechanical Press** to turn it into a playable **Music Disk** while preserving its title, duration, and unique track UUID via Minecraft 1.21.1 Data Components (`create_more_music:track_info`).
- **Wireless Linking (Create `LinkBehaviour`):**
  - Both **Linked Jukebox** and **Linked Speaker** share matching thin brass-framed, 3D-recessed **Blue (first)** and **Red (second)** frequency sockets on their front face.
  - Right-click either socket with any item (including anvil-renamed items for distinct channels!) to set the frequency. Right-clicking a speaker outside the sockets shows its current Blue/Red link status.
  - The Linked Jukebox GUI also mirrors the Blue/Red frequency slots so they stay synced with the block face.
- **16-Slot Linked Jukebox & Redstone Support:**
  - Holds up to **16 pressed disks** with Play/Pause, Previous, Next, Order (**Sequential / Shuffle**), Loop (**Off / Loop Playlist / Loop Single**), and a **0–100% Volume slider**.
  - Supports **redstone rising-edge toggling** and **comparator output** (`0` when stopped, `1–15` based on the active playlist slot).
- **Smooth Multi-Speaker Spatial Audio:**
  - Uses **one OpenAL source per active jukebox channel** to avoid phase/flanger artifacts across multi-speaker rooms.
  - Blends listener-relative **L/R stereo panning and distance attenuation** smoothly across any number of linked speakers using energy-weighted direction vectors, near-field softening, and exponential smoothing.
  - Tracks are streamed in 32 KB chunks on demand and cached client-side at `<game_dir>/create_more_music_cache/<trackId>.ogg`.
- **Contraption & Aeronautics Airship Support:**
  - Both blocks include Create `MovementBehaviour` implementations (plus `MovingInteractionBehaviour` for toggling jukeboxes directly on contraptions).
  - Playback migrates seamlessly between static world positions, moving **Create Contraptions** (trains, bearings, pistons, gantries), and **Create: Aeronautics** physics ships via soft-compat **Sable 2.x** coordinate transforms.
- **Localization:** Includes full **English (`en_us`)** and **Polish (`pl_pl`)** translations.

---

## Quick Start Guide

1. **Craft the components:**
   - **Empty Disk:** 8× Dried Kelp surrounding 1× Brass Sheet
   - **Linked Speaker:** Brass Casing + Redstone Link + Brass Casing / Copper Sheet + Note Block + Copper Sheet / Iron Sheet + Dried Kelp + Iron Sheet
   - **Linked Jukebox:** Brass Casing + Redstone Link + Brass Casing / Copper Sheet + Jukebox + Copper Sheet / 3× Iron Sheet
2. **Burn a track:**
   - Place an **Empty Disk** in the Linked Jukebox's burner slot, type a song title, and click **Select File & Burn**.
   - Wait for conversion (if needed) and upload to finish — you'll get an **Unpressed Disk**.
3. **Press the disk:**
   - Run the **Unpressed Disk** under a **Create Mechanical Press** (belt or depot) to produce a playable **Music Disk**.
4. **Link speakers & play:**
   - Place **Linked Speakers** around your base, train, or airship. By default the front Blue/Red linking sockets face toward you (hold Shift while placing for `UP`/`DOWN` orientation).
   - Set matching items in the **Blue** and **Red** sockets on both the jukebox and speakers, insert your pressed disks into the 16-slot playlist, and hit **Play**!

---

## Requirements & Installation

| Requirement | Version |
|---|---|
| Minecraft | `1.21.1` |
| NeoForge | `21.1.219+` (`21.1.247+` if using Create: Aeronautics) |
| [Create](https://modrinth.com/mod/create) | `6.0.10+` (**Required**) |
| Create: Aeronautics + [Sable](https://modrinth.com/mod/sable) | `1.3.3+` / `2.0.x` (*Optional*) |
| `ffmpeg` (on client) | Optional — needed only for `.mp3`/`.wav`/`.flac` conversion (`.ogg` works natively). Auto-detected on `PATH`, **WinGet/Scoop/Chocolatey**, common folders (`C:\ffmpeg\bin`), **Windows Registry `PATH`**, `<game_dir>/ffmpeg.exe`, or explicit `ffmpegPath` in `config/create_more_music-client.toml`. |

1. Drop `create_more_music-neoforge-1.21.1-1.0.2.jar` into your `mods/` folder on **both client and server**.
2. Make sure Create `6.0.10+` is installed alongside it.

---

## Server Configuration

Generated per-world at `<world_dir>/serverconfig/create_more_music-server.toml`:

```toml
[audio]
    # Maximum allowed .ogg track upload size in megabytes (1..100)
    maxTrackSizeMb = 15
    # Maximum distance in blocks at which linked speakers can be heard (16..256)
    maxHearingDistance = 64
```

Uploaded server tracks are stored under `<world_dir>/create_more_music_tracks/<trackId>.ogg`.

---

## Building from Source

Requires **Java 21**. Dependencies (Create, Ponder, Flywheel, and Registrate) resolve automatically via Gradle/Maven; just run:

```bash
./gradlew clean build
```

The built mod JAR will be output to `build/libs/create_more_music-neoforge-1.21.1-1.0.2.jar`.

---

## License

Licensed under the [MIT License](LICENSE).

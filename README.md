# Kuon on Android, native

An experimental port of *Kuon* (FromSoftware, PS2, 2004; the US disc, SLUS-21007) to native
Android ARM64. The game's main-processor code is translated to C++ ahead of time and compiled for
ARM64. There is no PS2 emulator inside, and no JIT or interpreter for the main processor.

It is built on [ps2-port-engine](https://github.com/danielgomesvieira2000/ps2-port-engine) by
Daniel Gomes Vieira.

> [!WARNING]
> **Download this project only from this GitHub page.** Do not download it from piracy websites.
> Their copies may have viruses hidden inside.

**There is no APK here, and nothing of the game.** A built APK contains the game's translated code,
which is not ours to share. You build it yourself from your own disc. Please don't ask for a disc
image, a BIOS or an APK.

## State

A personal learning experiment, not a finished product.

| What | State |
|---|---|
| Starts, title menu, playable with touch controls, sound, saves | Works on the test phone |
| Speed at 720p | About 60 pictures a second in almost all of the last sessions |
| Short dips at some full-screen effects | Open: 22-39 pictures a second for 2-5 seconds, cause not found |
| The whole game from start to end | **Not tested** |
| 30 minutes without a crash | Not measured yet |

| GPU | State |
|---|---|
| Mali-G720 (POCO X8 Pro) | The only phone it was played on |
| Adreno (Snapdragon) | Prepared, **not tested on a real phone** |
| Other MediaTek phones | Prepared, not tested. PowerVR GPUs are the least certain |

It needs Android 10 or newer, a 64-bit ARM processor and Vulkan 1.1.

What runs in an interpreter, for now: the game's own sound modules on the PS2's second processor
(IOP), and any VU microprogram that was not recorded before the build.

More about how it got here: [docs/PROGRESS.md](docs/PROGRESS.md).

## What this port adds to the engine

- lanterns that no longer blink on Mali (a missing barrier between two render passes)
- much less work for the GPU and fewer copies back to the PS2's video memory
- the picture comes back after leaving the app
- fallbacks for GPUs without dual-source blending, and for older Adreno and Mali drivers
- touch controls with icons for what they do in the game, a layout editor and a fixed or free stick
- a start menu: 480p, 720p or 1080p, 30 or 60 FPS, and a small performance display
- an automatic recording of a slow picture, to find its cause later

The first commit is the engine as it was, so the next one shows every change to it.

## Build

On Windows. The build was only done there, so expect to adjust things on another system.

You need:

- your own disc image of the US version, as `Kuon.iso` in this folder
- Git with Git Bash, Python 3.10 or newer, CMake, Ninja and a JDK
- the Android SDK with NDK **30.0.16248370**, build-tools 36 and a platform
- Visual Studio with C++: only for the translation step and the PC build

Run these in Git Bash, in this folder.

1. Get the libraries the engine uses:

   ```sh
   mkdir -p deps/bin
   git clone --depth 1 -b v1.4.363 https://github.com/KhronosGroup/Vulkan-Headers deps/vulkan_headers
   git clone --depth 1 -b vulkan-sdk-1.4.363.0 https://github.com/zeux/volk deps/volk
   git clone --depth 1 -b release-3.4.18 https://github.com/libsdl-org/SDL deps/sdl3
   git clone --depth 1 -b vulkan-sdk-1.4.363.0 https://github.com/KhronosGroup/glslang deps/glslang
   git clone --depth 1 -b vulkan-sdk-1.4.363.0 https://github.com/KhronosGroup/SPIRV-Cross deps/spirv_cross
   ```

   Build glslang for Windows and put its `glslang.exe` in `deps/bin/`.

2. Take the program from your disc and translate it. The results stay on your computer:

   ```sh
   python engine/tools/isotool.py extract Kuon.iso SLUS_210.07 -o games/kuon/extracted/
   python engine/tools/analyze.py --game games/kuon
   python -u kuon_lift.py --game games/kuon --emit --csv --jobs 5
   ```

3. Build the APK:

   ```sh
   python -u kuon_android.py --game games/kuon apk
   ```

   It is done only if the last line starts with `apk:`. It compiles one file at a time, for a
   computer with 4 GB of memory; set `KUON_JOBS=4` for example if yours has more. A signing key is
   made the first time. Keep it: an update installs only when signed with the same key.

4. Copy your disc image to the phone and install the APK with `adb install -r`. The app asks for
   the disc image.

For full speed, VU microprograms are also translated ahead of time. They are recorded from a run
with `--vu-record` into `games/kuon/build/vu_programs.txt` before step 3 (see
[engine/docs/PORTING.md](engine/docs/PORTING.md)). They are the game's code too, so they are not here.

These steps come from the notes of the working setup. They have not been repeated from a fresh
clone yet.

**Do not share the APK you build, or anything in `games/kuon/src`, `extracted` or `build`.**

## What is in here

- `engine/`: ps2-port-engine at commit `65c46e9`, with this port's changes
- `games/kuon/port/`: what only Kuon needs, such as its file streaming and sound calls
- `kuon_*.py`: the build steps for this setup
- `scripts/`: tests on the PC and on the phone, and the Ghidra scripts used to study the program

## Licence

MIT ([LICENSE](LICENSE)), as ps2-port-engine. It covers the code written for these projects, not
the game. An APK also has SDL 3 (zlib licence), volk and sse2neon (MIT) built in, and SMAA (MIT, in
`engine/gpu/third_party/smaa`).

The GitHub mark in the app only links to this page; it belongs to GitHub.

Kuon is a game by FromSoftware. This project is not connected with FromSoftware or Sony.

## Contributors

| Who | What |
|---|---|
| [aerozouw](https://github.com/aerozouw) | Project owner: direction and all testing on the phone |
| [Claude](https://claude.com/claude-code) (Anthropic) | Port code, written with Claude Code |
| Fadhillah Pasha | Lent a laptop for this project |
| Annisa | Lent a laptop for this project |

## Credits

- [Daniel Gomes Vieira](https://github.com/danielgomesvieira2000) and everyone who works on
  [ps2-port-engine](https://github.com/danielgomesvieira2000/ps2-port-engine): this port stands on
  their work.
- [Mulberry](https://github.com/weirdbeardgame/Mulberry), the Kuon decompilation: its function
  names helped to read the program.
- SDL, volk, sse2neon, glslang, SPIRV-Cross, SMAA and Ghidra.

**Special thanks to my friends Fadhillah Pasha and Annisa, who lent me their laptops for this
project.**

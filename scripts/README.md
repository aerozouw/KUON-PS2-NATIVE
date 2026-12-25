# Scripts

Experimental, written for one computer and one phone.

- `runtest.sh`, `gate.sh`, `play*.sh`, `memwatch.ps1`, `wavlevel.py`: scripted runs of the PC build
- `ghidra/`: scripts for Ghidra with the PS2 processor extension
- `phone-rig/`: runs the game's library from `adb shell`, without the app. `launch.c` opens a library
  and calls its `SDL_main`; `rig.cpp` is that entry for a library with the renderer only. With
  `--gs-replay <capture>/replay.bin <folder>` it draws a recorded picture again, to compare two
  versions of the renderer on the same GPU.

`make_names.py` in the root needs `symbol_addrs.txt` from Mulberry in a folder `mulberry/`.

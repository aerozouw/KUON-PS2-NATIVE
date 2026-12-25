#!/usr/bin/env python3
"""EXPERIMENTAL wrapper around engine/tools/android.py for Kuon (engine files unchanged).

    python -u kuon_android.py --game games/kuon build     # libkuon.so for arm64-v8a
    python -u kuon_android.py --game games/kuon apk       # ...and the APK

The APK holds translated game code: for your own phone only, never to be shared.
"""
import os
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(ROOT, "engine", "tools"))
sys.path.insert(0, os.path.join(ROOT, "engine"))
# The test signing key stays with this experiment, not in ~/.android.
os.environ.setdefault("PS2_ANDROID_KEYSTORE", os.path.join(ROOT, "android-test-key.jks"))

import port  # noqa: E402
import android  # noqa: E402

# One compiler at a time: the laptop has 4 GB of memory (KUON_JOBS=n changes it).
port._build_jobs = lambda: max(1, int(os.environ.get("KUON_JOBS", "1")))


def _path_tool(*parts):
    """CMake and Ninja from PATH, not from Visual Studio (not installed here)."""
    import shutil
    found = shutil.which(os.path.splitext(parts[-1])[0])
    if not found:
        raise SystemExit("android: %s is not on PATH" % parts[-1])
    return found


port._visual_studio_tool = _path_tool


def _prepare_androidpc():
    """What android.py takes from a PC build, from deps/ instead: glslang and SDL's Java sources."""
    import shutil
    deps = os.path.join(ROOT, "androidpc", "_deps")
    tool = os.path.join(deps, "glslang-build", "StandAlone", "glslang.exe")
    if not os.path.isfile(tool):
        os.makedirs(os.path.dirname(tool), exist_ok=True)
        shutil.copy2(os.path.join(ROOT, "deps", "bin", "glslang.exe"), tool)
    java = os.path.join("android-project", "app", "src", "main", "java")
    if not os.path.isdir(os.path.join(deps, "sdl3-src", java)):
        shutil.copytree(os.path.join(ROOT, "deps", "sdl3", java), os.path.join(deps, "sdl3-src", java))


_prepare_androidpc()
android.pc_build = lambda game: os.path.join(ROOT, "androidpc")


def _icon(game, size: int) -> bytes:
    """A plain icon drawn here (no game art): a red disc on black."""
    import struct
    import zlib
    half, rows = size / 2, b""
    for y in range(size):
        rows += b"\0" + b"".join(
            b"\xb0\x20\x18\xff" if (x - half) ** 2 + (y - half) ** 2 < (size * 0.32) ** 2 else b"\x10\x0c\x0c\xff"
            for x in range(size))
    chunk = lambda kind, data: (struct.pack(">I", len(data)) + kind + data
                                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


android.icon_png = _icon
if __name__ == "__main__":
    raise SystemExit(android.main())

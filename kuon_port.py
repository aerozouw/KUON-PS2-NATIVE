#!/usr/bin/env python3
"""EXPERIMENTAL wrapper around engine/tools/port.py for Kuon (engine files unchanged).

Uses the clang-cl of the Android NDK (see kuon_lift.py) and lets VS 2026's STL
accept clang 21, through the CL environment variable that clang-cl reads.

    python -u kuon_port.py --game games/kuon build
    python -u kuon_port.py --game games/kuon run -- --timeout 20
"""
import os
import sys

ROOT = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(ROOT, "engine", "tools"))
sys.path.insert(0, os.path.join(ROOT, "engine"))
CLANG = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\ndk\30.0.16248370\toolchains\llvm"
                           r"\prebuilt\windows-x86_64\bin\clang-cl.exe")
os.environ["CL"] = "/D_ALLOW_COMPILER_AND_STL_VERSION_MISMATCH"

import port  # noqa: E402

port._clang_cl = lambda: CLANG
port._build_jobs = lambda: 3   # clang needs far less memory than the 2.5 GB port.py allows for
if __name__ == "__main__":
    raise SystemExit(port.main())

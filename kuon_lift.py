#!/usr/bin/env python3
"""EXPERIMENTAL wrapper around engine/tools/lift.py for Kuon (engine files unchanged).

MSVC's /O2 stalls for a long time on some of Kuon's large lifted functions, so
verification is compiled with the clang-cl that ships in the Android NDK, with
the flags the port build uses (engine/host/CMakeLists.txt: /O2 /EHsc /arch:AVX2, no fused multiply-add).
_ALLOW_COMPILER_AND_STL_VERSION_MISMATCH: VS 2026's STL asks for clang 22, the NDK has 21.

    python -u kuon_lift.py --game games/kuon --emit --csv --jobs 5
"""
import glob
import os
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(ROOT, "engine", "tools"))
sys.path.insert(0, os.path.join(ROOT, "engine"))
NDK = os.path.expandvars(r"%LOCALAPPDATA%\Android\Sdk\ndk\30.0.16248370"
                         r"\toolchains\llvm\prebuilt\windows-x86_64\bin")
CLANG = os.path.join(NDK, "clang-cl.exe")
FLAGS = ["/nologo", "/std:c++17", "/O2", "/EHsc", "/arch:AVX2", "/clang:-ffp-contract=off", "/W0",
         "/D_ALLOW_COMPILER_AND_STL_VERSION_MISMATCH"]
WORKERS = 3   # 8 cores, 13.8 GB of RAM

import lift  # noqa: E402
from ps2decomp import cppcheck, liftcheck  # noqa: E402


def _build(sources, work_dir, parallel):
    work_dir = os.path.abspath(work_dir)
    os.makedirs(work_dir, exist_ok=True)
    out = subprocess.run('"%s" >nul && set' % cppcheck.find_vcvars(), shell=True,
                         capture_output=True, text=True).stdout
    env = dict(line.partition("=")[::2] for line in out.splitlines())
    names = []
    for path in sources:
        with open(path, encoding="utf-8") as handle:
            names += [m.group(1) for m in liftcheck.DEFINITION.finditer(handle.read())]
    harness = os.path.join(work_dir, "lift_harness.cpp")
    with open(harness, "w", encoding="utf-8") as handle:
        handle.write(liftcheck.harness_source(names))
    runtime = os.path.join(cppcheck.RUNTIME, "src")
    everything = [os.path.abspath(p) for p in sources] + [harness] + [
        os.path.join(runtime, n) for n in ("eefpu.cpp", "lifted_support.cpp", "vu0.cpp")]
    objects = []

    def one(path):
        obj = os.path.join(work_dir, "cc_" + os.path.basename(path)[:-4] + ".obj")
        started = time.time()
        r = subprocess.run([CLANG, *FLAGS, "/c", "/I" + os.path.join(cppcheck.RUNTIME, "include"),
                            path, "/Fo" + obj], capture_output=True, text=True, env=env)
        print("    %s %s rc=%d %.0fs" % (time.strftime("%H:%M:%S"), os.path.basename(path),
                                         r.returncode, time.time() - started), flush=True)
        return obj, r.returncode, r.stdout + r.stderr

    with ThreadPoolExecutor(WORKERS) as pool:
        results = list(pool.map(one, everything))
    log = "\n".join(text for _, code, text in results if code)
    if log:
        errors = [line for line in log.splitlines() if "error" in line]
        # lift.build finds the function by "path(line)"; clang-cl prints path(line,col).
        import re
        raise cppcheck.CompileError(re.sub(r"\((\d+),\d+\)", r"(\1)", "\n".join(errors) or log[-2000:]))
    objects = [obj for obj, _, _ in results]
    cppcheck._BUILDS += 1
    dll = os.path.join(work_dir, "lifted_%d_%d.dll" % (os.getpid(), cppcheck._BUILDS))
    r = subprocess.run([CLANG, "/nologo", "/LD", *objects, "/Fe" + dll],
                       capture_output=True, text=True, env=env)
    if r.returncode:
        raise cppcheck.CompileError(r.stdout + r.stderr)
    print("    linked %s" % os.path.basename(dll), flush=True)
    return dll


liftcheck._build = _build

if __name__ == "__main__":
    raise SystemExit(lift.main())

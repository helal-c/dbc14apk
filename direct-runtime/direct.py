#!/usr/bin/env python3
"""Independent DBC14 device-side runtime prototype (Termux + ARM64 Hangover).
No Winlator files, no root, no automatic downloads, no game distribution.
"""
import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import secrets
import shutil
import struct
import subprocess
import sys
import tempfile
import time
from display_config import dimensions,sync_game_ini

ROOT = Path.home() / ".local/share/dbc14-direct"
RESOLUTIONS = {"smooth": "960x540", "balanced": "1280x720", "hd": "1920x1080"}
MACHINES = {0x14C: ("x86", 0x10B), 0x8664: ("x64", 0x20B)}
MAX_PE_HEADER = 16 * 1024 * 1024
MAX_DLL_SIZE = 128 * 1024 * 1024

class RuntimeError_(Exception):
    pass

def pe_arch(path, dll=False):
    with Path(path).open("rb") as f:
        header = f.read(64)
        if len(header) != 64 or header[:2] != b"MZ":
            raise RuntimeError_("Not a Windows PE file: " + str(path))
        offset = struct.unpack_from("<I", header, 60)[0]
        if offset < 64 or offset > MAX_PE_HEADER:
            raise RuntimeError_("Invalid PE header offset")
        f.seek(offset)
        coff = f.read(24)
        if len(coff) != 24 or coff[:4] != b"PE\0\0":
            raise RuntimeError_("Invalid PE signature")
        machine, _, _, _, _, optional_size, flags = struct.unpack("<HHIIIHH", coff[4:])
        if machine not in MACHINES or optional_size < 2:
            raise RuntimeError_("Unsupported PE architecture")
        magic = f.read(2)
        arch, expected_magic = MACHINES[machine]
        if len(magic) != 2 or struct.unpack("<H", magic)[0] != expected_magic:
            raise RuntimeError_("Inconsistent PE optional header")
        if bool(flags & 0x2000) != dll or not flags & 0x0002:
            raise RuntimeError_("Expected a DLL" if dll else "Expected an executable")
        return arch

def sha256(path):
    h = hashlib.sha256()
    with Path(path).open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()

def game_info(folder):
    root = Path(folder).expanduser().resolve(strict=True)
    exe = root / "cricket14.exe"
    data = root / "data-0.blobset.pc"
    if not exe.is_file() or not data.is_file() or data.stat().st_size == 0:
        raise RuntimeError_("Select your own installed DBC14 directory containing cricket14.exe and data-0.blobset.pc")
    return root, exe, pe_arch(exe)

def backend_env(arch, emulator):
    if arch == "x64" and emulator != "fex":
        raise RuntimeError_("This Hangover prototype requires FEX for x64 Windows programs.")
    return {"HODLL": "wowbox64.dll" if emulator == "box64" else "libwow64fex.dll",
            "HODLL64": "libarm64ecfex.dll"}

def prefix_for(arch, emulator, renderer):
    # Distinct prefixes prevent benchmark experiments from touching the old APK's saves.
    backend_env(arch, emulator)
    return ROOT / "prefixes" / (arch + "-" + emulator + "-" + renderer)

def executable(name):
    p = shutil.which(name)
    if not p:
        raise RuntimeError_("Missing Termux package command: " + name)
    return p

def local_display(value):
    if not re.fullmatch(r":[0-9]{1,3}(?:\.0)?", value):
        raise RuntimeError_("Use a local X11 display such as :1, not a remote server.")
    return value

def environment(args, arch, prefix):
    env = os.environ.copy()
    # Do not inherit Winlator or other Wine-prefix/translation overrides.
    for key in list(env):
        if key.startswith(("WINE", "DXVK_", "BOX64_", "FEX_", "VK_", "DBC14_PAD_")) or key in ("HODLL", "HODLL64"):
            env.pop(key)
    env.update(backend_env(arch, args.emulator))
    env.update(WINEPREFIX=str(prefix), DISPLAY=local_display(args.display))
    env["WINEDEBUG"] = "-all" if not args.debug else "+timestamp,+pid,+seh"
    if args.icd:
        icd = Path(args.icd).expanduser().resolve(strict=True)
        if not icd.is_file() or icd.suffix != ".json":
            raise RuntimeError_("ICD must be a local Vulkan driver JSON file.")
        parsed = json.loads(icd.read_text(encoding="utf-8"))
        if not isinstance(parsed.get("ICD", {}).get("library_path"), str):
            raise RuntimeError_("Invalid Vulkan ICD manifest")
        env["VK_DRIVER_FILES"] = str(icd)
        env["VK_ICD_FILENAMES"] = str(icd)
    if args.renderer == "dxvk":
        env["WINEDLLOVERRIDES"] = "d3d9=n"
        env["DXVK_HUD"] = "fps,frametimes,devinfo"
        env["DXVK_LOG_LEVEL"] = "info"
        env["DXVK_LOG_PATH"] = str(prefix / "logs")
        env["DXVK_STATE_CACHE_PATH"] = str(prefix / "cache")
    else:
        env["WINEDLLOVERRIDES"] = "d3d9=b"
    if args.touch:
        env["WINEDLLOVERRIDES"] += ";xinput1_3=n"
    return env

def check_host(args, arch, env):
    if platform.machine().lower() not in ("aarch64", "arm64") or not os.environ.get("PREFIX"):
        raise RuntimeError_("Run the device launcher in ARM64 Termux, not desktop Python.")
    wine = executable("hangover-wine")
    xinfo = executable("xdpyinfo")
    result = subprocess.run([xinfo], env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10)
    if result.returncode:
        raise RuntimeError_("Start Termux:X11 first and use the same display number.")
    if args.renderer == "dxvk":
        vulkan = executable("vulkaninfo")
        probe = subprocess.run([vulkan, "--summary"], env=env, text=True, stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT, timeout=30)
        if probe.returncode:
            raise RuntimeError_("Vulkan probe failed. Try WineD3D or verify the device driver.")
        print(probe.stdout[:16000])
        names = re.findall(r"deviceName\s*=\s*([^\r\n]+)", probe.stdout, re.I)
        if not names or all(re.search(r"llvmpipe|lavapipe|SwiftShader|software", n, re.I) for n in names):
            raise RuntimeError_("No hardware Vulkan device confirmed; do not benchmark software rendering as DXVK.")
    return wine

def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    fd, temp = tempfile.mkstemp(prefix=".dbc14-", dir=path.parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            json.dump(value, f, indent=2)
            f.write("\n")
        os.replace(temp, path)
    finally:
        if os.path.exists(temp):
            os.unlink(temp)

def dll_target(prefix, arch):
    folder = prefix / "drive_c/windows" / ("syswow64" if arch == "x86" else "system32")
    if not folder.is_dir() or not folder.resolve().is_relative_to(prefix.resolve()):
        raise RuntimeError_("Expected a WoW64 Wine prefix; Windows system directory missing.")
    return folder / "d3d9.dll"

def install_dxvk(prefix, arch, source, expected):
    if not source or not expected or not re.fullmatch(r"[0-9a-fA-F]{64}", expected):
        raise RuntimeError_("DXVK setup needs your local official d3d9.dll and its SHA-256.")
    src = Path(source).expanduser().resolve(strict=True)
    if src.name.lower() != "d3d9.dll" or not 0 < src.stat().st_size <= MAX_DLL_SIZE:
        raise RuntimeError_("Select the official D3D9 DLL for the game's architecture.")
    if pe_arch(src, dll=True) != arch or sha256(src) != expected.lower():
        raise RuntimeError_("DXVK architecture or checksum mismatch.")
    target = dll_target(prefix, arch)
    fd, temp = tempfile.mkstemp(prefix=".dbc14-", dir=target.parent)
    os.close(fd)
    try:
        shutil.copyfile(src, temp)
        if sha256(temp) != expected.lower():
            raise RuntimeError_("DXVK copy verification failed.")
        os.replace(temp, target)
    finally:
        if os.path.exists(temp):
            os.unlink(temp)
    atomic_json(prefix / "dxvk.json", {"arch": arch, "sha256": expected.lower()})

def verify_dxvk(prefix, arch):
    try:
        m = json.loads((prefix / "dxvk.json").read_text())
    except (OSError, ValueError) as e:
        raise RuntimeError_("Run setup with the verified DXVK DLL before play.") from e
    target = dll_target(prefix, arch)
    if m.get("arch") != arch or not target.is_file() or sha256(target) != m.get("sha256"):
        raise RuntimeError_("Installed D3D9 DLL differs from the verified setup.")

def touch_target(prefix, arch):
    return dll_target(prefix, arch).with_name("xinput1_3.dll")

def install_touch(prefix, arch, source, expected):
    if not source or not expected or not re.fullmatch(r"[0-9a-fA-F]{64}", expected):
        raise RuntimeError_("Touch setup needs the CI-built xinput1_3.dll and its SHA-256.")
    src = Path(source).expanduser().resolve(strict=True)
    if src.name.lower() != "xinput1_3.dll" or not 0 < src.stat().st_size <= MAX_DLL_SIZE:
        raise RuntimeError_("Select the matching Direct Engine input bridge.")
    if pe_arch(src, dll=True) != arch or sha256(src) != expected.lower():
        raise RuntimeError_("Input bridge architecture or checksum mismatch.")
    dest = touch_target(prefix,arch)
    fd,temp = tempfile.mkstemp(prefix=".dbc14-pad-",dir=dest.parent)
    os.close(fd)
    try:
        shutil.copyfile(src,temp)
        if sha256(temp) != expected.lower():
            raise RuntimeError_("Input bridge copy verification failed.")
        os.replace(temp,dest)
    finally:
        if os.path.exists(temp): os.unlink(temp)
    atomic_json(prefix / "touch.json", {"arch":arch,"sha256":expected.lower()})

def verify_touch(prefix, arch):
    try:
        meta=json.loads((prefix / "touch.json").read_text())
    except (OSError,ValueError) as e:
        raise RuntimeError_("Initialize the touch-specific prefix first.") from e
    target=touch_target(prefix,arch)
    if meta.get("arch") != arch or not target.is_file() or sha256(target) != meta.get("sha256"):
        raise RuntimeError_("Installed input bridge failed verification.")

def windows_path(path):
    # Wine's default Z: drive points at the native root in this dedicated prefix.
    p = str(Path(path).resolve())
    if not p.startswith("/") or "\n" in p or "\r" in p:
        raise RuntimeError_("Invalid game path.")
    return "Z:" + p.replace("/", "\\")

def command(args, root, exe, arch):
    prefix = prefix_for(arch, args.emulator, args.renderer)
    if args.touch:
        prefix = prefix.with_name(prefix.name + '-touch')
    prefix.mkdir(parents=True, exist_ok=True)
    env = environment(args, arch, prefix)
    wine = check_host(args, arch, env)
    (prefix / "logs").mkdir(exist_ok=True)
    (prefix / "cache").mkdir(exist_ok=True)
    with (prefix / "session.lock").open("a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError as e:
            raise RuntimeError_("A session already uses this prefix.") from e
        if args.action == "setup":
            # Use builtin D3D9 while Wine initializes its own private prefix.
            init = dict(env, WINEDLLOVERRIDES="d3d9=b")
            subprocess.run([wine, "wineboot", "-u"], env=init, check=True, timeout=300)
            if not (prefix / "system.reg").is_file():
                raise RuntimeError_("Wine prefix initialization did not finish.")
            if args.renderer == "dxvk":
                install_dxvk(prefix, arch, args.dll, args.sha256)
            if args.touch:
                install_touch(prefix, arch, args.pad_dll, args.pad_sha256)
            atomic_json(prefix / "runtime.json", {"arch": arch, "emulator": args.emulator, "renderer": args.renderer, "touch": args.touch})
            print("Initialized", prefix)
            return 0
        if not (prefix / "system.reg").is_file() or not (prefix / "runtime.json").is_file():
            raise RuntimeError_("Initialize this isolated runtime with setup first.")
        if args.renderer == "dxvk":
            verify_dxvk(prefix, arch)
        if args.touch:
            verify_touch(prefix, arch)
            env["DBC14_PAD_TOKEN"] = secrets.token_hex(16)
            env["DBC14_PAD_PORT"] = str(20000 + secrets.randbelow(40000))
            print("Local pairing code:", env["DBC14_PAD_PORT"] + ":" + env["DBC14_PAD_TOKEN"], flush=True)
            print("Enter the code in the patched X11 host; then return to Termux and start.", flush=True)
            if not sys.stdin.isatty():
                raise RuntimeError_("Interactive pairing requires a terminal.")
            input("Press Enter to launch: ")
        resolution = args.screen_size or RESOLUTIONS[args.profile]
        dimensions(resolution)
        if args.action == "run": print(sync_game_ini(prefix,resolution),flush=True)
        target = exe
        if args.action == "probe":
            target = Path(args.probe_exe).expanduser().resolve(strict=True)
            if pe_arch(target) != arch:
                raise RuntimeError_("Controller probe must match the game's executable architecture.")
        cmd = ([wine, str(target)] if args.action == "probe" else
               [wine, "explorer", "/desktop=DBC14," + resolution, windows_path(target)])
        log = prefix / "logs" / (time.strftime("%Y%m%d-%H%M%S") + "-" + str(os.getpid()) + ".log")
        started = time.monotonic()
        print("Runtime:", prefix, "\nLog:", log, "\nUse a separate game-folder copy; the old APK prefix is not used.")
        with log.open("wb") as out:
            # No shell, no DRM changes, no process-wide kill.
            result = subprocess.run(cmd, cwd=root, env=env, stdout=out, stderr=subprocess.STDOUT)
        atomic_json(log.with_suffix(".json"), {"renderer": args.renderer, "emulator": args.emulator,
            "resolution": resolution, "architecture": arch, "exit_code": result.returncode,
            "wall_seconds": round(time.monotonic()-started, 3), "mode": args.action})
        return result.returncode

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("inspect", "setup", "run", "probe"))
    parser.add_argument("--game", required=True, help="Directory of your legitimately installed PC game")
    parser.add_argument("--emulator", choices=("auto", "box64", "fex"), default="auto")
    parser.add_argument("--renderer", choices=("wined3d", "dxvk"), default="wined3d")
    parser.add_argument("--profile", choices=RESOLUTIONS, default="balanced")
    parser.add_argument("--display", default=":1")
    parser.add_argument("--screen-size",help="Verified landscape X11 render size")
    parser.add_argument("--icd", help="Explicit local driver manifest; never selected automatically")
    parser.add_argument("--dll", help="Local official DXVK d3d9.dll")
    parser.add_argument("--sha256", help="Expected SHA-256 of that DLL")
    parser.add_argument("--debug", action="store_true")
    parser.add_argument("--probe-exe", help="Path to the matching Windows XInput probe")
    parser.add_argument("--touch", action="store_true", help="Use the experimental, isolated XInput 1.3 bridge")
    parser.add_argument("--pad-dll", help="Matching Direct Engine xinput1_3.dll")
    parser.add_argument("--pad-sha256", help="Expected SHA-256 of the input bridge")
    args = parser.parse_args(argv)
    try:
        root, exe, arch = game_info(args.game)
        if args.action == "inspect":
            print(json.dumps({"architecture": arch, "exe_sha256": sha256(exe),
                              "game_dir": str(root), "data_present": True}, indent=2))
            return 0
        if args.emulator == "auto":
            args.emulator = "box64" if arch == "x86" else "fex"
        if args.action == "probe" and not args.probe_exe:
            raise RuntimeError_("--probe-exe is required")
        return command(args, root, exe, arch)
    except (OSError, ValueError, RuntimeError_, subprocess.SubprocessError) as e:
        print("DBC14 Direct:", e, file=sys.stderr)
        return 2

if __name__ == "__main__":
    sys.exit(main())

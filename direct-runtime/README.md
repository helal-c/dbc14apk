# DBC14 Direct — experimental independent runtime

**Phase 3 / Android host integration prototype, not a standalone game APK or a verified playable port.**
This branch preserves the working v1.2 Android app and adds a separate runtime under this directory. It does not compile, depend on, copy or launch Winlator. No proprietary game files, activation bypasses, or modifications to the installed game are included. You supply your own legitimate PC copy and any official client/account required by that copy.

## Why Hangover first?

DBC14's Steam requirements list Direct3D 9.0c and a controller. Its actual executable architecture must be detected from your copy, not assumed. Hangover executes native ARM64 Wine system calls outside x86 emulation and offers Box64 or FEX as Windows-side CPU translators. This may reduce CPU overhead compared with translating Wine itself; it is not a proven FPS increase. Termux provides native ARM64 Hangover packages, avoiding an extra proot guest in the initial experiment.

Architecture:
- ARM64 Termux + Hangover Wine
- x86 PE: compare wowbox64.dll and libwow64fex.dll; x64 PE: FEX
- Termux:X11 direct display (separate app initially)
- WineD3D baseline, optional official DXVK D3D9 with architecture and SHA-256 checks
- Explicit Vulkan ICD selection, no blanket GPU driver or unsupported feature overrides
- Independent prefixes, GPU probe, logs, real frame-time CSV comparison
- Windows XInput diagnostic for dual sticks, triggers, and simultaneous inputs

Official upstream references:
- https://store.steampowered.com/app/216260/Don_Bradman_Cricket_14/
- https://github.com/AndreRH/hangover
- https://github.com/termux/termux-packages/tree/master/x11-packages/hangover-wine
- https://github.com/termux/termux-x11
- https://github.com/doitsujin/dxvk/wiki/Driver-support

## Device prerequisites (developer test, not end-user install)

Use current trusted Termux and its matching official Termux:X11 add-on from their upstream projects. Install the X11 repository and the ARM64 packages through Termux's signed package manager; confirm they are available for the device:

    pkg install x11-repo
    pkg install python termux-x11-nightly hangover-wine hangover-wowbox64 hangover-libwow64fex hangover-libarm64ecfex xorg-xdpyinfo

For the DXVK experiment, install a compatible Vulkan loader/driver and vulkan-tools through the signed repository. For supported Adreno GPUs the Freedreno ICD is a candidate, not a guarantee. The latest DXVK is not necessarily compatible. First validate with vulkaninfo and a hardware Vulkan device. Select an official DXVK D3D9 DLL version whose actual Vulkan features and Wine requirements are satisfied, and verify the source download before computing the DLL hash.

In Termux, grant shared storage access using its documented mechanism, and start Termux:X11 on a local display (do not expose X11 on TCP):

    termux-x11 :1 -nolisten tcp

Use a separate copy of your game folder for experiments to protect the original installation. Use the Android Termux:X11 window. From another Termux session in this directory:

    python direct.py inspect --game "$HOME/storage/downloads/DBC14"
    python direct.py setup --game "$HOME/storage/downloads/DBC14" --emulator box64
    python direct.py run --game "$HOME/storage/downloads/DBC14" --emulator box64

Omit --emulator to auto-select Box64 for x86 and FEX for x64. Use --emulator fex for a separate x86 FEX comparison. If the selected emulator cannot run the game, stop and inspect the log rather than bypassing error checks. For DXVK, use --renderer dxvk --dll /path/to/official/d3d9.dll --sha256 EXPECTED_HASH on setup, then --renderer dxvk on run. Optionally supply --icd /path/to/verified/driver.json to both. The DXVK experiment uses a dedicated prefix. Do not copy the current app's system or prefix.

The probe command launches the matching CI-built xinput-probe-x86.exe or xinput-probe-x64.exe in the same runtime. A physical controller may not be forwarded by the display stack. The probe distinguishes this issue from game-specific behavior. Phase 2 adds a source-level native touch-to-XInput bridge. Actual game compatibility is unverified.

## Benchmark acceptance

Test the current v1.2 app and Direct with the same legal game copy, resolution, driver, scene and phone state. Use real frame-duration CSVs with a frame_ms column captured after warm-up (for example from a compatible device-side frame trace); do not use guessed data, a HUD screenshot alone, or Wine exit time to calculate FPS.

    python benchmark.py baseline.csv direct.csv

Repeat three matched runs at 540p and 720p. Record average FPS, 1% low, p95/p99 frame time, visible glitches, battery temperature, and input behavior. Require stable batting/bowling/fielding, save/load and no sustained thermal regression before migration. A frame-cap or performance gain is not asserted until measured.

## Remaining engineering gates
1. Verify on an actual ARM64 Android phone: Wine prefix boot, display, hardware Vulkan and legal game startup.
2. Test the Phase 2 XInput 1.3 bridge on Android with the probe and the game; verify fast analog flicks and multi-touch. Other XInput DLL versions and DirectInput remain unsupported by this shim.
3. Build an independent Android host/display integration with properly licensed runtime payloads, native audio, lifecycle and save migration. Termux phase is not the final standalone APK.
4. Compare matched performance against the working Winlator-based v1.2. Release only after device acceptance and stable signing.

The source checks and PE probe compilation in CI do not constitute an Android gameplay test. The existing main branch and APK remain unchanged.


## Phase 2: native Android controller and experimental XInput 1.3 bridge

Original in-app Java touch view: independent LS/RS, D-pad, ABXY, shoulders, triggers, stick clicks, Start/Back, sensitivity, haptics and neutral state on pause/focus loss. Fixed-size packets use IPv4 loopback and a random 128-bit per-launch pairing code. The Windows bridge returns neutral input after 350ms without a valid packet. No root, global overlay or accessibility permission is needed by the added controller.

Developer test only: build a matching default-flavor Termux:X11 client and companion package from the pinned source. Review upstream GPL obligations, package signing and existing installation compatibility before replacing anything.

    git clone https://github.com/termux/termux-x11.git x11-upstream
    git -C x11-upstream checkout cc507ac9659b74b48a8cb97363128f1fdb827bd1
    git -C x11-upstream submodule update --init --recursive
    python patch_x11.py x11-upstream

CI checks Java against android.jar, verifies patch anchors, checks the Java/C packet test vector and builds the Windows probes and bridge DLLs. Full native X11 compilation, installation and gameplay are separate gates.

Use an isolated game copy and the matching CI DLL with its SHA256SUMS.txt:

    python direct.py setup --game /path/to/game --touch --pad-dll /path/to/x86/xinput1_3.dll --pad-sha256 EXPECTED_HASH
    python direct.py probe --game /path/to/game --touch --probe-exe /path/to/xinput-probe-x86.exe

Enter the displayed pairing code at PAIR in the patched X11 host, return to the terminal and press Enter, then switch back. Test both sticks, triggers, and trigger+RS. Inspect the probe log before trying run. Use x64 DLL/probe if inspect reports x64; keep the same renderer/emulator options as setup. The game executable and main APK are not patched.

Only XInput 1.3, player 1, polled state. No DirectInput, headset audio, guest rumble or keystroke queue; undocumented ordinals are not exported. Use only in the isolated offline DBC14 experiment, never other games, protected multiplayer software or the original Windows installation. Game compatibility and latency are not yet established on Android. No performance claim until measured.


## Phase 3 — independent Android display host

The v1.2 Winlator-based APK is frozen as the user benchmark; development is only on direct-runtime. The new host uses the pinned GPL Termux:X11 display engine, original DirectPadView controller and a separate application ID, com.dbc14.direct.host. The build is ARM64 only. The companion package and commands are separately named dbc14-x11-host, dbc14-x11 and dbc14-x11-preference, with their loader under libexec/dbc14-x11; they are not supposed to overwrite regular Termux:X11. The launcher checks the exact APK certificate SHA-256 at runtime, explicitly (not a disabled Java assertion). The CI key is temporary per run; always use APK and companion from the SAME run. This is a developer artifact, not a public upgrade/release. A dedicated stable release key and proper distribution procedure remain necessary.

The integration workflow clones the exact pinned X11 source/submodules, patches the display host, builds the native X server plus matching shell loader/companion, checks APK identity and native ARM64 library, and packages checksums, upstream source reference, corresponding source and license. The display source remains GPL, including modifications. No Winlator files, proprietary DBC14 files or activation bypasses are included.

Device-side developer testing: use a separate legal game directory. Install the matching host and companion only after source/build verification, and retain your current game APK. Install trusted Termux Hangover dependencies and xkeyboard-config. Do not run other X11 sessions during initial testing. The Python coordinator opens display :14 locally, waits for xdpyinfo, opens the independent host, then starts setup/run/probe using the existing isolated Wine prefix; it stops only the X11 process it created. Pairing is still manual, and the two-package test architecture is not the final user-facing design.

    python host_session.py setup --game /path/to/game
    python host_session.py run --game /path/to/game --profile smooth

For the controller test, pass --touch and the matching Phase 2 input bridge DLL and SHA-256 to setup; run probe with the matching probe EXE. Do not assume the shim supports all game APIs. See Phase 2 instructions.

Acceptance before a unified APK: boot on a real Android device, X11 render, confirm Hangover runs the game, verify DXVK hardware driver, test touch and saves, then integrate runtime payload and Android process lifecycle under one app identity. A unified runtime installer requires careful Android executable-storage/linker handling, licensing, and signed runtime manifests. There is no verified FPS gain yet.

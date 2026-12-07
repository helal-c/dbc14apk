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

The v1.2 Winlator-based APK is frozen as the user benchmark; development is only on direct-runtime. The new host uses the pinned GPL Termux:X11 display engine, original DirectPadView controller and a separate application ID, com.dbc14.xtremexbd (permanent ID) / com.dbc14.xtremexbd.dev (CI test ID). The build is ARM64 only. The companion package and commands are separately named dbc14-x11-host, dbc14-x11 and dbc14-x11-preference, with their loader under libexec/dbc14-x11; they are not supposed to overwrite regular Termux:X11. The launcher checks the exact APK certificate SHA-256 at runtime, explicitly (not a disabled Java assertion). The CI key is temporary per run; always use APK and companion from the SAME run. This is a developer artifact, not a public upgrade/release. A dedicated stable release key and proper distribution procedure remain necessary.

The integration workflow clones the exact pinned X11 source/submodules, patches the display host, builds the native X server plus matching shell loader/companion, checks APK identity and native ARM64 library, and packages checksums, upstream source reference, corresponding source and license. The display source remains GPL, including modifications. No Winlator files, proprietary DBC14 files or activation bypasses are included.

Device-side developer testing: use a separate legal game directory. Install the matching host and companion only after source/build verification, and retain your current game APK. Install trusted Termux Hangover dependencies and xkeyboard-config. Do not run other X11 sessions during initial testing. The Python coordinator opens display :14 locally, waits for xdpyinfo, opens the independent host, then starts setup/run/probe using the existing isolated Wine prefix; it stops only the X11 process it created. Pairing is still manual, and the two-package test architecture is not the final user-facing design.

    python host_session.py setup --game /path/to/game
    python host_session.py run --game /path/to/game --profile smooth

For the controller test, pass --touch and the matching Phase 2 input bridge DLL and SHA-256 to setup; run probe with the matching probe EXE. Do not assume the shim supports all game APIs. See Phase 2 instructions.

Acceptance before a unified APK: boot on a real Android device, X11 render, confirm Hangover runs the game, verify DXVK hardware driver, test touch and saves, then integrate runtime payload and Android process lifecycle under one app identity. A unified runtime installer requires careful Android executable-storage/linker handling, licensing, and signed runtime manifests. There is no verified FPS gain yet.

## Phase 4 — XtremeXBD identity, fullscreen and install-over updates

Permanent application ID is com.dbc14.xtremexbd. Automatic CI builds deliberately use com.dbc14.xtremexbd.dev and disposable signing keys, so they cannot poison the permanent installation. A stable-ID developer build is opt-in via the workflow's stable_id input, on direct-runtime only. It refuses to build without the owner's encrypted GitHub Actions secrets DBC14_DIRECT_KEYSTORE_B64 (PKCS12 with alias direct-host), DBC14_DIRECT_KEY_PASSWORD, and DBC14_DIRECT_CERT_SHA256 (lowercase SHA-256 of the DER public certificate). Keep an encrypted offline backup of the key; never commit it or paste it into chat. No permanent key has been provisioned by this change. Version codes use 1000 + host workflow run number and future final APKs must use greater version codes and this same certificate. The host/companion still must match. This is not a standalone release or a published GitHub release.

The host defaults to immersive, landscape, cutout-aware and no reserved keyboard strip. host_session.py measures the native landscape X11 size and sets a render size at the chosen quality height with matching aspect ratio, rounded to an X11-compatible width. Use --dev for CI test builds. --aspect-mode stretch uses 16:9 render stretched across the host as a fallback if a game rejects ultrawide; it may distort the image. --native-size can explicitly specify physical landscape dimensions if the X server reports an inaccurate initial size. Example: 2400x1080 display at balanced targets 1600x720; at 16:9 the same profile uses 1280x720. The launcher attempts to synchronize width, height and borderless in the isolated Wine prefix only, with backup. It skips ambiguous or shared user folders. Some game-rendered letterboxing or unsupported resolutions may remain, and Android system/cutout restrictions vary; no universal full-screen guarantee before device testing.

The disconnected host screen has Install app update. Select a locally downloaded APK; it checks package ID, newer version code and the installed signing certificate before invoking Android's normal installer. No silent installation, no automatic downloads and no uninstall requirement when identity/signing match. A development APK with a different test certificate is rejected. Device acceptance, runtime bundling and owner key provisioning remain required.

## Phase 5 — contextual cricket controls

The Direct Host starts every new paired game session in MENU (neutral Xbox labels), rather than carrying Batting into a bowling session. A small always-accessible toolbar offers MENU / BAT / PACE / SPIN / FIELD and PAD settings. Tap a tab between deliveries to update all contextual labels immediately; no mapping or game input is sent for the mode tab itself except neutralizing previous input. Each control also retains its original Xbox button name. Fielding and spin have separate mode labels. A short help page is available under PAD. The selected mode is not persisted across new pairings or a display disconnect.

Mappings are based on the DBC14 controller guide (https://steamcdn-a.akamaihd.net/steam/apps/216260/manuals/Manual_DB14.pdf) and are labels, not game actions remapped or automated. Pace/spin and fielding labels are tested against known mappings. Controls remain visible, including keys with no special action. Runtime does not yet receive verified innings/delivery state from the game; it does not infer batting/bowling from button presses or automate switching. A user can switch immediately without opening a menu. Native geometry is tested at nine landscape ratios (1.25:1 through 3:1), but actual cutouts, view focus, game behavior and touch accuracy still need physical device acceptance. Existing v1.2 app remains untouched.


## Phase 6 — private embedded X11 display self-test

This experimental feature starts the native X11 server from the app's own non-exported bound :direct_engine process, using Android's public service binding API and a private per-session TMPDIR. It bypasses the Termux shell loader and the external TCP knock listener in embedded mode. Keyboard data is packaged from the CI runner's installed xkb-data with its license and package version. X11 uses a fresh MIT-MAGIC-COOKIE-1 credential and -nolisten tcp. A small built-in X11 protocol client draws a four-colour chart and edge stripes, tests authenticated connection, queries root size and waits for drawing-command round trips. It cannot prove that pixels appeared on a real phone. On the disconnected developer host, tap Embedded display self-test; stop it with the in-app button. Do not run an external X11 session at the same time. It does not launch Wine or the game. The bound server stops with its owning activity; the external development path is retained.

Why this matters: the next gate is verifying a real private display on an ARM64 Android device, then compiling/packaging native Wine/Hangover and dependencies for this app rather than copying Termux binaries with hard-coded paths. Current Hangover package uses a Termux-specific prefix plus native libraries, and its executable/linker behavior on modern Android needs separate verification. This patch does not claim a standalone game APK, automatic game-mode detection or a performance improvement. Contextual controls remain manual until reliable game-frame or explicit state signals are validated. The v1.2 app is not changed.

## Phase 7 — app-specific native Wine build

Fixed a malformed host workflow and an embedded-server Binder readiness bug. The new native workflow pins Termux package recipes at 03e9cd534fced86f571412e33e5865575db9566b, builds Hangover and its dependency tree from source for com.dbc14.xtremexbd.dev (no -i/-I reuse of com.termux binaries), and records the builder image digest. Runtime package dependencies are resolved from locally compiled DEBs, with no package postinstall scripts executed. Native ARM64 ELF files are separated from Windows PE/data files, checksummed and mapped to APK-compatible library names; the manifest preserves original paths for installation. Wine loader paths are patched for PackageManager-owned executable/library locations rather than writable executable data or a lowered target SDK. Package license/source review, native process execution and actual game startup remain acceptance requirements. The native pipeline is not a public APK release and must fail rather than silently substitute generic Termux packages.


## Phase 8 — single-app game startup integration

The Android host now has an explicit Import legal game ZIP and Play entry. Import uses the Android document picker, a bounded staged extraction, game PE architecture validation and atomic private game-folder replacement. The career profile is stored separately and is not deleted when importing or updating runtime. It does not provide game files or bypass licensing. The game action is disabled with a clear explanation when the native payload is absent.

A native-payload build is selected by the Direct Host workflow's native_run_id input, which requires a successful Direct native source build on direct-runtime and a matching compiled app ID. The runtime manifest and data are embedded in the APK, ARM64 native files are extracted by Android PackageManager and verified against original SHA-256 checksums. The APK installer checks the manifest, stages PE/data files, links the installed native files to the compiled private prefix, and rolls back failed runtime activation. No lowered Android target SDK or execution of native ELF files extracted into writable app storage is required by this design. Actual linker behavior still needs a device test.

On Play the embedded service verifies the runtime, sets an adaptive landscape resolution, waits for authenticated private X11, probes wine --version, initializes a private Wine profile, attempts local PulseAudio, syncs private graphics configuration, installs the matching signed XInput bridge DLL, pairs the touch controller automatically over loopback, and launches the user's cricket14.exe with WineD3D as a baseline. The session lock prevents imports while playing. Stop requests the isolated wineserver to shut down before stopping its private service process. This path is not yet verified on Android; an actual game process start and exit are not evidence of smooth gameplay, Vulkan rendering, or automatic cricket context detection. No final stable-ID APK is ready without the native runtime build, owner signing secrets, GPU/audio/input/save acceptance and licensing review.

## Phase 9 — graphics verification and combined build wiring

The optional offline DXVK v1.10.3 D3D9 backend is compiled from exact upstream commit e4fd5e9e8d335e8a2c0814829207cbd421f7e40e for both guest architectures. The signed APK includes a small synthetic D3D9 Present probe; selection checks Android Vulkan 1.1, a real D3D9 HAL device and successful Present, and the DXVK log for its version and obvious software-renderer names. A failure reverts to WineD3D. No FPS improvement is claimed, no game executable is modified, and this experimental path is intended for offline play only. DXVK HUD reports actual runtime FPS where supported. Game support is still unknown until tested on physical Android hardware.

Future successful native builds can call the Android host build within the same Actions run, passing the matching verified native payload without requiring a separate manual build. Permanent ID builds require a native payload built for that exact ID and the owner-provided certificate/keystore. CI dev keys remain disposable and cannot update the final app. An already running native build uses its original workflow snapshot and will need to be integrated using its successful run ID; this change deliberately avoids restarting that long build. The final APK is not a released artifact until native startup, graphics, audio, input, save retention and stable update installation have been verified on-device. Automatic game-context detection remains unimplemented; mode tabs work independently of the renderer.

Permanent versionCode is now supplied explicitly (greater than 1000, within Android's limit, and strictly greater than the last distributed permanent build). Do not derive production version ordering from independent workflow run counters. Native permanent builds check for required signing secrets before starting the expensive compile. DXVK preserves the original Wine D3D9 DLL/link and restores it after a clean shutdown or on the next startup after interruption; the career profile is shared between graphics modes, not re-created for each renderer.

## Phase 9 follow-up — compiler compatibility and explicit native handoff

The pinned DXVK 1.10.3 build uses an explicit C++ cstdint include for every translation unit (modern MinGW GCC). Its compatibility diff, exact source commit and license are retained. Combined developer builds stage graphics separately and may fall back to a WineD3D-only APK if compilation fails, with a graphics build report; permanent-ID builds require the graphics build to succeed. APK verification checks the complete four-file optional graphics set when present. No unverified or partial DXVK files are installed.

For a completed earlier native build on this branch, a push of direct-runtime/combined-request.json with {"native_run_id":47825806143,"stable_id":false,"release_version_code":0} is an explicit integration request (replace the example ID with the successful run). The new workflow checks that the run succeeded and that its payload artifact exists before invoking the host workflow. Do not submit the request while native compilation is in progress. This avoids changing main or relying on workflow_dispatch availability for workflows that exist only on direct-runtime. No request is submitted until a matching successful native artifact exists.

The embedded game startup panel now disappears once the game process starts so it cannot obstruct the controller's right shoulder buttons. PAD provides a confirmation-protected Exit game action, and the external developer pairing remains separate. A Startup diagnostics screen shows the last startup status, runtime presence, Android ABI/API and the bounded tail of the private Wine log. It can export a reviewed text report through Android's document picker. No automatic upload, device identifiers or pairing token are collected; review any game-generated messages before sharing. Actual layout, logs, runtime and save behavior still need a real-device test.

## Validated graphics reuse and one-off combined build request

DXVK D3D9 source validation succeeded at run 47829618640. The combined developer build request pins the existing native run 47825806143 and its exact source commit, and uses the successful graphics artifact only if the compiler script, probe source and graphics workflow are byte-identical to the requested checkout. The validation checks source revision, all four PE binaries, architectures and SHA-256 before including the graphics assets. The bounded, read-only GitHub Actions handoff waits for the already-running native compile instead of restarting it; if the native run fails, expires or produces no verified payload, it stops without assembling a combined APK. This is a developer integration run with com.dbc14.xtremexbd.dev and not a permanent signed release. No changes to main or the existing v1.2 APK.

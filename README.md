## v1.3 – Stadium touch layout

- New in-game filled dual joystick rings, color-coded ABXY, rounded shoulder buttons, D-pad direction highlighting and press feedback; existing XInput bindings are unchanged.
- Existing saved profiles are retained. First launch migrates to a new Stadium profile once. Controls → Use new Stadium layout resets it explicitly; Restore previous saved layout switches back if available.
- Use the modern/classic toggle on the launcher or switch style from the in-game menu. The profile editor retains its upstream editing appearance.
- Source layout rectangle bounds checked at 16:9 through 2.4:1. Device rendering, touch behavior and gameplay remain acceptance tests.

# Don Bradman Cricket 14 — Android community edition

Unofficial compatibility launcher for your legally installed PC copy of Don Bradman Cricket 14. It is not an official Big Ant mobile release or a native port. No copyrighted game executables, textures, roster saves, or game data are distributed here.

## v1.2 – Combined mobile update
- Manual Classic/Batting/Bowling/Fielding label modes; mappings are unchanged. Labels are guidance and must be checked against the PC game control help.
- Analog gain/dead-zone controls, optional touch vibration, 540p/720p/1080p profiles, FPS/RAM/CPU HUD and keep-awake setting.
- Quick access dashboard, safe graphics recovery preset, existing roster import and rollback.
- Portable top-level SAV/config ZIP backups in Download/DBC14-SaveBackups, daily pre-launch backups, restore with pre-restore backup.
- User-initiated release check and verified APK download/installer. Requires a public release containing DBC14-Mobile.apk with GitHub SHA-256 digest and the same signing key; CI debug artifacts are not signed release updates.
- Android Recents resumes existing sessions; no guarantee of resume after process termination. No new game data included.
- Device gameplay, save round trip, update signing and performance remain acceptance tests.

## v0.8 – Mobile gameplay test
- Dedicated absolute left/right analog sticks, phone-oriented layout and retained triggers, buttons and D-pad.
- Existing four-direction trackpad profiles are migrated into a separate copy; old profiles and game saves are retained. Reset creates a fresh profile.
- Touch axes are sent together with a radial dead zone; rapid deflection/release states are queued independently. Touch cancellation and focus loss neutralize the gamepad.
- Touch mode reserves player 1. Disable the virtual controller before Play when using a Bluetooth/USB gamepad.
- In-game Controller input monitor displays Android touch axes and trigger/button states, not confirmation of the PC game's response.
- Smooth 540p and balanced 720p presets retain the selected graphics driver. Performance varies by device.
- Acceptance: test Practice Nets batting (including simultaneous LT/RS), pace and spin bowling, running/fielding, multitouch, background/resume and physical controller mode. Compilation is not a gameplay test.
- Keep a separate save backup. Existing debug signing limitations still apply.

## v0.6
- Cricket-inspired original green/gold launcher and app icon.
- Game, Display & Graphics, Controls, Game Update and Diagnostics tabs.
- Automatic game environment, one-tap launch, folder and ZIP import.
- Existing display fit and config backup, virtual controller support.
- Profile and texture ZIP imports and rollback. Import only trusted, compatible DBC14 PC mods. Latest roster/face/tournament content is not bundled or verified.
- The user must separately supply the game files. Some mods require the latest official PC game version.

## Install
Download the GitHub Actions artifact, extract it, and install the APK. A debug signing certificate from a previous build may differ: back up game saves, patch backups and environments before replacing the APK. The package ID is retained for engine compatibility. Supply your own PC game files using the Game tab. 

## Source and license
The compatibility engine uses Winlator, Wine, Box64, Mesa/Turnip and DXVK. Upstream source: https://github.com/brunodev85/winlator-app/tree/f8a211ce7fd776de9a2642b45d166016876eaa86
The repository's patch_dbc14.py and launcher directory contain the corresponding modifications. Upstream LICENSE (LGPL-2.1) and third-party notices apply. Engine attribution remains available under About. Original launcher badge is not the game's official publisher logo.

## Patch format
Import PMD000.SAV or a ZIP containing that profile and/or textures. Supported textures include DDS, PNG, TGA and BMP. Files must be for the PC edition. Close the game before installation. Backups are per game environment; restoring replaces progress made in the profile after the patch. For long-running career saves, also keep a separate copy outside the app.

## Verification
GitHub Actions compiles and verifies the APK signature. Gameplay, graphics, controller input, and third-party roster compatibility require device testing.

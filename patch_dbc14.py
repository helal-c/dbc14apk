from pathlib import Path
import json

def replace(path, old, new):
    p = Path(path)
    s = p.read_text(encoding="utf-8")
    if s.count(old) != 1:
        raise RuntimeError(f"Unexpected upstream content: {path}: {old}")
    p.write_text(s.replace(old, new), encoding="utf-8")

replace("app/src/main/res/values/strings.xml", '<string name="app_name">Winlator</string>', '<string name="app_name">DBC14 Compatibility Test</string>')
replace("app/src/main/java/com/winlator/box64/Box64Preset.java", 'DEFAULT = PERFORMANCE', 'DEFAULT = STABILITY')

# Preserve upstream package and native storage paths for compatibility.
# Debug APKs may have different signing certificates across CI runners.
replace("app/build.gradle", "versionCode 33", "versionCode 42")
replace("app/build.gradle", 'versionName "11.2"', 'versionName "1.3-dbc14"')
replace("app/src/main/res/values/strings.xml", '<string name="app_name">DBC14 Compatibility Test</string>', '<string name="app_name">Don Bradman Cricket 14</string>')

p = Path("app/src/main/java/com/winlator/MainActivity.java")
s = p.read_text(encoding="utf-8")
old = 'navigationView.setNavigationItemSelectedListener(this);'
new = old + '''
        navigationView.getMenu().add(0, 910014, 0, "Cricket Home").setOnMenuItemClickListener(item -> {
            showFragment(new DBC14HomeFragment());
            return true;
        });
'''
assert s.count(old) == 1
s = s.replace(old, new)
old = 'showFragment(new ContainerFileManagerFragment(containerId, startPath));\n            }'
new = old + '''
            else if (selectedMenuItemId == 0) {
                showFragment(new DBC14HomeFragment());
            }'''
assert s.count(old) == 1
s = s.replace(old, new)
anchor = '    @Override\n    protected void attachBaseContext'
assert s.count(anchor) == 1
method = r'''
    private boolean dbc14Creating = false;

    void playDBC14() {
        if (dbc14Creating || requestAppPermissions()) return;
        if (com.winlator.services.ForegroundService.isSessionActive()) { AppUtils.showToast(this, "Game is already running. Return using Android Recents."); return; }
        com.winlator.xenvironment.RootFS root = com.winlator.xenvironment.RootFS.find(this);
        if (!root.isValid() || root.getVersion() < RootFSInstaller.LATEST_VERSION) {
            AppUtils.showToast(this, "Finish initial system installation first, then tap Play.");
            return;
        }
        java.io.File folder = DBC14HomeFragment.gameFolder(this);
        java.io.File exe = new java.io.File(folder, "cricket14.exe");
        if (!DBC14HomeFragment.ready(folder)) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Game files missing")
                .setMessage("Use Folder or ZIP archive on the Game tab, or copy your game to Download/DBC14. Required: cricket14.exe and data-0.blobset.pc.")
                .setPositiveButton("OK", null).show();
            return;
        }

        com.winlator.container.ContainerManager manager = new com.winlator.container.ContainerManager(this);
        com.winlator.container.Container selected = findDBC14Container(manager);
        if (selected != null) {
            launchDBC14(selected, exe);
            return;
        }
        try {
            org.json.JSONObject data = new org.json.JSONObject();
            data.put("name", "DBC14");
            data.put("screenSize", "1280x720");
            data.put("graphicsDriver", com.winlator.container.GraphicsDrivers.getDefaultDriver(this));
            data.put("dxwrapper", com.winlator.container.Container.DEFAULT_DXWRAPPER);
            data.put("audioDriver", com.winlator.container.Container.DEFAULT_AUDIO_DRIVER);
            data.put("wincomponents", com.winlator.container.Container.DEFAULT_WINCOMPONENTS);
            data.put("drives", com.winlator.container.Container.DEFAULT_DRIVES);
            data.put("box64Preset", com.winlator.box64.Box64Preset.STABILITY);
            data.put("envVars", com.winlator.container.Container.DEFAULT_ENV_VARS);
            data.put("desktopTheme", new com.winlator.container.Container(0).getDesktopTheme());
            dbc14Creating = true;
            preloaderDialog.show(R.string.creating_container);
            manager.createContainerAsync(data, (created) -> {
                dbc14Creating = false;
                preloaderDialog.close();
                if (isFinishing() || isDestroyed()) return;
                if (created != null) launchDBC14(created, exe);
                else new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Container setup failed")
                    .setMessage("Open Advanced Settings and create a container manually.")
                    .setPositiveButton("OK", null).show();
            });
        } catch (org.json.JSONException e) {
            dbc14Creating = false;
            AppUtils.showToast(this, "Unable to configure DBC14.");
        }
    }

    com.winlator.container.Container findDBC14Container(com.winlator.container.ContainerManager manager) {
        com.winlator.container.Container selected = null;
        for (com.winlator.container.Container c : manager.getContainers()) {
            for (com.winlator.container.Drive drive : c.drivesIterator()) {
                if (AppUtils.DIRECTORY_DOWNLOADS.equals(drive.path)) {
                    if (selected == null || "DBC14".equals(c.getName())) selected = c;
                    break;
                }
            }
            if (selected != null && "DBC14".equals(selected.getName())) break;
        }
        return selected;
    }

    private void launchDBC14(com.winlator.container.Container selected, java.io.File exe) {
        android.content.SharedPreferences config = DBC14HomeFragment.prefs(this);
        String resolution = DBC14DisplayFix.resolution(config.getString("resolution", ""));
        String preset = config.getString("preset", "");
        String vulkan = config.getString("vulkan", "");
        boolean changed = false;
        if (!resolution.isEmpty() && !resolution.equals(selected.getScreenSize())) {
            selected.setScreenSize(resolution);
            changed = true;
        }
        if (!preset.isEmpty() && !preset.equals(selected.getBox64Preset())) {
            selected.setBox64Preset(preset);
            changed = true;
        }
        if (!vulkan.isEmpty()) {
            String[] drivers = com.winlator.container.GraphicsDrivers.parseIdentifiers(selected.getGraphicsDriver());
            if (!vulkan.equals(drivers[0])) {
                selected.setGraphicsDriver(vulkan + "," + drivers[1]);
                selected.setGraphicsDriverConfig("");
                changed = true;
            }
        }
        byte hud = (byte)(config.getBoolean("dbc14_hud", false) ? 2 : 0);
        if (selected.getHUDMode() != hud) { selected.setHUDMode(hud); changed = true; }
        if (changed) selected.saveData();
        if (config.getBoolean("sync_resolution", true)) {
            try {
                String result = DBC14DisplayFix.apply(selected, resolution);
                config.edit().putString("display_result", result).apply();
            } catch (java.io.IOException | RuntimeException e) {
                config.edit().putString("display_result", "Config sync failed: " + e.getMessage()).apply();
                AppUtils.showToast(this, "Game resolution sync failed. See Diagnostics.");
            }
        } else config.edit().putString("display_result", resolution + " / game config sync disabled").apply();
        Intent launch = new Intent(this, XServerDisplayActivity.class);
        launch.putExtra("container_id", selected.id);
        launch.putExtra("exec_path", exe.getAbsolutePath());
        launch.putExtra("dbc14_mode", true);
        launch.putExtra("dbc14_touch", config.getBoolean("touch", true));
        launch.putExtra("dbc14_fit_window", config.getBoolean("fit_window", true));
        launch.putExtra("dbc14_awake", config.getBoolean("dbc14_awake", true));
        drawerLayout.closeDrawer(GravityCompat.START);
        if (!config.getBoolean("dbc14_auto_backup", true)) { startActivity(launch); return; }
        dbc14Creating = true;
        preloaderDialog.show(R.string.starting_up);
        new Thread(() -> {
            String result;
            try { result = DBC14SaveManager.backup(this, selected, true); }
            catch (Exception e) { result = "Backup failed: " + e.getMessage(); }
            config.edit().putString("dbc14_backup_result", result).apply();
            final String message = result;
            runOnUiThread(() -> {
                dbc14Creating = false;
                preloaderDialog.close();
                if (isFinishing() || isDestroyed()) return;
                if (message.startsWith("Backup failed:")) new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Save backup failed").setMessage(message).setNegativeButton("Cancel", null).setPositiveButton("Play anyway", (dialog, which) -> startActivity(launch)).show();
                else startActivity(launch);
            });
        }, "DBC14-prelaunch-backup").start();
    }

'''
s=s.replace(anchor, method+anchor)
old = 'if (currentFragment != null && currentFragment.isVisible()) {'
assert s.count(old) == 1
s=s.replace(old, '''if (currentFragment instanceof DBC14HomeFragment) {
            finish();
            return;
        }
        if (currentFragment instanceof ContainersFragment) {
            showFragment(new DBC14HomeFragment());
            return;
        }
        '''+old)
s = s.replace("private boolean requestAppPermissions()", "boolean requestAppPermissions()")
p.write_text(s, encoding="utf-8")

Path("app/src/main/java/com/winlator/DBC14HomeFragment.java").write_text(
    (Path(__file__).resolve().parent / "launcher" / "DBC14HomeFragment.java").read_text(encoding="utf-8"),
    encoding="utf-8"
)

Path("app/src/main/java/com/winlator/DBC14DisplayFix.java").write_text(
    (Path(__file__).resolve().parent / "launcher" / "DBC14DisplayFix.java").read_text(encoding="utf-8"),
    encoding="utf-8"
)

p = Path("app/src/main/java/com/winlator/XServerDisplayActivity.java")
s = p.read_text(encoding="utf-8")
old = '        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));'
new = '''
        if (getIntent().getBooleanExtra("dbc14_mode", false)) {
            inputControlsView.setDBC14Mode(true);
            android.content.SharedPreferences cp = DBC14HomeFragment.prefs(this);
            inputControlsView.setDBC14ModernSkin(cp.getBoolean("dbc14_modern_skin", true));
            int labels = 0;
            try { labels = Integer.parseInt(cp.getString("dbc14_labels", "0")); } catch (Exception ignored) {}
            inputControlsView.setDBC14Labels(labels);
            inputControlsView.setDBC14Tuning(cp.getFloat("dbc14_gain", 1.10f), cp.getFloat("dbc14_dead", 0.08f), cp.getBoolean("dbc14_haptic", true));
            if (getIntent().getBooleanExtra("dbc14_awake", true)) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        if (getIntent().getBooleanExtra("dbc14_mode", false) && getIntent().getBooleanExtra("dbc14_touch", true)) {
            ControlsProfile profile = DBC14Controller.active(this, inputControlsManager);
            inputControlsView.setDBC14ModernSkin(DBC14HomeFragment.prefs(this).getBoolean("dbc14_modern_skin", true));
            inputControlsView.setOverlayOpacity(DBC14Controller.opacity(this));
            if (profile != null) showInputControls(profile);
        }
''' + old
assert s.count(old) == 1
s=s.replace(old,new)
old = 'if (intent.hasExtra("exec_path")) {\n            AppUtils.RestartApplicationOptions options'
new = 'if (intent.hasExtra("exec_path") && !intent.getBooleanExtra("dbc14_mode", false)) {\n            AppUtils.RestartApplicationOptions options'
assert s.count(old) == 1
s=s.replace(old,new)
p.write_text(s, encoding="utf-8")

replace("app/src/main/java/com/winlator/XServerDisplayActivity.java",
    'renderer.setForceWindowsFullscreen(shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1"));',
    'renderer.setForceWindowsFullscreen((shortcut != null && shortcut.getExtra("forceFullscreen", "0").equals("1")) || (getIntent().getBooleanExtra("dbc14_mode", false) && getIntent().getBooleanExtra("dbc14_fit_window", true)));')

# Cricket branding. Upstream credits and About remain available.
root = Path(__file__).resolve().parent / "launcher"
for name in ("DBC14PatchManager.java", "DBC14Controller.java", "DBC14SaveManager.java", "DBC14AppUpdate.java"):
    Path("app/src/main/java/com/winlator", name).write_text((root / name).read_text(encoding="utf-8"), encoding="utf-8")
Path("app/src/main/res/drawable/dbc14_icon.xml").write_text((root / "dbc14_icon.xml").read_text(encoding="utf-8"), encoding="utf-8")
replace("app/src/main/AndroidManifest.xml", 'android:icon="@mipmap/ic_launcher"', 'android:icon="@drawable/dbc14_icon"')
replace("app/src/main/res/layout/main_menu_header.xml", 'android:src="@drawable/logo"', 'android:src="@drawable/dbc14_icon"')
for old, new in (("Containers", "Game environments"), ("Shortcuts", "Game shortcuts"), ("Input Controls", "Controller layouts")):
    p = Path("app/src/main/res/values/strings.xml")
    t = p.read_text(encoding="utf-8")
    t = t.replace(">"+old+"</string>", ">"+new+"</string>")
    p.write_text(t, encoding="utf-8")
p = Path("app/src/main/res/values/styles.xml")
t = p.read_text(encoding="utf-8")
i = t.index('<style name="AppThemeDark"')
j = t.index('</style>', i)
section = t[i:j]
for old, new in (("#0288d1", "#A5C579"), ("#505963", "#264631"), ("#3f474f", "#15281D"), ("#1b1e21", "#111C15"), ("#2d3238", "#213528"), ("#56677a", "#42634A"), ("#37424f", "#304737")):
    section = section.replace(old, new)
p.write_text(t[:i]+section+t[j:], encoding="utf-8")

# Prefer Google's own Maven repository for Android Gradle plugin. This avoids
# trying a Google-only artifact against Maven Central (the previous run got 429).
p = Path("build.gradle")
t = p.read_text(encoding="utf-8")
t = t.replace("mavenCentral()\n        google()", "google()\n        mavenCentral()")
p.write_text(t, encoding="utf-8")

p = Path("app/src/main/java/com/winlator/XServerDisplayActivity.java")
s = p.read_text(encoding="utf-8")
old = 'navigationView.setNavigationItemSelectedListener(this);'
new = old + '''
        if (getIntent().getBooleanExtra("dbc14_mode", false)) {
            menu.add(0, 910018, 3, "Switch touch style (Stadium / Classic)").setOnMenuItemClickListener(item -> {
                if (inputControlsView != null) {
                    boolean modern = !DBC14HomeFragment.prefs(this).getBoolean("dbc14_modern_skin", true);
                    DBC14HomeFragment.prefs(this).edit().putBoolean("dbc14_modern_skin", modern).apply();
                    inputControlsView.setDBC14ModernSkin(modern);
                    AppUtils.showToast(this, modern ? "Stadium style" : "Classic style");
                }
                drawerLayout.closeDrawers(); return true;
            });
            menu.add(0, 910017, 2, "Cricket control labels").setOnMenuItemClickListener(item -> {
                if (inputControlsView != null) new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Control labels only").setItems(com.winlator.inputcontrols.DBC14MobileControls.MODES, (dialog, which) -> {
                    DBC14HomeFragment.prefs(this).edit().putString("dbc14_labels", String.valueOf(which)).apply();
                    inputControlsView.setDBC14Labels(which);
                }).show();
                drawerLayout.closeDrawers(); return true;
            });
            menu.add(0, 910016, 1, "Controller input monitor").setOnMenuItemClickListener(item -> {
                if (inputControlsView != null && inputControlsView.getProfile() != null) {
                    inputControlsView.setDBC14Monitor(!inputControlsView.isDBC14Monitor());
                } else AppUtils.showToast(this, "Enable the touch controller first.");
                drawerLayout.closeDrawers();
                return true;
            });
            menu.add(0, 910015, 0, "Customize buttons").setOnMenuItemClickListener(item -> {
                ControlsProfile profile = DBC14Controller.editable(this, false);
                if (profile == null) {
                    AppUtils.showToast(this, "Cannot prepare the controller layout.");
                    return true;
                }
                if (inputControlsView != null) inputControlsView.resetDBC14Gamepad();
                drawerLayout.closeDrawers();
                startActivityForResult(DBC14Controller.editor(this, profile), 9100);
                return true;
            });
        }
'''
assert s.count(old) == 1
s = s.replace(old, new)
old = 'super.onActivityResult(requestCode, resultCode, data);'
new = old + '''
        if (requestCode == 9100 && getIntent().getBooleanExtra("dbc14_mode", false)) {
            if (inputControlsView != null && inputControlsManager != null) {
                ControlsProfile current = inputControlsView.getProfile();
                int savedId = DBC14HomeFragment.prefs(this).getInt("controller_profile_id", 0);
                if (current != null && current.id == savedId) {
                    inputControlsView.resetDBC14Gamepad();
                    current.loadElements(inputControlsView);
                    inputControlsView.setOverlayOpacity(DBC14Controller.opacity(this));
                    inputControlsView.invalidate();
                } else AppUtils.showToast(this, "Layout saved. Restart Play to activate it.");
            }
            return;
        }
'''
assert s.count(old) == 1
s = s.replace(old, new)
p.write_text(s, encoding="utf-8")

# v0.8: dedicated touch gamepad and verified upstream anchor replacements.
mobile_layout = root / "dbc14-mobile.icp"
layout = json.loads(mobile_layout.read_text(encoding="utf-8"))
for side in ("LEFT", "RIGHT"):
    bindings = ["GAMEPAD_" + side + "_THUMB_" + direction for direction in ("UP", "RIGHT", "DOWN", "LEFT")]
    assert sum(e["type"] == "STICK" and e["bindings"] == bindings for e in layout["elements"]) == 1
mobile_asset = Path("app/src/main/assets/dbc14/mobile.icp")
mobile_asset.parent.mkdir(parents=True, exist_ok=True)
mobile_asset.write_text(json.dumps(layout), encoding="utf-8")

replace("app/src/main/java/com/winlator/inputcontrols/ControlsProfile.java",
    "    public boolean isVirtualGamepad() {\n        return virtualGamepad;\n    }",
    "    public boolean isVirtualGamepad() {\n        // Wine may enumerate the controller before the overlay's first draw.\n        if (!elementsLoaded && name != null && name.startsWith(\"DBC14 \")) {\n            try {\n                JSONArray items = new JSONObject(FileUtils.readString(getProfileFile(context, id))).getJSONArray(\"elements\");\n                for (int i = 0; i < items.length(); i++) {\n                    JSONArray b = items.getJSONObject(i).getJSONArray(\"bindings\");\n                    boolean all = b.length() > 0;\n                    for (int j = 0; j < b.length(); j++)\n                        all &= Binding.fromString(b.getString(j)).isGamepad();\n                    if (all) return true;\n                }\n            } catch (Exception ignored) {}\n        }\n        return virtualGamepad;\n    }")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java",
    "    private boolean showTouchscreenControls = true;",
    "    private boolean showTouchscreenControls = true;\n    private boolean dbc14Mode, dbc14Monitor;\n    private final Paint dbc14Paint = new Paint(Paint.ANTI_ALIAS_FLAG);\n\n    public void setDBC14Mode(boolean enabled) { dbc14Mode = enabled; }\n    public boolean isDBC14Monitor() { return dbc14Monitor; }\n    public void setDBC14Monitor(boolean enabled) { dbc14Monitor = enabled; invalidate(); }\n\n    public boolean handleDBC14AnalogStick(Binding[] b, float x, float y) {\n        if (!dbc14Mode || profile == null || b.length != 4) return false;\n        boolean left = b[0] == Binding.GAMEPAD_LEFT_THUMB_UP && b[1] == Binding.GAMEPAD_LEFT_THUMB_RIGHT\n                && b[2] == Binding.GAMEPAD_LEFT_THUMB_DOWN && b[3] == Binding.GAMEPAD_LEFT_THUMB_LEFT;\n        boolean right = b[0] == Binding.GAMEPAD_RIGHT_THUMB_UP && b[1] == Binding.GAMEPAD_RIGHT_THUMB_RIGHT\n                && b[2] == Binding.GAMEPAD_RIGHT_THUMB_DOWN && b[3] == Binding.GAMEPAD_RIGHT_THUMB_LEFT;\n        if (!left && !right) return false;\n        float magnitude = (float)Math.hypot(x, y);\n        float strength = Math.max(0f, Math.min(1f, (magnitude - 0.08f) / 0.82f));\n        float factor = magnitude > 0f ? strength / magnitude : 0f;\n        GamepadState state = profile.getGamepadState();\n        if (left) { state.thumbLX = x * factor; state.thumbLY = y * factor; }\n        else { state.thumbRX = x * factor; state.thumbRY = y * factor; }\n        WinHandler handler = xServer != null ? xServer.getWinHandler() : null;\n        if (handler != null) handler.gamepadHandler.sendGamepadState(profile);\n        invalidate();\n        return true;\n    }\n\n    public void resetDBC14Gamepad() {\n        if (!dbc14Mode || profile == null || !profile.isVirtualGamepad()) return;\n        for (ControlElement element : profile.getElements()) element.cancelDBC14GamepadTouch();\n        profile.getGamepadState().copy(new GamepadState());\n        WinHandler handler = xServer != null ? xServer.getWinHandler() : null;\n        if (handler != null) handler.gamepadHandler.sendGamepadState(profile);\n        invalidate();\n    }\n\n    private void drawDBC14Monitor(Canvas canvas, int width) {\n        GamepadState s = profile.getGamepadState();\n        float size = Math.max(14f, width / 75f), center = width / 2f;\n        dbc14Paint.setColor(0xdd101c17);\n        canvas.drawRoundRect(center - width * 0.28f, size * 0.4f, center + width * 0.28f, size * 3.8f, size * 0.4f, size * 0.4f, dbc14Paint);\n        dbc14Paint.setColor(0xffb8f2c8);\n        dbc14Paint.setTextSize(size);\n        dbc14Paint.setTextAlign(Paint.Align.CENTER);\n        canvas.drawText(String.format(java.util.Locale.US, \"LS %+.2f %+.2f   RS %+.2f %+.2f\", s.thumbLX, s.thumbLY, s.thumbRX, s.thumbRY), center, size * 1.7f, dbc14Paint);\n        canvas.drawText(String.format(java.util.Locale.US, \"LT %.1f   RT %.1f   Buttons %04X   D-pad %d\", s.triggerL, s.triggerR, s.buttons & 0xffff, s.getPovHat()), center, size * 3.1f, dbc14Paint);\n    }")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java",
    "            if (showTouchscreenControls) for (ControlElement element : elements) element.draw(canvas);",
    "            if (showTouchscreenControls) for (ControlElement element : elements) element.draw(canvas);\n            if (dbc14Mode && dbc14Monitor && !editMode) drawDBC14Monitor(canvas, width);")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java",
    "            boolean handled = false;\n\n            switch (actionMasked) {",
    "            boolean handled = false;\n            if (dbc14Mode && profile.isVirtualGamepad() && actionMasked == MotionEvent.ACTION_CANCEL) {\n                resetDBC14Gamepad();\n                if (touchpadView != null) touchpadView.onTouchEvent(event);\n                return true;\n            }\n\n            switch (actionMasked) {")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java",
    "            if (winHandler != null) winHandler.gamepadHandler.sendGamepadState(profile);",
    "            if (winHandler != null) winHandler.gamepadHandler.sendGamepadState(profile);\n            if (dbc14Mode && dbc14Monitor) invalidate();")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java",
    "                final boolean[] states = {deltaY <= -STICK_DEAD_ZONE, deltaX >= STICK_DEAD_ZONE, deltaY >= STICK_DEAD_ZONE, deltaX <= -STICK_DEAD_ZONE};",
    "                if (inputControlsView.handleDBC14AnalogStick(bindings, deltaX, deltaY)) {\n                    Arrays.fill(this.states, true);\n                    return true;\n                }\n                final boolean[] states = {deltaY <= -STICK_DEAD_ZONE, deltaX >= STICK_DEAD_ZONE, deltaY >= STICK_DEAD_ZONE, deltaX <= -STICK_DEAD_ZONE};")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java",
    "                for (byte i = 0; i < states.length; i++) {\n                    if (states[i]) inputControlsView.handleInputEvent(getBindingAt(i), false);",
    "                if (type == Type.STICK && inputControlsView.handleDBC14AnalogStick(bindings, 0f, 0f)) Arrays.fill(states, false);\n                for (byte i = 0; i < states.length; i++) {\n                    if (states[i]) inputControlsView.handleInputEvent(getBindingAt(i), false);")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java",
    "    public boolean handleTouchUp(int pointerId, float x, float y) {",
    "    public void cancelDBC14GamepadTouch() {\n        boolean gamepadOnly = true;\n        boolean hasGamepad = false;\n        for (Binding binding : bindings) {\n            hasGamepad |= binding.isGamepad();\n            gamepadOnly &= binding == Binding.NONE || binding.isGamepad();\n        }\n        if (!hasGamepad || !gamepadOnly) {\n            if (currentPointerId != -1 && type != Type.RADIAL_MENU) handleTouchUp(currentPointerId, 0f, 0f);\n            return;\n        }\n        currentPointerId = -1;\n        currentPosition = null;\n        touchTime = null;\n        Arrays.fill(states, false);\n        propertyFlags.unset(FLAG_PRESSED);\n        propertyFlags.unset(FLAG_SELECTED);\n    }\n\n    public boolean handleTouchUp(int pointerId, float x, float y) {")

replace("app/src/main/java/com/winlator/winhandler/GamepadHandler.java",
    "        boolean autoAssign = true;",
    "        if (winHandler.activity.getIntent().getBooleanExtra(\"dbc14_mode\", false) && useVirtualGamepad) {\n            gamepadSlots[0] = profile;\n            return;\n        }\n        boolean autoAssign = true;")

replace("app/src/main/java/com/winlator/winhandler/GamepadHandler.java",
    "    public void sendGamepadState(final GamepadSlot gamepadSlot) {\n        if (!winHandler.initReceived || gamepadClients.isEmpty() || sendingState.get()) return;",
    "    public void sendGamepadState(final GamepadSlot gamepadSlot) {\n        // Preserve fast flick deflection/release by snapshotting each touch event.\n        if (gamepadSlot instanceof ControlsProfile && winHandler.activity.getIntent().getBooleanExtra(\"dbc14_mode\", false)) {\n            if (!winHandler.initReceived || gamepadClients.isEmpty()) return;\n            final byte touchSlot = (byte)ArrayUtils.indexOf(gamepadSlots, gamepadSlot);\n            if (touchSlot == ArrayUtils.INDEX_NOT_FOUND) return;\n            final GamepadState snapshot = new GamepadState();\n            snapshot.copy(gamepadSlot.getGamepadState());\n            for (final int port : gamepadClients) {\n                winHandler.addAction(() -> {\n                    final ByteBuffer buffer = winHandler.sendData;\n                    buffer.rewind();\n                    buffer.put(RequestCodes.GET_GAMEPAD_STATE);\n                    buffer.put(touchSlot);\n                    writeStateToBuffer(buffer, snapshot);\n                    winHandler.sendPacket(port);\n                });\n            }\n            return;\n        }\n        if (!winHandler.initReceived || gamepadClients.isEmpty() || sendingState.get()) return;")

replace("app/src/main/java/com/winlator/XServerDisplayActivity.java",
    "    private void hideInputControls() {\n        inputControlsView.setShowTouchscreenControls(true);",
    "    private void hideInputControls() {\n        inputControlsView.resetDBC14Gamepad();\n        inputControlsView.setShowTouchscreenControls(true);")

replace("app/src/main/java/com/winlator/XServerDisplayActivity.java",
    "        super.onWindowFocusChanged(hasFocus);\n\n        if (hasFocus) {",
    "        super.onWindowFocusChanged(hasFocus);\n        if (!hasFocus && inputControlsView != null) inputControlsView.resetDBC14Gamepad();\n\n        if (hasFocus) {")

replace("app/src/main/java/com/winlator/XServerDisplayActivity.java",
    "    public void onPause() {\n        ForegroundService.onPauseSession(this);",
    "    public void onPause() {\n        if (inputControlsView != null) inputControlsView.resetDBC14Gamepad();\n        ForegroundService.onPauseSession(this);")

# Combined mobile update.
Path("app/src/main/java/com/winlator/inputcontrols/DBC14MobileControls.java").write_text((root / "DBC14MobileControls.java").read_text(encoding="utf-8"), encoding="utf-8")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java", "    private boolean dbc14Mode, dbc14Monitor;", "    private boolean dbc14Mode, dbc14Monitor, dbc14Haptic;\n    private int dbc14Labels;\n    private float dbc14Gain=1.10f, dbc14Dead=0.08f;\n    public void setDBC14Labels(int mode){dbc14Labels=com.winlator.inputcontrols.DBC14MobileControls.clampMode(mode);invalidate();}\n    public void setDBC14Tuning(float gain,float dead,boolean haptic){dbc14Gain=gain;dbc14Dead=dead;dbc14Haptic=haptic;}\n    public String dbc14Label(Binding binding){return dbc14Mode&&!editMode?com.winlator.inputcontrols.DBC14MobileControls.label(dbc14Labels,binding):null;}\n    public void dbc14TouchFeedback(){if(dbc14Mode&&dbc14Haptic)performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);}")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java", "float strength = Math.max(0f, Math.min(1f, (magnitude - 0.08f) / 0.82f));", "float strength = com.winlator.inputcontrols.DBC14MobileControls.axisStrength(magnitude, dbc14Dead, dbc14Gain);")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java", "    private String getDisplayText() {", "    private String getDisplayText() {\n        if (type == Type.BUTTON) { String modeLabel = inputControlsView.dbc14Label(getBindingAt(0)); if (modeLabel != null) return modeLabel; }")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java", "            currentPointerId = pointerId;\n            if (type == Type.BUTTON) {", "            currentPointerId = pointerId;\n            if (type == Type.BUTTON) {\n                if (getBindingAt(0).isGamepad()) inputControlsView.dbc14TouchFeedback();")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java", "                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius + strokeWidth * 0.5f, paint);", "                canvas.drawCircle(thumbstickX, thumbstickY, thumbRadius + strokeWidth * 0.5f, paint);\n                String cricketLabel = inputControlsView.dbc14Label(getBindingAt(0));\n                if (cricketLabel != null) { paint.setStyle(Paint.Style.FILL); paint.setTextAlign(Paint.Align.CENTER); paint.setTextSize(snappingSize * 1.45f); canvas.drawText(cricketLabel, cx, cy + boundingBox.height()*0.43f, paint); paint.setStyle(Paint.Style.STROKE); }")

replace("app/src/main/AndroidManifest.xml", "    <uses-permission android:name=\"android.permission.INTERNET\"/>", "    <uses-permission android:name=\"android.permission.INTERNET\"/>\n    <uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\"/>")

# v1.3: original Stadium touch drawing layer, no change to gamepad mapping.
Path("app/src/main/java/com/winlator/inputcontrols/DBC14PadSkin.java").write_text((root / "DBC14PadSkin.java").read_text(encoding="utf-8"), encoding="utf-8")

replace("app/src/main/java/com/winlator/widget/InputControlsView.java", "    private boolean dbc14Mode, dbc14Monitor, dbc14Haptic;", "    private boolean dbc14Mode, dbc14Monitor, dbc14Haptic;\n    private boolean dbc14ModernSkin = true;\n    private final com.winlator.inputcontrols.DBC14PadSkin dbc14PadSkin = new com.winlator.inputcontrols.DBC14PadSkin();\n    public void setDBC14ModernSkin(boolean modern) { dbc14ModernSkin = modern; invalidate(); }\n    public boolean useDBC14ModernSkin() { return dbc14Mode && dbc14ModernSkin && !editMode; }\n    public com.winlator.inputcontrols.DBC14PadSkin getDBC14PadSkin() { return dbc14PadSkin; }")

replace("app/src/main/java/com/winlator/inputcontrols/ControlElement.java", "    public void draw(Canvas canvas) {\n        int snappingSize", "    public void draw(Canvas canvas) {\n        if (inputControlsView.useDBC14ModernSkin()) {\n            Binding first = getBindingAt(0);\n            boolean supported = type == Type.BUTTON || type == Type.STICK || type == Type.D_PAD;\n            if (supported && first.isGamepad()) {\n                String caption = type == Type.BUTTON ? getDisplayText() : inputControlsView.dbc14Label(first);\n                if (type == Type.STICK && (caption == null || caption.isEmpty()))\n                    caption = first == Binding.GAMEPAD_RIGHT_THUMB_UP ? \"RS / SHOT\" : \"LS / AIM\";\n                if (inputControlsView.getDBC14PadSkin().draw(canvas, type, shape, getBoundingBox(), first, caption, currentPosition, states,\n                    propertyFlags.isSet(FLAG_PRESSED), opacity * inputControlsView.getOverlayOpacity())) return;\n            }\n        }\n        int snappingSize")

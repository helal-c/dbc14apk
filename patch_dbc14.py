from pathlib import Path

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
replace("app/build.gradle", "versionCode 33", "versionCode 39")
replace("app/build.gradle", 'versionName "11.2"', 'versionName "0.7-dbc14"')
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
        drawerLayout.closeDrawer(GravityCompat.START);
        startActivity(launch);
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
        if (getIntent().getBooleanExtra("dbc14_mode", false) && getIntent().getBooleanExtra("dbc14_touch", true)) {
            ControlsProfile profile = DBC14Controller.active(this, inputControlsManager);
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
for name in ("DBC14PatchManager.java", "DBC14Controller.java"):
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
            menu.add(0, 910015, 0, "Customize buttons").setOnMenuItemClickListener(item -> {
                ControlsProfile profile = DBC14Controller.editable(this, false);
                if (profile == null) {
                    AppUtils.showToast(this, "Cannot prepare the controller layout.");
                    return true;
                }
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
                hideInputControls();
                inputControlsManager = new InputControlsManager(this);
                ControlsProfile profile = DBC14Controller.active(this, inputControlsManager);
                inputControlsView.setOverlayOpacity(DBC14Controller.opacity(this));
                if (profile != null) showInputControls(profile);
            }
            return;
        }
'''
assert s.count(old) == 1
s = s.replace(old, new)
p.write_text(s, encoding="utf-8")

from pathlib import Path

def replace(path, old, new):
    p = Path(path)
    s = p.read_text(encoding="utf-8")
    if s.count(old) != 1:
        raise RuntimeError(f"Unexpected upstream content: {path}: {old}")
    p.write_text(s.replace(old, new), encoding="utf-8")

replace("app/src/main/res/values/strings.xml", '<string name="app_name">Winlator</string>', '<string name="app_name">DBC14 Compatibility Test</string>')
replace("app/src/main/java/com/winlator/container/Container.java", 'DEFAULT_SCREEN_SIZE = "1280x720"', 'DEFAULT_SCREEN_SIZE = "960x540"')
replace("app/src/main/java/com/winlator/box64/Box64Preset.java", 'DEFAULT = PERFORMANCE', 'DEFAULT = STABILITY')

# Preserve upstream package and native storage paths for compatibility.
# Debug APKs may have different signing certificates across CI runners.
replace("app/build.gradle", "versionCode 33", "versionCode 34")
replace("app/build.gradle", 'versionName "11.2"', 'versionName "0.4-dbc14"')
replace("app/src/main/res/values/strings.xml", '<string name="app_name">DBC14 Compatibility Test</string>', '<string name="app_name">DBC14 Cricket</string>')

p = Path("app/src/main/java/com/winlator/MainActivity.java")
s = p.read_text(encoding="utf-8")
old = 'navigationView.setNavigationItemSelectedListener(this);'
new = old + '''
        navigationView.getMenu().add(0, 910014, 0, "DBC14 Home").setOnMenuItemClickListener(item -> {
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
        java.io.File folder = new java.io.File(AppUtils.DIRECTORY_DOWNLOADS, "DBC14");
        java.io.File exe = new java.io.File(folder, "cricket14.exe");
        if (!exe.isFile() || !new java.io.File(folder, "data-0.blobset.pc").isFile()) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Game files missing")
                .setMessage("Copy your complete legally installed game folder to Download/DBC14. It must contain cricket14.exe and data-0.blobset.pc.")
                .setPositiveButton("OK", null).show();
            return;
        }

        com.winlator.container.ContainerManager manager = new com.winlator.container.ContainerManager(this);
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
        if (selected != null) {
            launchDBC14(selected, exe);
            return;
        }
        try {
            org.json.JSONObject data = new org.json.JSONObject();
            data.put("name", "DBC14");
            data.put("screenSize", "960x540");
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

    private void launchDBC14(com.winlator.container.Container selected, java.io.File exe) {
        Intent launch = new Intent(this, XServerDisplayActivity.class);
        launch.putExtra("container_id", selected.id);
        launch.putExtra("exec_path", exe.getAbsolutePath());
        launch.putExtra("dbc14_mode", true);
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
p.write_text(s, encoding="utf-8")

Path("app/src/main/java/com/winlator/DBC14HomeFragment.java").write_text(r'''
package com.winlator;

import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

public class DBC14HomeFragment extends Fragment {
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        MainActivity activity = (MainActivity) requireActivity();
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setPadding(pad, pad, pad, pad);
        layout.setBackgroundColor(Color.rgb(15, 26, 26));
        scroll.addView(layout);

        TextView title = new TextView(activity);
        title.setText("DBC14 CRICKET");
        title.setTextSize(32);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);
        TextView subtitle = new TextView(activity);
        subtitle.setText("ANDROID COMPATIBILITY EDITION  •  v0.4 TEST");
        subtitle.setTextSize(13);
        subtitle.setTextColor(Color.rgb(163, 207, 176));
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, pad/2, 0, pad);
        layout.addView(subtitle);

        Button play = new Button(activity);
        play.setText("PLAY CRICKET");
        play.setTextColor(Color.WHITE);
        play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(28, 118, 75)));
        play.setOnClickListener(v -> activity.playDBC14());
        layout.addView(play, new LinearLayout.LayoutParams(-1, -2));

        Button settings = new Button(activity);
        settings.setText("ADVANCED SETTINGS");
        settings.setOnClickListener(v -> activity.showFragment(new ContainersFragment()));
        layout.addView(settings, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(activity);
        hint.setText("Game files: Download/DBC14\nUses your existing compatible container or creates one automatically.\nTouch controls are enabled for Play Cricket.");
        hint.setTextColor(Color.LTGRAY);
        hint.setGravity(Gravity.CENTER);
        hint.setTextSize(14);
        hint.setPadding(0, pad, 0, 0);
        layout.addView(hint);

        TextView credit = new TextView(activity);
        credit.setText("Unofficial compatibility test • Powered by Winlator");
        credit.setTextSize(12);
        credit.setTextColor(Color.LTGRAY);
        credit.setGravity(Gravity.CENTER);
        credit.setPadding(0, pad, 0, 0);
        layout.addView(credit);
        return scroll;
    }
}
''', encoding="utf-8")

p = Path("app/src/main/java/com/winlator/XServerDisplayActivity.java")
s = p.read_text(encoding="utf-8")
old = '        if (MainActivity.DEBUG_MODE) rootView.addView(AppUtils.createDebugMsgTextView(this));'
new = '''
        if (getIntent().getBooleanExtra("dbc14_mode", false)) {
            for (ControlsProfile profile : inputControlsManager.getProfiles()) {
                if ("Virtual Gamepad".equals(profile.getName())) {
                    showInputControls(profile);
                    break;
                }
            }
        }
''' + old
assert s.count(old) == 1
s=s.replace(old,new)
old = 'if (intent.hasExtra("exec_path")) {\n            AppUtils.RestartApplicationOptions options'
new = 'if (intent.hasExtra("exec_path") && !intent.getBooleanExtra("dbc14_mode", false)) {\n            AppUtils.RestartApplicationOptions options'
assert s.count(old) == 1
s=s.replace(old,new)
p.write_text(s, encoding="utf-8")

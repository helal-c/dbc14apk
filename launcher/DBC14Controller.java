package com.winlator;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.winlator.core.FileUtils;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.InputControlsManager;
import java.io.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Import dedicated cricket layouts without replacing previous user profiles. */
final class DBC14Controller {
    private static final String PROFILE = "controller_profile_id";
    private static final String ASSET = "dbc14/mobile.icp";
    private static SharedPreferences prefs(Context context) { return DBC14HomeFragment.prefs(context); }

    private static JSONObject template(Context context) throws Exception {
        try (InputStream in = context.getAssets().open(ASSET);
             ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) != -1) bytes.write(buf, 0, n);
            return new JSONObject(bytes.toString("UTF-8"));
        }
    }

    private static ControlsProfile importLayout(Context context, InputControlsManager manager, JSONObject json, String name) throws Exception {
        json.put("name", "DBC14 " + name + " " + java.util.UUID.randomUUID().toString().substring(0, 8));
        ControlsProfile p = manager.importProfile(json);
        if (p != null) prefs(context).edit().putInt(PROFILE, p.id).apply();
        return p;
    }

    // Copy the existing profile only when an entire analog trackpad mapping matches.
    private static ControlsProfile migrate(Context context, InputControlsManager manager, ControlsProfile old) {
        try {
            JSONObject json = new JSONObject(FileUtils.readString(ControlsProfile.getProfileFile(context, old.id)));
            JSONArray elements = json.getJSONArray("elements");
            boolean changed = false;
            for (int i = 0; i < elements.length(); i++) {
                JSONObject e = elements.getJSONObject(i);
                if (!"TRACKPAD".equals(e.optString("type"))) continue;
                JSONArray b = e.optJSONArray("bindings");
                if (b == null || b.length() != 4) continue;
                String[] directions = {"UP", "RIGHT", "DOWN", "LEFT"};
                for (String side : new String[]{"LEFT", "RIGHT"}) {
                    boolean matches = true;
                    for (int j = 0; j < 4; j++)
                        matches &= ("GAMEPAD_" + side + "_THUMB_" + directions[j]).equals(b.optString(j));
                    if (matches) {
                        e.put("type", "STICK");
                        changed = true;
                        break;
                    }
                }
            }
            if (changed) {
                ControlsProfile upgraded = importLayout(context, manager, json, "Migrated");
                if (upgraded != null) return upgraded;
            }
        } catch (Exception ignored) {}
        return old;
    }

    static ControlsProfile active(Context context, InputControlsManager manager) {
        manager.getProfiles();
        int id = prefs(context).getInt(PROFILE, 0);
        if (id > 0) {
            ControlsProfile old = manager.getProfile(id);
            if (old != null) return migrate(context, manager, old);
        }
        try {
            ControlsProfile mobile = importLayout(context, manager, template(context), "Mobile v1.2");
            if (mobile != null) return mobile;
        } catch (Exception ignored) {}
        for (ControlsProfile p : manager.getProfiles()) {
            if ("Virtual Gamepad".equals(p.getName())) return p;
        }
        return null;
    }

    static ControlsProfile editable(Context context, boolean fresh) {
        InputControlsManager manager = new InputControlsManager(context);
        manager.getProfiles();
        ControlsProfile p;
        if (!fresh) p = active(context, manager);
        else {
            try { p = importLayout(context, manager, template(context), "Mobile v1.2"); }
            catch (Exception e) { return null; }
        }
        if (p != null) prefs(context).edit().putBoolean("touch", true).apply();
        return p;
    }

    static Intent editor(Context context, ControlsProfile profile) {
        Intent i = new Intent(context, ControlsEditorActivity.class);
        i.putExtra("profile_id", profile.id);
        return i;
    }

    static float opacity(Context context) {
        return Math.max(0.2f, Math.min(1f, prefs(context).getFloat("dbc14_opacity", 0.65f)));
    }
}

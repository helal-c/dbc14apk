package com.winlator;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import com.winlator.inputcontrols.ControlsProfile;
import com.winlator.inputcontrols.InputControlsManager;
import java.io.*;
import org.json.JSONObject;

/** Keep a separately saved cricket layout so upstream updates cannot overwrite user edits. */
final class DBC14Controller {
    private static final String PROFILE="controller_profile_id";
    private static SharedPreferences prefs(Context context) { return DBC14HomeFragment.prefs(context); }

    static ControlsProfile active(Context context, InputControlsManager manager) {
        int id=prefs(context).getInt(PROFILE,0);
        if(id>0) {
            ControlsProfile p=manager.getProfile(id);
            if(p!=null) return p;
        }
        for(ControlsProfile p:manager.getProfiles()){
            if("Virtual Gamepad".equals(p.getName()))return p;
        }
        return null;
    }

    static ControlsProfile editable(Context context, boolean fresh) {
        InputControlsManager manager=new InputControlsManager(context);
        manager.getProfiles();
        if(!fresh) {
            int id=prefs(context).getInt(PROFILE,0);
            if(id>0){
                ControlsProfile existing=manager.getProfile(id);
                if(existing!=null)return existing;
            }
        }
        try (InputStream in=context.getAssets().open("inputcontrols/profiles/controls-3.icp");
             ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buf=new byte[4096];int n;
            while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
            JSONObject json=new JSONObject(bytes.toString("UTF-8"));
            json.put("name","DBC14 Custom "+java.util.UUID.randomUUID().toString().substring(0,8));
            ControlsProfile p=manager.importProfile(json);
            if(p!=null)prefs(context).edit().putInt(PROFILE,p.id).putBoolean("touch",true).apply();
            return p;
        }catch(Exception e){return null;}
    }

    static Intent editor(Context context, ControlsProfile profile){
        Intent i=new Intent(context,ControlsEditorActivity.class);
        i.putExtra("profile_id",profile.id);
        return i;
    }

    static float opacity(Context context){
        return Math.max(0.2f,Math.min(1f,prefs(context).getFloat("dbc14_opacity",0.65f)));
    }
}

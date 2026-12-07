package com.winlator;

import android.app.Activity;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import com.winlator.core.AppUtils;
import com.winlator.xenvironment.RootFS;
import java.io.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Game-specific launcher. Imports owned data without replacing the user's original folder. */
public class DBC14HomeFragment extends Fragment {
    private static final int FOLDER = 8101, ZIP = 8102, PATCH_ZIP = 8103, PATCH_SAVE = 8104, SAVE_RESTORE = 8105;
    private static final int BG = Color.rgb(12,20,17), PANEL = Color.rgb(23,37,29),
        BORDER = Color.rgb(65,91,66), PRIMARY = Color.rgb(239,242,226),
        MUTED = Color.rgb(163,190,158), ACCENT = Color.rgb(37,91,57);
    private static final long MAX_BYTES = 8L * 1024 * 1024 * 1024;
    private MainActivity activity;
    private LinearLayout tabs, body;
    private int activeTab = 0;
    private boolean importing = false;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("dbc14_launcher", Context.MODE_PRIVATE); }
    static File gameFolder(Context c) {
        File base = new File(AppUtils.DIRECTORY_DOWNLOADS);
        String saved = prefs(c).getString("game_folder", "");
        if (!saved.isEmpty()) {
            try {
                File f = new File(saved).getCanonicalFile();
                if (f.getPath().startsWith(base.getCanonicalPath()+File.separator)) return f;
            } catch (IOException ignored) {}
        }
        return new File(base, "DBC14");
    }
    static boolean ready(File f) {
        File exe = new File(f,"cricket14.exe"), data = new File(f,"data-0.blobset.pc");
        return exe.isFile() && exe.length()>0 && data.isFile() && data.length()>0;
    }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable bg(int fill, int stroke, int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp(radius)); d.setStroke(dp(1),stroke); return d;
    }
    private LinearLayout vertical() {
        LinearLayout v=new LinearLayout(activity); v.setOrientation(LinearLayout.VERTICAL); return v;
    }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView t=new TextView(activity); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setPadding(0,dp(3),0,dp(5)); return t;
    }
    private Button button(String title, boolean primary, View.OnClickListener listener) {
        Button b=new Button(activity); b.setText(title); b.setAllCaps(false); b.setTextSize(primary?17:14);
        b.setTextColor(PRIMARY); b.setMinHeight(dp(48)); b.setBackground(bg(primary?ACCENT:PANEL, primary?Color.rgb(183,204,124):BORDER,12));
        b.setOnClickListener(listener); return b;
    }
    private void add(LinearLayout root, View child, int margin) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.topMargin=dp(margin); root.addView(child,lp);
    }
    private LinearLayout card(String title) {
        LinearLayout c=vertical(); c.setBackground(bg(PANEL,BORDER,14)); c.setPadding(dp(14),dp(12),dp(14),dp(12));
        if (!title.isEmpty()) c.addView(label(title,12,MUTED,true));
        add(body,c,12); return c;
    }
    @Override public View onCreateView(@NonNull LayoutInflater inflater,@Nullable ViewGroup parent,@Nullable Bundle state) {
        activity=(MainActivity)requireActivity();
        LinearLayout root=vertical(); root.setBackgroundColor(BG); root.setPadding(dp(14),dp(12),dp(14),dp(8));
        LinearLayout header=new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView icon=new android.widget.ImageView(activity);
        icon.setImageResource(R.drawable.dbc14_icon);
        LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(72),dp(72));ip.rightMargin=dp(12);
        header.addView(icon,ip);
        LinearLayout text=vertical();
        TextView heading=label("DON BRADMAN",23,PRIMARY,true);
        heading.setTypeface(Typeface.SERIF,Typeface.BOLD);text.addView(heading);
        TextView cricket=label("C R I C K E T   1 4",16,Color.rgb(200,220,136),true);text.addView(cricket);
        text.addView(label("MOBILE EDITION · v1.3",10,MUTED,false));
        header.addView(text,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(header);
        add(root,button("▶  PLAY CRICKET",true,v->{if(!importing)activity.playDBC14();}),8);
        HorizontalScrollView strip=new HorizontalScrollView(activity); strip.setHorizontalScrollBarEnabled(false);
        tabs=new LinearLayout(activity); tabs.setOrientation(LinearLayout.HORIZONTAL); strip.addView(tabs);
        add(root,strip,12);
        ScrollView sc=new ScrollView(activity); sc.setFillViewport(true);
        body=vertical(); body.setPadding(0,dp(5),0,dp(16)); sc.addView(body);
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
        render();
        return root;
    }
    @Override public void onResume() { super.onResume(); if(body!=null) render(); }
    private void render() {
        if (tabs==null || body==null) return;
        tabs.removeAllViews();
        String[] names={"Game","Graphics","Controls","Roster","Diagnostics","Saves","App update"};
        for(int i=0;i<names.length;i++){
            final int n=i;
            Button b=button(names[i],i==activeTab,v->{activeTab=n;render();}); b.setTextSize(12); b.setPadding(dp(12),0,dp(12),0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(43)); p.rightMargin=dp(6); tabs.addView(b,p);
        }
        body.removeAllViews();
        body.addView(label(names[activeTab],23,PRIMARY,true));
        if(activeTab==0) game(); else if(activeTab==1) graphics(); else if(activeTab==2) controls(); else if(activeTab==3) updates(); else if(activeTab==4) diagnostics(); else if(activeTab==5) saves(); else appUpdate();
    }
    private void game(){
        File f=gameFolder(activity);
        LinearLayout status=card("");
        status.addView(label("MATCH DAY  •  DBC14 MOBILE",17,PRIMARY,true));
        status.addView(label(ready(f)?"Game files found • Ready to try":"Game files missing",14,ready(f)?Color.rgb(135,219,171):Color.rgb(238,185,117),false));
        LinearLayout quick=card("QUICK ACCESS");
        String[] names={"Graphics & FPS","Touch controls","Roster & kits","Save manager","App updates","Diagnostics"};
        int[] destinations={1,2,3,5,6,4};
        for(int i=0;i<names.length;i+=2){
            LinearLayout pair=new LinearLayout(activity);
            for(int j=i;j<i+2;j++){final int tab=destinations[j]; Button b=button(names[j],false,v->{activeTab=tab;render();}); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(58),1);lp.setMargins(dp(3),dp(3),dp(3),dp(3));pair.addView(b,lp);}
            quick.addView(pair);
        }
        LinearLayout files=card("GAME FILES");
        files.addView(label(f.getAbsolutePath(),13,PRIMARY,false));
        files.addView(label("Choose your installed game folder or a ZIP archive. Imports create a separate local copy; the original is not removed.",13,MUTED,false));
        LinearLayout row=new LinearLayout(activity);
        Button folder=button("Folder...",false,v->choose(FOLDER)); Button zip=button("ZIP archive...",false,v->choose(ZIP));
        row.addView(folder,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(8);row.addView(zip,p); add(files,row,8);
        add(files,button("Use Download/DBC14",false,v->{prefs(activity).edit().remove("game_folder").apply();render();}),8);
        LinearLayout storage=card("STORAGE");
        long avail=new File(AppUtils.DIRECTORY_DOWNLOADS).getUsableSpace();
        storage.addView(label(String.format(java.util.Locale.US,"Available: %.1f GB",avail/1000000000.0),14,PRIMARY,false));
        storage.addView(label("No game files are automatically deleted.",12,MUTED,false));
        LinearLayout options=card("OPTIONS");
        options.addView(toggle("Enable touch gamepad","touch",true));
        options.addView(label("Unofficial Android community edition. See About for engine credits and licensing.",12,MUTED,false));
    }
    private Switch toggle(String name,String key,boolean def){
        Switch s=new Switch(activity);s.setText(name);s.setTextColor(PRIMARY);s.setPadding(0,dp(5),0,dp(5));s.setChecked(prefs(activity).getBoolean(key,def));
        s.setOnCheckedChangeListener((b,on)->prefs(activity).edit().putBoolean(key,on).apply());return s;
    }
    private Spinner spinner(LinearLayout root,String title,String[] labels,String[] values,String key){
        root.addView(label(title,14,PRIMARY,true));
        Spinner sp=new Spinner(activity); ArrayAdapter<String> a=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,labels);sp.setAdapter(a);
        String current=prefs(activity).getString(key,"");for(int i=0;i<values.length;i++)if(values[i].equals(current)){sp.setSelection(i);break;}
        root.addView(sp,new LinearLayout.LayoutParams(-1,dp(48)));return sp;
    }
    private void graphics(){
        LinearLayout c=card("DISPLAY & PERFORMANCE");
        add(c,button("Smooth play · 540p",true,v->{ prefs(activity).edit().putString("resolution","960x540").putString("preset","STABILITY").putBoolean("sync_resolution",true).putBoolean("fit_window",true).apply(); render(); }),4);
        add(c,button("Balanced play · 720p",false,v->{ prefs(activity).edit().putString("resolution","1280x720").putString("preset","STABILITY").putBoolean("sync_resolution",true).putBoolean("fit_window",true).apply(); render(); }),4);
        add(c,button("HD play · 1080p",false,v->{prefs(activity).edit().putString("resolution","1920x1080").putString("preset","STABILITY").putBoolean("sync_resolution",true).putBoolean("fit_window",true).apply();render();}),4);
        add(c,button("Safe recovery settings",false,v->{prefs(activity).edit().putString("resolution","960x540").putString("preset","STABILITY").remove("vulkan").putBoolean("sync_resolution",true).putBoolean("fit_window",true).apply();render();}),4);
        c.addView(toggle("Show FPS / RAM / CPU HUD","dbc14_hud",false));
        c.addView(toggle("Keep screen awake while playing","dbc14_awake",true));
        String[] rv={"","960x540","1280x720","1366x768","1024x768","1920x1080"}, pv={"","STABILITY","CONSERVATIVE","PERFORMANCE"}, gv={"","turnip","vortek"};
        Spinner resolution=spinner(c,"Resolution",new String[]{"Auto fit (1280 × 720)","960 × 540","1280 × 720","1366 × 768","1024 × 768","1920 × 1080"},rv,"resolution");
        c.addView(toggle("Sync game resolution / borderless","sync_resolution",true));
        c.addView(toggle("Center smaller game windows","fit_window",true));
        Spinner preset=spinner(c,"Box64 preset",new String[]{"Keep container setting","Stability","Conservative","Performance"},pv,"preset");
        Spinner driver=spinner(c,"Vulkan driver",new String[]{"Keep container setting","Turnip","Vortek"},gv,"vulkan");
        add(c,button("Apply graphics settings",true,v->{
            prefs(activity).edit().putString("resolution",rv[resolution.getSelectedItemPosition()])
                .putString("preset",pv[preset.getSelectedItemPosition()]).putString("vulkan",gv[driver.getSelectedItemPosition()]).apply();
            AppUtils.showToast(activity,"Saved for the next Play launch.");
        }),8);
        c.addView(label("Auto fit uses a 720p desktop and matches the game config. Choose 1366 × 768 if the menu is still cropped. Touch controls and other graphics settings are unchanged.",13,MUTED,false));
        add(c,button("Advanced settings",false,v->activity.showFragment(new ContainersFragment())),8);
    }
    private void controls(){
        LinearLayout c=card("STADIUM TOUCH CONTROLLER");
        c.addView(label("New filled dual-stick layout, colored ABXY, rounded shoulder buttons and a clear pressed state. The original gamepad mappings are preserved.",14,PRIMARY,true));
        add(c,button("Use new Stadium layout",true,v->{if(DBC14Controller.useStadium(activity)){AppUtils.showToast(activity,"New layout selected. Tap Play.");render();}else AppUtils.showToast(activity,"Could not load Stadium layout.");}),6);
        c.addView(toggle("Modern Stadium skin (off = classic)","dbc14_modern_skin",true));
        add(c,button("Restore previous saved layout",false,v->{if(DBC14Controller.restorePrevious(activity)){AppUtils.showToast(activity,"Previous profile restored.");render();}else AppUtils.showToast(activity,"No older profile was saved.");}),6);
        c.addView(toggle("Automatic virtual gamepad","touch",true));
        c.addView(label("Move buttons by dragging them. Select a button and open the settings tool to adjust size, shape, opacity, label or mapping. Add or remove controls using + and −. Edits are saved automatically.",13,MUTED,false));
        c.addView(toggle("Touch vibration","dbc14_haptic",true));
        Spinner mode=spinner(c,"Starting cricket labels",new String[]{"Classic","Batting","Bowling","Fielding"},new String[]{"0","1","2","3"},"dbc14_labels");
        add(c,button("Save control mode",false,v->{prefs(activity).edit().putString("dbc14_labels",String.valueOf(mode.getSelectedItemPosition())).apply();AppUtils.showToast(activity,"Saved. Switch labels in the in-game menu too.");}),4);
        controlSlider(c,"Analog sensitivity","dbc14_gain",65,180,110);
        controlSlider(c,"Analog dead zone","dbc14_dead",2,30,8);
        int id=prefs(activity).getInt("controller_profile_id",0);
        c.addView(label(id>0?"Saved cricket layout selected":"Mobile dual-stick layout ready",14,PRIMARY,true));
        c.addView(label("Both sticks are absolute analog controls. Drag and hold the right stick for batting/bowling gestures; release to return to center. Use triggers and the left stick at the same time. Test in Practice Nets.",13,MUTED,false));
        c.addView(label("In-game menu: Controller input monitor shows live touch axes, triggers and pressed buttons. It confirms Android input, not the game response.",13,MUTED,false));
        add(c,button("Customize button layout",true,v->{
            com.winlator.inputcontrols.ControlsProfile p=DBC14Controller.editable(activity,false);
            if(p==null){AppUtils.showToast(activity,"Cannot prepare the controller layout.");return;}
            startActivity(DBC14Controller.editor(activity,p));
        }),8);
        c.addView(label("Overall button opacity",14,PRIMARY,true));
        TextView percent=label(Math.round(DBC14Controller.opacity(activity)*100)+"%",14,MUTED,false);
        android.widget.SeekBar opacity=new android.widget.SeekBar(activity);
        opacity.setMax(80);opacity.setProgress(Math.round(DBC14Controller.opacity(activity)*100)-20);
        opacity.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
            @Override public void onProgressChanged(android.widget.SeekBar bar,int progress,boolean fromUser){
                percent.setText((progress+20)+"%");
                if(fromUser)prefs(activity).edit().putFloat("dbc14_opacity",(progress+20)/100f).apply();
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar bar){}
            @Override public void onStopTrackingTouch(android.widget.SeekBar bar){}
        });
        c.addView(opacity);c.addView(percent);
        add(c,button("Reset to default layout",false,v->new AlertDialog.Builder(activity)
            .setTitle("Reset controller layout?")
            .setMessage("A fresh mobile dual-stick layout will be created on the next launch. Your previous custom profile remains saved in controller profiles.")
            .setNegativeButton("Cancel",null).setPositiveButton("Reset",(d,w)->{
                if(DBC14Controller.useStadium(activity))render();else AppUtils.showToast(activity,"Could not reset the layout.");
            }).show()),8);
        add(c,button("Manage controller profiles",false,v->activity.showFragment(new InputControlsFragment(0))),8);
        LinearLayout b=card("PHYSICAL CONTROLLER");
        b.addView(label("For Bluetooth/USB gamepads, turn Automatic virtual gamepad OFF before Play, connect your controller, then test in-game. Touch mode reserves player 1 for the virtual controller.",13,MUTED,false));
    }
    private void controlSlider(LinearLayout root,String title,String key,int min,int max,int def){
        TextView caption=label("",14,PRIMARY,true); root.addView(caption);
        android.widget.SeekBar bar=new android.widget.SeekBar(activity);
        int value=Math.max(min,Math.min(max,Math.round(prefs(activity).getFloat(key,def/100f)*100)));
        bar.setMax(max-min);bar.setProgress(value-min);caption.setText(title+" · "+value+"%");
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(android.widget.SeekBar b,int p,boolean user){caption.setText(title+" · "+(p+min)+"%");if(user)prefs(activity).edit().putFloat(key,(p+min)/100f).apply();}
            public void onStartTrackingTouch(android.widget.SeekBar b){}
            public void onStopTrackingTouch(android.widget.SeekBar b){}
        });root.addView(bar);
    }
    private void saves(){
        LinearLayout c=card("CAREER & PROFILE BACKUP");
        c.addView(label("Portable ZIP backups in Download/DBC14-SaveBackups. Close the game before backup or restore. Only top-level SAV files and config.ini are included.",13,MUTED,false));
        c.addView(toggle("Daily automatic backup before Play","dbc14_auto_backup",true));
        c.addView(label(prefs(activity).getString("dbc14_backup_result","No backup recorded"),13,PRIMARY,false));
        add(c,button("Back up now",true,v->runSave(null)),8);
        add(c,button("Restore backup ZIP",false,v->choose(SAVE_RESTORE)),8);
    }
    private void runSave(Uri uri){
        if(importing || activity.requestAppPermissions())return;
        MainActivity a=activity;
        com.winlator.container.Container target=a.findDBC14Container(new com.winlator.container.ContainerManager(a));
        if(target==null){AppUtils.showToast(a,"Create a game environment first.");return;}
        if(com.winlator.services.ForegroundService.isSessionActive()){AppUtils.showToast(a,"Close the game completely first.");return;}
        importing=true;
        ProgressDialog dialog=new ProgressDialog(a);dialog.setMessage(uri==null?"Backing up saves…":"Restoring saves…");dialog.setCancelable(false);dialog.show();
        new Thread(()->{
            String result;boolean ok;
            try{result=uri==null?DBC14SaveManager.backup(a,target,false):DBC14SaveManager.restore(a,target,uri);ok=true;}
            catch(Exception e){result=String.valueOf(e.getMessage());ok=false;}
            final String msg=result;final boolean success=ok;
            prefs(a).edit().putString("dbc14_backup_result",msg).apply();
            a.runOnUiThread(()->{importing=false;if(a.isFinishing()||a.isDestroyed())return;dialog.dismiss();if(isAdded()){activeTab=5;render();}new AlertDialog.Builder(a).setTitle(success?"Save operation complete":"Save operation failed").setMessage(msg).setPositiveButton("OK",null).show();});
        },"DBC14-save").start();
    }
    private void appUpdate(){
        LinearLayout c=card("APPLICATION UPDATE");
        c.addView(label("Check official GitHub releases. APK downloads are verified against release SHA-256, package ID, version and installed signing certificate. Android confirms installation.",13,MUTED,false));
        add(c,button("Check for update",true,v->checkUpdate()),8);
        add(c,button("Open GitHub builds",false,v->openPatchSource("https://github.com/helal-c/dbc14apk/actions")),8);
        c.addView(label("GitHub Actions test artifacts are not public signed releases. A matching signing key is required for an in-place update.",12,MUTED,false));
    }
    private void checkUpdate(){
        if(importing)return;
        importing=true;MainActivity a=activity;
        new Thread(()->{
            DBC14AppUpdate.Release release=null;String error=null;
            try{release=DBC14AppUpdate.check();}catch(Exception e){error=String.valueOf(e.getMessage());}
            final DBC14AppUpdate.Release found=release;final String msg=error;
            a.runOnUiThread(()->{importing=false;if(a.isFinishing()||a.isDestroyed()||!isAdded())return;
                if(found==null){new AlertDialog.Builder(a).setTitle("Update check").setMessage(msg).setPositiveButton("OK",null).show();return;}
                new AlertDialog.Builder(a).setTitle("Release "+found.tag).setMessage("Download and verify the APK?").setNegativeButton("Cancel",null).setPositiveButton("Download",(d,w)->downloadUpdate(found)).show();
            });
        },"DBC14-update-check").start();
    }
    private void downloadUpdate(DBC14AppUpdate.Release release){
        if(importing || com.winlator.services.ForegroundService.isSessionActive()){AppUtils.showToast(activity,"Close the game completely first.");return;}
        importing=true;MainActivity a=activity;ProgressDialog dialog=new ProgressDialog(a);dialog.setMessage("Downloading and verifying APK…");dialog.setCancelable(false);dialog.show();
        new Thread(()->{
            File apk=null;String error=null;
            try{apk=DBC14AppUpdate.download(a,release);}catch(Exception e){error=String.valueOf(e.getMessage());}
            final File file=apk;final String msg=error;
            a.runOnUiThread(()->{importing=false;if(a.isFinishing()||a.isDestroyed())return;dialog.dismiss();
                if(file==null){new AlertDialog.Builder(a).setTitle("Update unavailable").setMessage(msg).setPositiveButton("OK",null).show();return;}
                try{DBC14AppUpdate.install(a,file);}catch(Exception e){AppUtils.showToast(a,"Allow APK installation from this app in Android settings.");}
            });
        },"DBC14-update-download").start();
    }
    private String report(){
        File f=gameFolder(activity);
        return "DBC14 v1.3\nAndroid "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\n"
            +"Device: "+Build.MANUFACTURER+" "+Build.MODEL+"\n"
            +"Runtime: "+(RootFS.find(activity).isValid()?"Installed":"Not installed")+"\n"
            +"Game folder: "+f.getAbsolutePath()+"\n"
            +"cricket14.exe: "+new File(f,"cricket14.exe").length()+" bytes\n"
            +"data-0.blobset.pc: "+new File(f,"data-0.blobset.pc").length()+" bytes\n"
            +"Touch: "+prefs(activity).getBoolean("touch",true)+"\n"
            +"Display: "+prefs(activity).getString("display_result","Not yet applied")+"\n"
            +"File check: "+(ready(f)?"Passed":"Missing files");
    }
    private void diagnostics(){
        LinearLayout c=card("SYSTEM CHECK");
        c.addView(label(report(),14,PRIMARY,false));
        add(c,button("Refresh",false,v->render()),8);
        add(c,button("Copy diagnostic report",false,v->{
            ClipboardManager m=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if(m!=null)m.setPrimaryClip(ClipData.newPlainText("DBC14 Diagnostics",report()));
            AppUtils.showToast(activity,"Diagnostic report copied.");
        }),8);
        c.addView(label("File and runtime checks do not prove that gameplay or controller input works.",12,MUTED,false));
    }

    private void updates(){
        LinearLayout c=card("ACADEMY & COMMUNITY PATCHES");
        c.addView(label("Roster / Player faces / Kits / Tournaments",17,PRIMARY,true));
        c.addView(label("No verified 2026/27 roster is bundled. Install a compatible PC DBC14 profile or texture ZIP you have permission to use. A profile can contain team, appearance and competition data. The launcher does not certify a patch's season or content.",13,MUTED,false));
        c.addView(label("Last action: "+prefs(activity).getString("patch_result","No patch installed through this launcher"),13,PRIMARY,false));
        add(c,button("Import roster & graphics ZIP...",true,v->choose(PATCH_ZIP)),8);
        add(c,button("Import PMD000.SAV...",false,v->choose(PATCH_SAVE)),8);
        LinearLayout sources=card("2026 COMMUNITY PATCH SOURCES");
        sources.addView(label("Research checked 7 Dec 2026. External community releases are not installed or verified by this app. Obtain only the mod/profile files you are authorized to use; do not run unknown EXE files.",13,MUTED,false));
        sources.addView(label("International roster • 19 May 2026",15,PRIMARY,true));
        sources.addView(label("Sami Gaming 786: updated roster, India kits and graphics claimed in the tutorial. Archive not verified.",12,MUTED,false));
        add(sources,button("View roster tutorial",false,v->openPatchSource("https://www.youtube.com/watch?v=uhQjFTT71jU")),4);
        sources.addView(label("IPL 2026 • 18 April 2026",15,PRIMARY,true));
        sources.addView(label("QtxPalash shows a DBC14 IPL 2026 mod. Obtain the original patch from its creator.",12,MUTED,false));
        add(sources,button("View IPL update",false,v->openPatchSource("https://www.youtube.com/watch?v=AmpcdhIIUJM")),4);
        sources.addView(label("IPL 2026 archive lead",15,PRIMARY,true));
        sources.addView(label("A community channel lists a 143.1 MB RAR. Contents and permission to redistribute are unverified. Extract RAR externally and ZIP the actual profile/textures for import.",12,MUTED,false));
        add(sources,button("View community source",false,v->openPatchSource("https://t.me/s/RoshanBeheraOffcial")),4);
        sources.addView(label("PSL 11 • 12 March 2026",15,PRIMARY,true));
        sources.addView(label("Preview of kits and squads. The creator said it was still in preparation, so this is not a confirmed released patch.",12,MUTED,false));
        add(sources,button("View PSL preview",false,v->openPatchSource("https://www.youtube.com/watch?v=QympMtztGsM")),4);
        sources.addView(label("BPL and other competitions",15,PRIMARY,true));
        sources.addView(label("No verified 2026/27 BPL, World Cup or complete multi-league profile was located. PlanetCricket has a PC-specific mod section; some downloads require Steam ownership verification.",12,MUTED,false));
        add(sources,button("Browse DBC14 mod forum",false,v->openPatchSource("https://www.planetcricket.org/forums/forums/don-bradman-cricket-14-downloads.292/")),4);
        LinearLayout b=card("BACKUP & RESTORE");
        b.addView(label("Existing files are backed up before installation. Restore rolls back the most recent patch for the selected game environment. Profile replacement may reset teams, progress and player changes; use only while the game is closed.",13,MUTED,false));
        add(b,button("Restore latest patch backup",false,v->new AlertDialog.Builder(activity).setTitle("Restore patch backup")
            .setMessage("This replaces files changed by the latest patch, including profile progress made since then. Continue?")
            .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->runPatch(null,false,true)).show()),8);
        LinearLayout info=card("PATCH FORMAT");
        info.addView(label("Supported: PMD000.SAV, textures/*.dds, .png, .tga, .bmp. ZIP may include the Documents/My Games/Don Bradman Cricket 14 folder structure. Executables and DLL files are ignored. Some mods require a newer official PC game update.",13,MUTED,false));
    }
    private void openPatchSource(String url){
        try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(android.content.ActivityNotFoundException e){AppUtils.showToast(activity,"No browser available.");}
    }
    private void confirmPatch(int request,Uri uri){
        new AlertDialog.Builder(activity).setTitle("Install DBC14 community patch")
            .setMessage("This may replace your profile, teams and graphics. Backups are created automatically. The content must be compatible with your DBC14 PC version. Close the game before continuing.")
            .setNegativeButton("Cancel",null).setPositiveButton("Install",(d,w)->runPatch(uri,request==PATCH_SAVE,false)).show();
    }
    private void runPatch(Uri uri,boolean raw,boolean restore){
        if(importing)return;
        if(com.winlator.services.ForegroundService.isSessionActive()){AppUtils.showToast(activity,"Close the game completely first.");return;}
        MainActivity a=activity;
        com.winlator.container.ContainerManager manager=new com.winlator.container.ContainerManager(a);
        com.winlator.container.Container target=a.findDBC14Container(manager);
        if(target==null){AppUtils.showToast(a,"Play the game once to create its game environment first.");return;}
        importing=true;
        ProgressDialog dialog=new ProgressDialog(a);dialog.setMessage(restore?"Restoring backup…":"Installing patch…");dialog.setIndeterminate(true);dialog.setCancelable(false);dialog.show();
        new Thread(()->{
            String msg;boolean success;
            try{msg=restore?DBC14PatchManager.restoreLatest(a,target):DBC14PatchManager.apply(a,target,uri,raw);success=true;}
            catch(Exception e){msg=e.getMessage()==null?"Patch operation failed":e.getMessage();success=false;}
            final String result=msg;final boolean ok=success;
            prefs(a).edit().putString("patch_result",result).apply();
            a.runOnUiThread(()->{
                importing=false;
                if(a.isFinishing()||a.isDestroyed())return;
                dialog.dismiss();
                if(isAdded()){activeTab=3;render();}
                new AlertDialog.Builder(a).setTitle(ok?"Patch operation complete":"Patch operation failed").setMessage(result).setPositiveButton("OK",null).show();
            });
        },"DBC14-patch").start();
    }
    private void choose(int kind){
        if(importing || activity.requestAppPermissions())return;
        Intent i=new Intent(kind==FOLDER?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(kind!=FOLDER){i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");}
        try{startActivityForResult(i,kind);}catch(Exception e){AppUtils.showToast(activity,"File picker unavailable.");}
    }
    @Override public void onActivityResult(int request,int result,@Nullable Intent data){
        super.onActivityResult(request,result,data);
        if((request!=FOLDER&&request!=ZIP&&request!=PATCH_ZIP&&request!=PATCH_SAVE&&request!=SAVE_RESTORE)||result!=Activity.RESULT_OK||data==null||data.getData()==null||importing)return;
        Uri uri=data.getData();
        if(request==SAVE_RESTORE){new AlertDialog.Builder(activity).setTitle("Restore career/profile saves?").setMessage("Current saves will be backed up before matching files are replaced. Close the game first.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->runSave(uri)).show();return;}
        if(request==PATCH_ZIP||request==PATCH_SAVE){confirmPatch(request,uri);return;}
        new AlertDialog.Builder(activity).setTitle("Import game files")
            .setMessage("This makes a new copy in Download and may require several GB of free storage. Continue?")
            .setNegativeButton("Cancel",null).setPositiveButton("Import",(d,w)->startImport(request,uri)).show();
    }
    private static class Budget { long bytes=0; int files=0; }
    private void startImport(int kind,Uri uri){
        importing=true;
        MainActivity a=activity;
        ProgressDialog dialog=new ProgressDialog(a);dialog.setMessage("Importing game files…");dialog.setIndeterminate(true);dialog.setCancelable(false);dialog.show();
        new Thread(()->{
            File stage=new File(AppUtils.DIRECTORY_DOWNLOADS,"DBC14-import-"+java.util.UUID.randomUUID());
            String error=null; File found=null;
            try {
                if(!stage.mkdir())throw new IOException("Cannot create import folder.");
                Budget budget=new Budget();
                if(kind==ZIP)unzip(a,uri,stage,budget);else {
                    String root=DocumentsContract.getTreeDocumentId(uri);
                    copyTree(a,uri,root,stage,budget,0);
                }
                found=findGame(stage,0);
                if(found==null)throw new IOException("cricket14.exe and data-0.blobset.pc not found together.");
                prefs(a).edit().putString("game_folder",found.getCanonicalPath()).apply();
            }catch(Exception e){error=e.getMessage()==null?"Import failed.":e.getMessage();deleteStage(stage);}
            final String msg=error;
            a.runOnUiThread(()->{
                importing=false;
                if(a.isFinishing()||a.isDestroyed())return;
                dialog.dismiss(); if(isAdded()){activeTab=0;render();}
                new AlertDialog.Builder(a).setTitle(msg==null?"Import complete":"Import failed").setMessage(msg==null?"Game files are ready to try.":msg).setPositiveButton("OK",null).show();
            });
        },"DBC14-import").start();
    }
    private static File safeChild(File parent,String name)throws IOException{
        if(name==null||name.isEmpty()||name.equals(".")||name.equals("..")||name.indexOf('/')>=0||name.indexOf('\\')>=0||name.indexOf('\0')>=0)throw new IOException("Unsafe file name.");
        return new File(parent,name);
    }
    private static void copyTree(Context c,Uri tree,String id,File target,Budget b,int depth)throws IOException{
        if(depth>32)throw new IOException("Folder nesting too deep.");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);
        String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor cur=c.getContentResolver().query(children,columns,null,null,null)){
            if(cur==null)throw new IOException("Cannot read folder.");
            while(cur.moveToNext()){
                if(++b.files>50000)throw new IOException("Too many files.");
                File out=safeChild(target,cur.getString(1));
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(cur.getString(2))){
                    if(!out.mkdir())throw new IOException("Cannot create directory.");
                    copyTree(c,tree,cur.getString(0),out,b,depth+1);
                }else{
                    Uri file=DocumentsContract.buildDocumentUriUsingTree(tree,cur.getString(0));
                    try(InputStream in=c.getContentResolver().openInputStream(file)){copy(in,out,b);}
                }
            }
        }
    }
    private static void unzip(Context c,Uri uri,File target,Budget b)throws IOException{
        InputStream raw=c.getContentResolver().openInputStream(uri); if(raw==null)throw new IOException("Cannot open ZIP.");
        String root=target.getCanonicalPath()+File.separator;
        try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(raw))){
            ZipEntry e;while((e=in.getNextEntry())!=null){
                if(++b.files>50000)throw new IOException("Too many ZIP entries.");
                String n=e.getName().replace('\\','/');
                File out=new File(target,n).getCanonicalFile();
                if(n.startsWith("/")||n.indexOf(':')>=0||!out.getPath().startsWith(root))throw new IOException("Unsafe ZIP entry.");
                if(e.isDirectory()){if(!out.isDirectory()&&!out.mkdirs())throw new IOException("Cannot create directory.");}
                else {File p=out.getParentFile();if(!p.isDirectory()&&!p.mkdirs())throw new IOException("Cannot create directory.");copy(in,out,b);}
                in.closeEntry();
            }
        }
    }
    private static void copy(InputStream in,File out,Budget b)throws IOException{
        if(in==null||!out.createNewFile())throw new IOException("Cannot create file or duplicate entry.");
        try(OutputStream os=new BufferedOutputStream(new FileOutputStream(out))){
            byte[] buf=new byte[128*1024];int n;while((n=in.read(buf))!=-1){b.bytes+=n;if(b.bytes>MAX_BYTES)throw new IOException("Import exceeds 8 GiB.");os.write(buf,0,n);}
        }
    }
    private static File findGame(File f,int depth){
        if(ready(f))return f;if(depth>=4)return null;
        File[] list=f.listFiles();if(list!=null)for(File child:list)if(child.isDirectory()){File found=findGame(child,depth+1);if(found!=null)return found;}
        return null;
    }
    private static void deleteStage(File f){
        File[] list=f.listFiles();if(list!=null)for(File child:list)deleteStage(child);f.delete();
    }
}

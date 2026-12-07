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
    private static final int FOLDER = 8101, ZIP = 8102;
    private static final int BG = Color.rgb(16,25,37), PANEL = Color.rgb(25,38,53),
        BORDER = Color.rgb(58,82,102), PRIMARY = Color.rgb(223,240,250),
        MUTED = Color.rgb(155,183,202), ACCENT = Color.rgb(43,83,114);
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
        b.setTextColor(PRIMARY); b.setMinHeight(dp(48)); b.setBackground(bg(primary?ACCENT:PANEL, primary?Color.rgb(111,162,198):BORDER,12));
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
        root.addView(label("Don Bradman Cricket 14",22,PRIMARY,true));
        root.addView(label("Version 0.5.1  •  Display Fit Test",12,MUTED,false));
        add(root,button("▶  Play",true,v->activity.playDBC14()),8);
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
        String[] names={"Game","Display & graphics","Controls","Diagnostics"};
        for(int i=0;i<names.length;i++){
            final int n=i;
            Button b=button(names[i],i==activeTab,v->{activeTab=n;render();}); b.setTextSize(12); b.setPadding(dp(12),0,dp(12),0);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,dp(43)); p.rightMargin=dp(6); tabs.addView(b,p);
        }
        body.removeAllViews();
        body.addView(label(names[activeTab],23,PRIMARY,true));
        if(activeTab==0) game(); else if(activeTab==1) graphics(); else if(activeTab==2) controls(); else diagnostics();
    }
    private void game(){
        File f=gameFolder(activity);
        LinearLayout status=card("");
        status.addView(label("Don Bradman Cricket 14",17,PRIMARY,true));
        status.addView(label(ready(f)?"Game files found • Ready to try":"Game files missing",14,ready(f)?Color.rgb(135,219,171):Color.rgb(238,185,117),false));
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
        options.addView(label("Unofficial compatibility launcher • Powered by Winlator",12,MUTED,false));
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
        String[] rv={"","960x540","1280x720","1366x768","1024x768"}, pv={"","STABILITY","CONSERVATIVE","PERFORMANCE"}, gv={"","turnip","vortek"};
        Spinner resolution=spinner(c,"Resolution",new String[]{"Auto fit (1280 × 720)","960 × 540","1280 × 720","1366 × 768","1024 × 768"},rv,"resolution");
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
        LinearLayout c=card("TOUCH CONTROLLER");
        c.addView(toggle("Automatic virtual gamepad","touch",true));
        c.addView(label("The built-in Virtual Gamepad has analog sticks, directional pad, A/B/X/Y and shoulder buttons. Layout can be edited in the input controls screen.",13,MUTED,false));
        add(c,button("Edit controller profiles",false,v->activity.showFragment(new InputControlsFragment(0))),8);
        LinearLayout b=card("PHYSICAL CONTROLLER");
        b.addView(label("Connect your Bluetooth gamepad in Android Settings. Confirm the button mapping in-game.",13,MUTED,false));
    }
    private String report(){
        File f=gameFolder(activity);
        return "DBC14 v0.5.1\nAndroid "+Build.VERSION.RELEASE+" (API "+Build.VERSION.SDK_INT+")\n"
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
    private void choose(int kind){
        if(importing || activity.requestAppPermissions())return;
        Intent i=new Intent(kind==FOLDER?Intent.ACTION_OPEN_DOCUMENT_TREE:Intent.ACTION_OPEN_DOCUMENT);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if(kind==ZIP){i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");}
        try{startActivityForResult(i,kind);}catch(Exception e){AppUtils.showToast(activity,"File picker unavailable.");}
    }
    @Override public void onActivityResult(int request,int result,@Nullable Intent data){
        super.onActivityResult(request,result,data);
        if((request!=FOLDER&&request!=ZIP)||result!=Activity.RESULT_OK||data==null||data.getData()==null||importing)return;
        Uri uri=data.getData();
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

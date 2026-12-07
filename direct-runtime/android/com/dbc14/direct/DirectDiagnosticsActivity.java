package com.dbc14.direct;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Bundle;
import android.widget.*;
import android.view.ViewGroup;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

/** Explicit local diagnostic preview/export. Never uploads a file or collects an identifier. */
public final class DirectDiagnosticsActivity extends Activity {
    private static final int EXPORT=8621,LIMIT=96*1024;
    private TextView preview;
    private Button save;
    private String report;
    public static void record(Context context,String state) {
        if(state==null)return;
        String sanitized=redact(state);
        if(sanitized.length()>2048)sanitized=sanitized.substring(0,2048);
        context.getSharedPreferences("direct-diagnostics",MODE_PRIVATE).edit().putString("last",sanitized).apply();
    }
    private static String redact(String value){
        return value.replaceAll("(?i)\\b[0-9a-f]{32}\\b","[redacted-token]")
            .replaceAll("(?i)(DBC14_PAD_TOKEN\\s*[=:]\\s*)\\S+","$1[redacted]")
            .replaceAll("(?i)(Local pairing code:\\s*)\\S+","$1[redacted]");
    }
    private static String logTail(Context c)throws IOException{
        File dir=new File(c.getFilesDir(),"direct-logs");
        File[] files=dir.listFiles(f->f.isFile()&&f.getName().matches("game-[0-9]+\\.log"));
        if(files==null||files.length==0)return "No native game log yet.";
        Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());
        File newest=files[0];
        if(!newest.getCanonicalFile().getParentFile().equals(dir.getCanonicalFile()))throw new IOException("Unexpected log location");
        try(RandomAccessFile in=new RandomAccessFile(newest,"r")){
            long size=in.length(),start=Math.max(0,size-LIMIT);
            in.seek(start);byte[] bytes=new byte[(int)(size-start)];in.readFully(bytes);
            return (start>0?"[last "+LIMIT+" bytes]\n":"")+redact(new String(bytes,StandardCharsets.UTF_8));
        }
    }
    private String collect(){
        StringBuilder b=new StringBuilder("DBC14 XtremeX Direct - local startup diagnostic\n");
        b.append("App: ").append(getPackageName()).append('\n');
        try{PackageInfo p=getPackageManager().getPackageInfo(getPackageName(),0);b.append("Version: ").append(p.versionName).append(" / ").append(Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode).append('\n');}catch(Exception ignored){}
        b.append("Android API: ").append(Build.VERSION.SDK_INT).append('\n');
        b.append("ABIs: ").append(Arrays.toString(Build.SUPPORTED_ABIS)).append('\n');
        b.append("Screen: ").append(getResources().getDisplayMetrics().widthPixels).append("x").append(getResources().getDisplayMetrics().heightPixels).append('\n');
        b.append("Native runtime packaged: ").append(DirectRuntimeAssets.available(this)).append('\n');
        b.append("Vulkan 1.1 feature: ").append(getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,0x00401000)).append('\n');
        b.append("Last startup status: ").append(getSharedPreferences("direct-diagnostics",MODE_PRIVATE).getString("last","Not started")).append('\n');
        try{b.append("Imported game architecture: ").append(DirectGameFiles.current(this).arch).append('\n');}catch(Exception e){b.append("No validated game import.\n");}
        b.append("\nNative log (review before sharing):\n");
        try{b.append(logTail(this));}catch(IOException e){b.append("Cannot read log: ").append(e.getMessage());}
        return redact(b.toString());
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(18,14,18,14);
        TextView notice=new TextView(this);notice.setText("Review the startup report before exporting. Native logs may contain game file paths or messages. Nothing is uploaded automatically.");
        root.addView(notice);
        save=new Button(this);save.setText("Export report as text");save.setEnabled(false);
        save.setOnClickListener(v->startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain").putExtra(Intent.EXTRA_TITLE,"DBC14-Direct-diagnostics.txt"),EXPORT));
        root.addView(save);
        ScrollView scroll=new ScrollView(this);preview=new TextView(this);preview.setTextIsSelectable(true);preview.setText("Reading local diagnostics...");
        scroll.addView(preview);root.addView(scroll,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));setContentView(root);
        new Thread(()->{String text=collect();runOnUiThread(()->{if(!isDestroyed()){report=text;preview.setText(text);save.setEnabled(true);}});},"direct-diagnostic-read").start();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT||result!=RESULT_OK||data==null||data.getData()==null||report==null)return;
        try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
            if(out==null)throw new IOException("Cannot open selected document");
            out.write(report.getBytes(StandardCharsets.UTF_8));Toast.makeText(this,"Diagnostic saved",Toast.LENGTH_SHORT).show();
        }catch(IOException e){Toast.makeText(this,"Export failed: "+e.getMessage(),Toast.LENGTH_LONG).show();}
    }
}

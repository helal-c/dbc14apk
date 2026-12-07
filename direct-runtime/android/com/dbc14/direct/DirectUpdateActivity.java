package com.dbc14.direct;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.HashSet;
import java.util.Set;
import java.security.MessageDigest;

public final class DirectUpdateActivity extends Activity {
    private static final int PICK=8241;
    private static final long MAX=512L*1024*1024;
    private TextView status;
    private Button select,install;
    private File verified;
    private boolean busy;
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout layout=new LinearLayout(this);layout.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(24*getResources().getDisplayMetrics().density);
        layout.setPadding(pad,pad,pad,pad);
        status=new TextView(this);status.setText("Install a newer Direct Engine APK without uninstalling. Close the game first. APK package, signing certificate and version are checked. A matching runtime companion may still be required for developer builds.");
        select=new Button(this);select.setText("Select update APK");
        select.setOnClickListener(v->{
            Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/vnd.android.package-archive");
            startActivityForResult(picker,PICK);
        });
        install=new Button(this);install.setText("Install verified update");install.setEnabled(false);
        install.setOnClickListener(v->installVerified());
        layout.addView(status);layout.addView(select);layout.addView(install);setContentView(layout);
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static Set<String> signers(PackageInfo p)throws Exception{
        Signature[] signatures=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        if(signatures==null||signatures.length==0)throw new IOException("No APK signing certificate");
        Set<String> result=new HashSet<>();
        for(Signature s:signatures){
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(s.toByteArray());
            StringBuilder b=new StringBuilder(64);for(byte x:digest)b.append(String.format(java.util.Locale.ROOT,"%02x",x&255));
            result.add(b.toString());
        }
        return result;
    }
    private String verify(File apk)throws Exception{
        PackageManager pm=getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(getPackageName(),flags),next=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if(next==null||!getPackageName().equals(next.packageName))throw new IOException("Wrong package. This APK is not an update of "+getPackageName());
        if(version(next)<=version(current))throw new IOException("Select a newer version.");
        if(!signers(current).equals(signers(next)))throw new IOException("Signing certificate mismatch. Do not uninstall your current app to bypass this check.");
        return "Verified: "+next.versionName+" ("+version(next)+"). Android will confirm installation.";
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=PICK||result!=RESULT_OK||data==null||data.getData()==null||busy)return;
        Uri uri=data.getData();busy=true;select.setEnabled(false);install.setEnabled(false);verified=null;status.setText("Reading and verifying update...");
        new Thread(()->{
            File temp=null,good=null;String message;
            try{
                File dir=new File(getCacheDir(),"direct-update");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Cannot prepare update cache");
                temp=File.createTempFile("update-",".apk",dir);
                try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(temp)){
                    if(in==null)throw new IOException("Cannot open APK");byte[] buf=new byte[65536];long total=0;int n;
                    while((n=in.read(buf))!=-1){total+=n;if(total>MAX)throw new IOException("APK is too large");out.write(buf,0,n);}
                    if(total==0)throw new IOException("Empty APK");
                }
                message=verify(temp);good=temp;temp=null;
            }catch(Exception e){message="Update rejected: "+e.getMessage();}
            finally{if(temp!=null)temp.delete();}
            final File file=good;final String text=message;
            runOnUiThread(()->{if(isFinishing()||isDestroyed()){if(file!=null)file.delete();return;}busy=false;verified=file;status.setText(text);select.setEnabled(true);install.setEnabled(file!=null);});
        },"direct-update-verify").start();
    }
    private void installVerified(){
        if(verified==null||busy)return;
        try{
            verify(verified);
            if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                status.setText("Allow installation from this app, return here, and press Install verified update.");
                return;
            }
            Uri uri=FileProvider.getUriForFile(this,getPackageName()+".direct.update",verified);
            Intent i=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        }catch(Exception e){new AlertDialog.Builder(this).setTitle("Update unavailable").setMessage(e.getMessage()).setPositiveButton("OK",null).show();}
    }
}

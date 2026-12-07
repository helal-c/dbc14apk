package com.termux.x11;

import android.app.Service;
import android.content.Intent;
import android.os.*;
import android.system.Os;
import android.util.Log;
import java.io.*;
import java.security.SecureRandom;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.nio.charset.StandardCharsets;

/** Bound, private, same-UID X server process. No Termux or app_process for this test. */
public final class DirectEmbeddedService extends Service {
    static final int START=1,READY=2,ERROR=3,REPORT=4,PAIR=5,PLAYING=6,FINISHED=7;
    static final String KEY_BINDER="server",KEY_TEXT="text";
    private final Handler main=new Handler(Looper.getMainLooper());
    private Messenger client;
    private boolean started;
    private volatile boolean closing;
    private IBinder server;
    private File session;
    private volatile DirectNativeGame nativeGame;
    private boolean play,dxvk;
    private int renderWidth,renderHeight;
    private final Messenger channel=new Messenger(new Handler(Looper.getMainLooper(),m->{
        if(m.what!=START||m.replyTo==null||closing)return true;
        client=m.replyTo;
        if(server!=null){reply(READY,"Embedded server ready",server);return true;}
        if(started)return true;
        started=true;
        play=m.getData().getBoolean("play",false);dxvk=m.getData().getBoolean("dxvk",false);
        renderWidth=m.getData().getInt("width",1280);renderHeight=m.getData().getInt("height",720);
        new Thread(this::prepare,"direct-embedded-prepare").start();
        return true;
    }));
    @Override public IBinder onBind(Intent intent){return channel.getBinder();}
    private void reply(int what,String text,IBinder binder){
        if(closing||client==null)return;
        Message m=Message.obtain(null,what);
        Bundle b=new Bundle();b.putString(KEY_TEXT,text);
        if(binder!=null)b.putBinder(KEY_BINDER,binder);
        m.setData(b);
        try{client.send(m);}catch(RemoteException ignored){}
    }
    private void report(String text){main.post(()->reply(REPORT,text,null));}
    private void pair(int port,String token){main.post(()->{
        if(closing||client==null)return;
        Message m=Message.obtain(null,PAIR);Bundle b=new Bundle();b.putInt("port",port);b.putString("token",token);m.setData(b);
        try{client.send(m);}catch(RemoteException ignored){}
    });}
    private static void field(DataOutputStream out,byte[] b)throws IOException{out.writeShort(b.length);out.write(b);}
    private static void authority(File path,byte[] cookie)throws Exception{
        try(DataOutputStream out=new DataOutputStream(new FileOutputStream(path))){
            out.writeShort(65535); // FamilyWild, scoped to display 14 and this private cookie
            field(out,new byte[0]);field(out,"14".getBytes(StandardCharsets.US_ASCII));
            field(out,"MIT-MAGIC-COOKIE-1".getBytes(StandardCharsets.US_ASCII));field(out,cookie);
        }
        Os.chmod(path.getAbsolutePath(),0600);
    }
    private void unpackKeyboard(File root)throws Exception{
        String canonical=root.getCanonicalPath()+File.separator;
        if(!root.mkdirs()&&!root.isDirectory())throw new IOException("Cannot create keyboard directory");
        long total=0;int count=0;
        try(ZipInputStream zip=new ZipInputStream(getAssets().open("direct/keyboard-data.zip"))){
            ZipEntry e;byte[] buffer=new byte[32768];
            while((e=zip.getNextEntry())!=null){
                if(++count>5000)throw new IOException("Too many keyboard entries");
                String name=e.getName();
                if(name.startsWith("/")||name.contains("\\")||name.contains(".."))throw new IOException("Unsafe keyboard asset path");
                File f=new File(root,name);
                if(!f.getCanonicalPath().startsWith(canonical))throw new IOException("Keyboard path escapes directory");
                if(e.isDirectory()){if(!f.mkdirs()&&!f.isDirectory())throw new IOException("Cannot create directory");continue;}
                File parent=f.getParentFile();if(!parent.mkdirs()&&!parent.isDirectory())throw new IOException("Cannot create keyboard path");
                if(f.exists())throw new IOException("Duplicate keyboard entry");
                try(OutputStream out=new FileOutputStream(f)){
                    int n;while((n=zip.read(buffer))!=-1){total+=n;if(total>64L*1024*1024)throw new IOException("Keyboard asset too large");out.write(buffer,0,n);}
                }
                zip.closeEntry();
            }
        }
        for(String name:new String[]{"rules/evdev","symbols/us","keycodes/evdev","types/complete","compat/complete"})
            if(!new File(root,name).isFile())throw new IOException("Missing XKB data: "+name);
    }
    private void prepare(){
        try{
            File base=new File(getCacheDir(),"direct-x11");
            if(!base.mkdirs()&&!base.isDirectory())throw new IOException("Cannot prepare private runtime");
            session=File.createTempFile("s-",".tmp",base);
            if(!session.delete()||!session.mkdir())throw new IOException("Cannot create private session directory");
            Os.chmod(session.getAbsolutePath(),0700);
            if(play){
                if(renderWidth<320||renderWidth>3840||renderHeight<320||renderHeight>1080||renderWidth<renderHeight)throw new IOException("Invalid game resolution");
                nativeGame=new DirectNativeGame(this,this::report);
                if(closing){nativeGame.close();return;}
            }
            File tmp=play?nativeGame.tmp:new File(session,"tmp");
            if(!tmp.isDirectory()&&!tmp.mkdir())throw new IOException("Cannot create private TMPDIR");
            File xkb=new File(session,"xkb");unpackKeyboard(xkb);
            byte[] cookie=new byte[16];new SecureRandom().nextBytes(cookie);
            File auth=new File(session,"Xauthority");authority(auth,cookie);
            // The X11 filesystem socket must fit sockaddr_un on Android.
            File socket=new File(tmp,".X11-unix/X14");
            if(socket.getAbsolutePath().getBytes(StandardCharsets.UTF_8).length>=104)
                throw new IOException("Private X11 socket path too long");
            main.post(()->{
                if(closing)return;
                try{
                    Os.setenv("TMPDIR",tmp.getAbsolutePath(),true);
                    Os.setenv("XKB_CONFIG_ROOT",xkb.getAbsolutePath(),true);
                    Os.setenv("XAUTHORITY",auth.getAbsolutePath(),true);
                    Os.setenv("DBC14_EMBEDDED_X11","1",true);
                    // Never inherit the external terminal's startup command.
                    Os.unsetenv("TERMUX_X11_XSTARTUP");
                    CmdEntryPoint.startEmbedded(this,new String[]{":14","-nolisten","tcp","-auth",auth.getAbsolutePath(),"-noreset"},binder->{
                        if(closing)return;
                        boolean first=server==null;server=binder;reply(READY,"Embedded X11 connected",binder);
                        if(first)new Thread(()->{
                            try{
                                if(play){
                                    int code=nativeGame.run(session,auth,socket,cookie,renderWidth,renderHeight,dxvk,this::report,this::pair,()->main.post(()->reply(PLAYING,"Game process started",null)));
                                    main.post(()->reply(FINISHED,"Game process exited: "+code+"; log: "+nativeGame.log.getName(),null));
                                }else DirectX11Probe.run(socket,cookie,this::report);
                            }catch(Exception e){main.post(()->reply(ERROR,(play?"Game startup: ":"X11 render probe: ")+e.getMessage(),null));}
                        },"direct-x11-render-probe").start();
                    });
                }catch(Exception|LinkageError e){reply(ERROR,"Embedded X11 startup: "+e.getMessage(),null);}
            });
        }catch(Exception e){main.post(()->reply(ERROR,"Embedded preparation: "+e.getMessage(),null));}
    }
    @Override public boolean onUnbind(Intent intent){
        closing=true;
        // Xlorie has process-lifetime globals; terminate only this non-exported
        // :direct_engine process, never the UI or another installed app.
        new Thread(()->{
            DirectNativeGame g=nativeGame;
            if(g!=null)try{g.close();}catch(Exception ignored){}
            android.os.Process.killProcess(android.os.Process.myPid());
        },"direct-embedded-stop").start();
        return false;
    }
    @Override public void onDestroy(){closing=true;super.onDestroy();}
}

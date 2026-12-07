package com.termux.x11;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import com.dbc14.direct.DirectGameFiles;
import com.dbc14.direct.DirectRuntimeAssets;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.function.Consumer;

/** Device-only startup attempt for the app-specific native runtime.
 * No Termux app, root, shell commands, modified game EXE or activation bypass. */
final class DirectNativeGame implements Closeable {
    final File runtime,tmp,profile,home,log;
    final DirectGameFiles.Game game;
    private final Context context;
    private final DirectGameFiles.SessionLock lock;
    private final Map<String,String> env=new HashMap<>();
    private volatile boolean stopped;
    private Process current,audio;
    private boolean wineStarted,closed;
    DirectNativeGame(Context c,Consumer<String> report)throws Exception{
        context=c;lock=new DirectGameFiles.SessionLock(c);
        try{
            game=DirectGameFiles.current(c);
            report.accept("Checking and installing APK-owned native runtime...");
            runtime=DirectRuntimeAssets.install(c);
            tmp=DirectRuntimeAssets.directory(new File(runtime,"tmp"));
            // Only the Direct app uses this prefix; the session lock prevents two starts.
            for(String path:new String[]{".X14-lock",".X11-unix/X14"}){
                File f=new File(tmp,path);
                if(f.exists()&&!f.delete())throw new IOException("Cannot clear stale private X11 endpoint");
            }
            profile=DirectRuntimeAssets.directory(new File(c.getFilesDir(),"direct-profile-"+game.arch));
            home=DirectRuntimeAssets.directory(new File(c.getFilesDir(),"direct-home-"+game.arch));
            log=new File(DirectRuntimeAssets.directory(new File(c.getFilesDir(),"direct-logs")),"game-"+System.currentTimeMillis()+".log");
            report.accept("Native runtime staged; starting private display...");
        }catch(Exception e){lock.close();throw e;}
    }
    private File binary(String path)throws IOException{
        File f=new File(runtime,path);
        if(!f.isFile()||!f.canExecute())throw new IOException("Native program unavailable: "+path);
        File allowed=new File(context.getApplicationInfo().nativeLibraryDir).getCanonicalFile();
        if(!f.getCanonicalFile().getParentFile().equals(allowed))throw new IOException("Executable is not owned by installed APK");
        return f;
    }
    private ProcessBuilder builder(File exe,String...args){
        ArrayList<String> command=new ArrayList<>();command.add(exe.getAbsolutePath());Collections.addAll(command,args);
        ProcessBuilder b=new ProcessBuilder(command);b.directory(game.root);b.redirectErrorStream(true);b.redirectOutput(ProcessBuilder.Redirect.appendTo(log));
        Map<String,String> e=b.environment();
        for(String name:new ArrayList<>(e.keySet()))if(name.startsWith("WINE")||name.startsWith("BOX64")||name.startsWith("FEX")||name.startsWith("DXVK_")||name.startsWith("VK_")||name.startsWith("HODLL")||name.startsWith("DBC14_PAD_")||name.equals("LD_PRELOAD")||name.equals("LD_LIBRARY_PATH"))e.remove(name);
        e.putAll(env);return b;
    }
    private synchronized Process start(File exe,String...args)throws IOException{
        if(stopped)throw new IOException("Session stopped");
        current=builder(exe,args).start();return current;
    }
    private static Integer exit(Process p){try{return p.exitValue();}catch(IllegalThreadStateException e){return null;}}
    private static int waitUntil(Process p,long timeout)throws IOException,InterruptedException{
        long deadline=SystemClock.elapsedRealtime()+timeout;
        for(;;){
            Integer code=exit(p);if(code!=null)return code;
            if(SystemClock.elapsedRealtime()>=deadline){p.destroy();throw new IOException("Native process timed out");}
            Thread.sleep(100);
        }
    }
    private void checked(File exe,long timeout,String...args)throws Exception{
        Process p=start(exe,args);int code=waitUntil(p,timeout);
        synchronized(this){if(current==p)current=null;}
        if(stopped||code!=0)throw new IOException(exe.getName()+" "+Arrays.toString(args)+" exit "+code+"; log: "+log.getName());
    }
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    private void installPad()throws Exception{
        File dir=new File(profile,"drive_c/windows/"+(game.arch.equals("x86")?"syswow64":"system32"));
        if(!dir.isDirectory()||!dir.getCanonicalPath().startsWith(profile.getCanonicalPath()+"/"))throw new IOException("WoW64 XInput destination unavailable");
        // Do not silently override a game-local DLL. This keeps the imported PC game unchanged.
        File[] originals=game.root.listFiles();
        if(originals!=null)for(File f:originals)if(f.getName().equalsIgnoreCase("xinput1_3.dll"))
            throw new IOException("Game contains an app-local xinput1_3.dll; its controller integration needs review.");
        File temp=File.createTempFile("direct-pad-",".tmp",dir);
        try{
            try(InputStream in=context.getAssets().open("direct/input/"+game.arch+"/xinput1_3.dll");OutputStream out=new FileOutputStream(temp)){
                byte[] b=new byte[32768];long total=0;int n;
                while((n=in.read(b))!=-1){total+=n;if(total>16*1024*1024)throw new IOException("Input DLL too large");out.write(b,0,n);}
            }
            if(!DirectGameFiles.pe(temp,true).equals(game.arch))throw new IOException("Wrong input bridge architecture");
            if(!temp.renameTo(new File(dir,"xinput1_3.dll")))throw new IOException("Cannot activate input bridge");
        }finally{temp.delete();}
    }
    private void config(int width,int height)throws Exception{
        File user=new File(profile,"drive_c/users/player");
        if(!user.isDirectory())return;
        File doc=new File(user,"Documents");
        if(!doc.isDirectory())return;
        File canonical=doc.getCanonicalFile();
        if(!canonical.getPath().startsWith(profile.getCanonicalPath()+"/")&&!canonical.equals(home.getCanonicalFile())&&!canonical.getPath().startsWith(home.getCanonicalPath()+"/"))return;
        File dest=new File(doc,"My Games/Don Bradman Cricket 14/config.ini");
        if(!dest.getCanonicalPath().startsWith(canonical.getPath()+"/"))return;
        DirectRuntimeAssets.directory(dest.getParentFile());
        String text="";
        if(dest.isFile()){
            if(dest.length()>131072)throw new IOException("Unexpected game config size");
            try(InputStream in=new FileInputStream(dest)){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))!=-1)b.write(bytes,0,n);text=b.toString("UTF-8");}
            File backup=new File(dest.getParentFile(),"config.ini.direct.bak");
            if(!backup.exists())try(InputStream in=new FileInputStream(dest);OutputStream out=new FileOutputStream(backup)){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
        }
        if(text.isEmpty())text="characters=1\nvsync=0\ncrowd=0\nshadows=0\nao=0\nantialiasing=0\n";
        for(String[] row:new String[][]{{"width",String.valueOf(width)},{"height",String.valueOf(height)},{"borderless","1"}}){
            String pattern="(?im)^\\s*"+row[0]+"\\s*=\\s*[^\\r\\n]*";
            if(java.util.regex.Pattern.compile(pattern).matcher(text).find())text=text.replaceAll(pattern,row[0]+"="+row[1]);
            else text+=(text.endsWith("\n")?"":"\n")+row[0]+"="+row[1]+"\n";
        }
        File temp=File.createTempFile("direct-display-",".ini",dest.getParentFile());
        try{try(OutputStream out=new FileOutputStream(temp)){out.write(text.getBytes(StandardCharsets.UTF_8));}if(!temp.renameTo(dest))throw new IOException("Cannot save graphics settings");}finally{temp.delete();}
    }
    private void startAudio(File session,Consumer<String> report){
        try{
            File pulse=binary("bin/pulseaudio");
            File socket=new File(session,"pulse");File runtimeDir=DirectRuntimeAssets.directory(new File(session,"pulse-runtime"));
            env.put("PULSE_SERVER","unix:"+socket.getAbsolutePath());env.put("PULSE_RUNTIME_PATH",runtimeDir.getAbsolutePath());
            synchronized(this){
                if(stopped)return;
                audio=builder(pulse,"-n","--daemonize=no","--exit-idle-time=-1","--log-target=stderr",
                    "--load=module-native-protocol-unix socket="+socket.getAbsolutePath(),
                    "--load="+(Build.VERSION.SDK_INT>=26?"module-aaudio-sink":"module-sles-sink")).start();
            }
            long end=SystemClock.elapsedRealtime()+5000;
            while(!socket.exists()&&exit(audio)==null&&SystemClock.elapsedRealtime()<end)Thread.sleep(100);
            if(!socket.exists()||exit(audio)!=null)report.accept("Audio not confirmed; game startup will continue. See native log.");
        }catch(Exception e){report.accept("Audio backend unavailable: "+e.getMessage());}
    }
    private File copyGraphics(String file,File destination,boolean dll)throws Exception{
        File tmp=File.createTempFile("direct-gpu-",".tmp",destination.getParentFile());
        try{
            try(InputStream in=context.getAssets().open("direct/graphics/"+game.arch+"/"+file);OutputStream out=new FileOutputStream(tmp)){
                byte[] b=new byte[65536];long total=0;int n;
                while((n=in.read(b))!=-1){total+=n;if(total>64L*1024*1024)throw new IOException("Graphics asset too large");out.write(b,0,n);}
            }
            if(!DirectGameFiles.pe(tmp,dll).equals(game.arch))throw new IOException("Graphics asset architecture mismatch");
            if(!tmp.renameTo(destination))throw new IOException("Cannot stage graphics asset");
            return destination;
        }finally{tmp.delete();}
    }
    private File graphicsDllDirectory()throws IOException{
        File dir=new File(profile,"drive_c/windows/"+(game.arch.equals("x86")?"syswow64":"system32"));
        if(!dir.isDirectory()||!dir.getCanonicalPath().startsWith(profile.getCanonicalPath()+"/"))
            throw new IOException("Private graphics DLL directory unavailable");
        return dir;
    }
    private static boolean pathExists(File f)throws IOException{
        try{android.system.Os.lstat(f.getAbsolutePath());return true;}
        catch(android.system.ErrnoException e){if(e.errno==android.system.OsConstants.ENOENT)return false;throw new IOException(e);}
    }
    private void restoreGraphics()throws IOException{
        // A previous process may have been killed by Android. Restore the original
        // built-in DLL/link, even when its old target is no longer present.
        File dir=new File(profile,"drive_c/windows/"+(game.arch.equals("x86")?"syswow64":"system32"));
        if(!dir.isDirectory())return;
        dir=graphicsDllDirectory();
        File backup=new File(dir,"d3d9.direct-original.dll"),active=new File(dir,"d3d9.dll");
        if(pathExists(backup)){
            try{android.system.Os.rename(backup.getAbsolutePath(),active.getAbsolutePath());}
            catch(android.system.ErrnoException e){throw new IOException("Cannot restore original D3D9 DLL",e);}
        }
    }
    private boolean verifyDxvk(File wine,File server,File session,Consumer<String> report)throws Exception{
        if(!context.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,0x00401000)){
            report.accept("Vulkan 1.1 feature unavailable; using WineD3D.");
            return false;
        }
        File[] originals=game.root.listFiles();
        if(originals!=null)for(File f:originals)if(f.getName().equalsIgnoreCase("d3d9.dll")){
            report.accept("Game-local D3D9 DLL detected; using unchanged WineD3D settings.");return false;
        }
        File dir=graphicsDllDirectory();
        File dxvk=new File(dir,"d3d9.dll"),original=new File(dir,"d3d9.direct-original.dll");
        restoreGraphics();
        if(!pathExists(dxvk)){report.accept("Original Wine D3D9 DLL unavailable; skipping DXVK.");return false;}
        if(!dxvk.renameTo(original))throw new IOException("Cannot protect original D3D9 DLL");
        boolean success=false;
        File gfx=DirectRuntimeAssets.directory(new File(session,"graphics"));
        try{
            copyGraphics("d3d9.dll",dxvk,true);
            File probe=copyGraphics("direct-d3d9-probe.exe",new File(gfx,"direct-d3d9-probe.exe"),false);
            env.put("WINEDLLOVERRIDES","d3d9=n;winemenubuilder.exe=d;mscoree,mshtml=d");
            env.put("DXVK_LOG_LEVEL","info");env.put("DXVK_LOG_PATH",gfx.getAbsolutePath());
            env.put("DXVK_HUD","devinfo,fps,frametimes");
            env.put("DXVK_STATE_CACHE_PATH",DirectRuntimeAssets.directory(new File(profile,"dxvk-cache")).getAbsolutePath());
            report.accept("Testing actual DXVK D3D9 device and Present...");
            checked(wine,90000,"Z:"+probe.getAbsolutePath().replace('/','\\'));
            File[] logs=gfx.listFiles((d,name)->name.endsWith("_d3d9.log"));
            if(logs==null||logs.length!=1||logs[0].length()>4*1024*1024)throw new IOException("DXVK log missing");
            StringBuilder content=new StringBuilder();
            try(BufferedReader in=new BufferedReader(new FileReader(logs[0]))){String line;while((line=in.readLine())!=null)content.append(line).append('\n');}
            String text=content.toString().toLowerCase(Locale.ROOT);
            if(!text.contains("dxvk: v1.10.3")||text.contains("llvmpipe")||text.contains("lavapipe")||text.contains("swiftshader"))
                throw new IOException("DXVK version or hardware check failed");
            success=true;
            report.accept("DXVK D3D9 probe accepted; actual game GPU rendering still needs verification.");
            return true;
        }catch(Exception failure){
            if(stopped)throw failure;
            report.accept("DXVK test failed; restoring WineD3D: "+failure.getMessage());
            try{checked(server,12000,"-k");}catch(Exception ignored){}
            return false;
        }finally{
            if(!success){
                restoreGraphics();
                for(String key:new ArrayList<>(env.keySet()))if(key.startsWith("DXVK_"))env.remove(key);
                env.put("WINEDLLOVERRIDES","d3d9=b;winemenubuilder.exe=d;mscoree,mshtml=d");
            }
        }
    }
    interface Pair {void ready(int port,String token);}
    int run(File session,File authority,File socket,byte[] cookie,int width,int height,boolean requestDxvk,Consumer<String> report,Pair pair,Runnable playing)throws Exception{
        DirectX11Probe.awaitSize(socket,cookie,width,height);
        File wine=binary("opt/hangover-wine/bin/wine"),server=binary("opt/hangover-wine/bin/wineserver");
        String bin=runtime+"/opt/hangover-wine/bin",lib=runtime+"/opt/hangover-wine/lib";
        env.put("PATH",bin+":"+runtime+"/bin:/system/bin");
        env.put("LD_LIBRARY_PATH",runtime+"/lib:"+lib+":"+lib+"/wine/aarch64-unix");
        env.put("PREFIX",runtime.getAbsolutePath());env.put("TMPDIR",tmp.getAbsolutePath());
        env.put("HOME",home.getAbsolutePath());env.put("USER","player");env.put("LOGNAME","player");
        env.put("WINEPREFIX",profile.getAbsolutePath());env.put("WINESERVER",server.getAbsolutePath());
        env.put("DISPLAY",":14");env.put("XAUTHORITY",authority.getAbsolutePath());
        env.put("WINEDEBUG","-all");env.put("HODLL",game.arch.equals("x86")?"wowbox64.dll":"libwow64fex.dll");env.put("HODLL64","libarm64ecfex.dll");
        env.put("WINEDLLOVERRIDES","d3d9=b;winemenubuilder.exe=d;mscoree,mshtml=d");
        report.accept("Testing native Wine executable...");
        checked(wine,30000,"--version");
        startAudio(session,report);
        wineStarted=true;
        if(!new File(profile,"system.reg").isFile()){
            report.accept("Initializing private Wine profile...");
            checked(wine,240000,"wineboot","-u");
            checked(server,60000,"-w");
        }
        if(!new File(profile,"system.reg").isFile())throw new IOException("Wine profile initialization failed");
        restoreGraphics();
        config(width,height);
        boolean dxvk=requestDxvk&&verifyDxvk(wine,server,session,report);
        installPad();
        int port;
        try(DatagramSocket reserve=new DatagramSocket(0,InetAddress.getByName("127.0.0.1"))){port=reserve.getLocalPort();}
        byte[] token=new byte[16];new SecureRandom().nextBytes(token);
        env.put("DBC14_PAD_PORT",String.valueOf(port));env.put("DBC14_PAD_TOKEN",hex(token));
        env.put("WINEDLLOVERRIDES","d3d9="+(dxvk?"n":"b")+";xinput1_3=n;winemenubuilder.exe=d;mscoree,mshtml=d");
        pair.ready(port,hex(token));
        report.accept("Launching game with "+(dxvk?"DXVK D3D9":"WineD3D")+" at "+width+"x"+height);
        Process p=start(wine,"explorer","/desktop=DBC14,"+width+"x"+height,"Z:"+game.exe.getAbsolutePath().replace('/','\\'));
        playing.run();
        int code=p.waitFor();
        synchronized(this){if(current==p)current=null;}
        // Explorer can exit before its Windows child. Keep the display alive until
        // the private wineserver exits or the user stops the session.
        if(code==0&&!stopped){Process wait=start(server,"-w");code=wait.waitFor();synchronized(this){if(current==wait)current=null;}}
        return code;
    }
    @Override public void close()throws IOException{
        Process active,pulse;
        synchronized(this){if(closed)return;closed=true;stopped=true;active=current;pulse=audio;}
        if(active!=null)active.destroy();
        try{
            boolean safeToRestore=!wineStarted;
            if(wineStarted){
                try{Process kill=builder(binary("opt/hangover-wine/bin/wineserver"),"-k").start();waitUntil(kill,8000);
                    Process wait=builder(binary("opt/hangover-wine/bin/wineserver"),"-w").start();
                    safeToRestore=waitUntil(wait,8000)==0;}
                catch(Exception ignored){}
            }
            if(safeToRestore)restoreGraphics();
        }finally{
            if(pulse!=null)pulse.destroy();
            lock.close();
        }
    }
}

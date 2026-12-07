package com.dbc14.direct;

import android.content.Context;
import android.content.res.AssetManager;
import android.system.Os;
import android.system.OsConstants;
import android.system.ErrnoException;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Installs only the manifest and payload packaged inside this signed APK.
 * ARM64 ELF files stay in PackageManager-owned nativeLibraryDir. PE and data
 * files live in the private prefix. User game files/saves are elsewhere. */
public final class DirectRuntimeAssets {
    private static final String MANIFEST="direct/runtime-manifest.json",DATA="direct/runtime-data.zip";
    private static final long MAX_TOTAL=2L*1024*1024*1024,MAX_FILE=512L*1024*1024;
    private static final int MAX_ENTRIES=40000;
    private DirectRuntimeAssets(){}
    public static boolean available(Context c){
        try(InputStream in=c.getAssets().open(MANIFEST)){return true;}catch(IOException e){return false;}
    }
    public static File directory(File d)throws IOException{
        if(!d.isDirectory()&&!d.mkdirs())throw new IOException("Cannot create "+d);
        return d;
    }
    static boolean exists(File f)throws IOException{
        try{Os.lstat(f.getAbsolutePath());return true;}catch(ErrnoException e){if(e.errno==OsConstants.ENOENT)return false;throw new IOException(e);}
    }
    public static void removeTree(File f)throws IOException{
        try{
            int mode=Os.lstat(f.getAbsolutePath()).st_mode;
            if(OsConstants.S_ISDIR(mode)){
                File[] children=f.listFiles();if(children==null)throw new IOException("Cannot inspect "+f);
                for(File child:children)removeTree(child);
            }
            if(!f.delete())throw new IOException("Cannot remove "+f);
        }catch(ErrnoException e){if(e.errno!=OsConstants.ENOENT)throw new IOException(e);}
    }
    public static String safeRelative(String name)throws IOException{
        if(name==null||name.isEmpty()||name.startsWith("/")||name.indexOf('\\')>=0||name.indexOf('\0')>=0||name.getBytes(StandardCharsets.UTF_8).length>500)
            throw new IOException("Unsafe runtime path");
        for(String part:name.split("/",-1))
            if(part.isEmpty()||part.equals(".")||part.equals(".."))throw new IOException("Unsafe path: "+name);
        return name;
    }
    static byte[] readLimited(InputStream in,int limit)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[32768];int n;
        while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Metadata is too large");out.write(b,0,n);}
        return out.toByteArray();
    }
    static String hex(byte[] b){StringBuilder s=new StringBuilder(b.length*2);for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    static String sha(File f)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new BufferedInputStream(new FileInputStream(f))){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}
        return hex(md.digest());
    }
    private static String marker(File prefix)throws IOException{
        try(InputStream in=new FileInputStream(new File(prefix,".direct-manifest"))){return new String(readLimited(in,4096),StandardCharsets.UTF_8);}
        catch(FileNotFoundException e){return "";}
    }
    private static void link(File stage,String name,String target)throws Exception{
        File dest=new File(stage,name);
        directory(dest.getParentFile());
        if(exists(dest))throw new IOException("Duplicate runtime path "+name);
        Os.symlink(target,dest.getAbsolutePath());
    }
    private static boolean critical(File prefix){
        return new File(prefix,"opt/hangover-wine/bin/wine").canExecute()
            &&new File(prefix,"opt/hangover-wine/bin/wineserver").canExecute()
            &&new File(prefix,"opt/hangover-wine/lib/wine/aarch64-unix/ntdll.so").isFile()
            &&new File(prefix,"opt/hangover-wine/lib/wine/aarch64-windows/wowbox64.dll").isFile();
    }
    public static File install(Context c)throws Exception{
        if(!available(c))throw new IOException("This build has no compiled native runtime. It is the display/controller test host only.");
        byte[] bytes;try(InputStream in=c.getAssets().open(MANIFEST)){bytes=readLimited(in,20*1024*1024);}
        JSONObject m=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        String compiled="/data/data/"+c.getPackageName()+"/files/usr";
        File prefix=new File(c.getFilesDir(),"usr");
        if(m.getInt("schema")!=1||!c.getPackageName().equals(m.getString("app_id"))||!compiled.equals(m.getString("prefix"))
            ||!new File(compiled).getCanonicalFile().equals(prefix.getCanonicalFile()))
            throw new IOException("Runtime prefix/package does not match this installation (primary Android user required).");
        File libs=new File(c.getApplicationInfo().nativeLibraryDir).getCanonicalFile();
        String stamp=hex(MessageDigest.getInstance("SHA-256").digest(bytes))+"\n"+libs.getPath();
        if(stamp.equals(marker(prefix))&&critical(prefix)){directory(new File(prefix,"tmp"));return prefix;}
        JSONArray rows=m.getJSONArray("entries");
        if(rows.length()==0||rows.length()>MAX_ENTRIES)throw new IOException("Invalid runtime entry count");
        Map<String,JSONObject> entries=new LinkedHashMap<>();Set<String> directories=new HashSet<>();long total=0;
        for(int i=0;i<rows.length();i++){
            JSONObject e=rows.getJSONObject(i);String p=safeRelative(e.getString("path")),kind=e.getString("kind");
            if(entries.put(p,e)!=null||p.equals(".direct-manifest"))throw new IOException("Duplicate/reserved runtime entry");
            int slash=p.lastIndexOf('/');while(slash>=0){directories.add(p.substring(0,slash));slash=p.lastIndexOf('/',slash-1);}
            if(kind.equals("link"))safeRelative(e.getString("target"));
            else{
                long size=e.getLong("size");
                if(!kind.equals("data")&&!kind.equals("native")||size<0||size>MAX_FILE||!e.getString("sha256").matches("[0-9a-f]{64}"))
                    throw new IOException("Invalid runtime manifest file");
                total+=size;if(total>MAX_TOTAL)throw new IOException("Runtime exceeds size limit");
            }
        }
        for(Map.Entry<String,JSONObject> x:entries.entrySet()){
            if(directories.contains(x.getKey()))throw new IOException("Runtime entry is also a parent directory");
            JSONObject e=x.getValue();
            if(e.getString("kind").equals("link")){
                String target=e.getString("target");JSONObject dst=entries.get(target);
                if(!directories.contains(target)&&(dst==null||dst.getString("kind").equals("link")))
                    throw new IOException("Unresolved runtime link");
            }
        }
        long dataBytes=0;for(JSONObject e:entries.values())if(e.getString("kind").equals("data"))dataBytes+=e.getLong("size");
        if(c.getFilesDir().getUsableSpace()<dataBytes+128L*1024*1024)throw new IOException("Not enough storage to install runtime");
        File stage=File.createTempFile("direct-runtime-",".stage",c.getFilesDir());
        if(!stage.delete()||!stage.mkdir())throw new IOException("Cannot stage runtime");
        File previous=new File(c.getFilesDir(),"usr.direct-previous");
        boolean committed=false,oldMoved=false;
        try{
            Set<String> seen=new HashSet<>();
            try(ZipInputStream zip=new ZipInputStream(c.getAssets().open(DATA,AssetManager.ACCESS_STREAMING))){
                ZipEntry item;byte[] b=new byte[65536];
                while((item=zip.getNextEntry())!=null){
                    String path=safeRelative(item.getName());JSONObject e=entries.get(path);
                    if(item.isDirectory()||e==null||!e.getString("kind").equals("data")||!seen.add(path))
                        throw new IOException("Unexpected runtime ZIP entry");
                    File f=new File(stage,path);directory(f.getParentFile());
                    MessageDigest md=MessageDigest.getInstance("SHA-256");long n=0,expected=e.getLong("size");
                    try(OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){
                        int read;while((read=zip.read(b))!=-1){n+=read;if(n>expected)throw new IOException("Runtime file exceeds manifest");md.update(b,0,read);out.write(b,0,read);}
                    }
                    if(n!=expected||!hex(md.digest()).equals(e.getString("sha256")))throw new IOException("Runtime file integrity failed: "+path);
                    Os.chmod(f.getAbsolutePath(),0600);
                    zip.closeEntry();
                }
            }
            for(Map.Entry<String,JSONObject> row:entries.entrySet()){
                String path=row.getKey();JSONObject e=row.getValue();String kind=e.getString("kind");
                if(kind.equals("data")&&!seen.contains(path))throw new IOException("Missing runtime file: "+path);
                if(kind.equals("native")){
                    String name=e.getString("name");if(!name.matches("libdbc14_[0-9a-f]{24}\\.so"))throw new IOException("Bad native file name");
                    File f=new File(libs,name);
                    if(!f.getCanonicalFile().getParentFile().equals(libs)||!f.isFile()||f.length()!=e.getLong("size")||!sha(f).equals(e.getString("sha256")))
                        throw new IOException("Missing/modified APK native ELF: "+name);
                    if((e.getBoolean("pie")||e.optBoolean("static_executable"))&&!f.canExecute())
                        throw new IOException("Android did not extract executable native file: "+name);
                    link(stage,path,f.getAbsolutePath());
                }
            }
            for(String d:directories)directory(new File(stage,d));
            for(Map.Entry<String,JSONObject> row:entries.entrySet())if(row.getValue().getString("kind").equals("link"))
                link(stage,row.getKey(),new File(prefix,row.getValue().getString("target")).getAbsolutePath());
            directory(new File(stage,"tmp"));
            try(FileOutputStream f=new FileOutputStream(new File(stage,".direct-manifest"))){f.write(stamp.getBytes(StandardCharsets.UTF_8));f.getFD().sync();}
            if(exists(previous)){
                // Recover an interrupted prior install rather than discard its only copy.
                if(!exists(prefix)){if(!previous.renameTo(prefix))throw new IOException("Cannot recover old runtime");}
                else removeTree(previous);
            }
            if(exists(prefix)){if(!prefix.renameTo(previous))throw new IOException("Cannot stage previous runtime");oldMoved=true;}
            if(!stage.renameTo(prefix))throw new IOException("Cannot activate verified runtime");
            if(!critical(prefix)){removeTree(prefix);throw new IOException("Critical Wine executables missing after installation");}
            committed=true;
            if(oldMoved)try{removeTree(previous);}catch(IOException ignored){}
            return prefix;
        }finally{
            if(!committed){
                if(oldMoved&&!exists(prefix)&&!previous.renameTo(prefix))throw new IOException("Runtime rollback failed; prior copy retained at "+previous);
                if(exists(stage))removeTree(stage);
            }
        }
    }
}

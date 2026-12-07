package com.winlator;

import android.content.Context;
import android.net.Uri;
import com.winlator.container.Container;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Imports DBC14 profile and texture mods only. Never imports executable files. */
final class DBC14PatchManager {
    private static final long LIMIT=2L*1024*1024*1024;
    private static final String GAME="My Games/Don Bradman Cricket 14";
    static File profileDir(Container c) {
        File user=c.getUserDir();
        File a=new File(user,"Documents/"+GAME), b=new File(user,"My Documents/"+GAME);
        if(new File(a,"PMD000.SAV").isFile() || new File(a,"config.ini").isFile())return a;
        if(new File(b,"PMD000.SAV").isFile() || new File(b,"config.ini").isFile())return b;
        return new File(user,"Documents").isDirectory() ? a :
            new File(user,"My Documents").isDirectory() ? b : a;
    }
    private static File child(File root,String relative)throws IOException{
        File f=new File(root,relative).getCanonicalFile();
        if(!f.getPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("Unsafe patch path");
        return f;
    }
    private static String relative(String name)throws IOException{
        String n=name.replace('\\','/');
        if(n.startsWith("/")||n.indexOf(':')>=0||n.indexOf('\0')>=0)throw new IOException("Unsafe archive entry");
        String[] parts=n.split("/");
        for(String p:parts)if(p.equals("..")||p.equals("."))throw new IOException("Unsafe archive entry");
        if(parts.length==0)return null;
        String last=parts[parts.length-1];
        if(last.equalsIgnoreCase("PMD000.SAV"))return "PMD000.SAV";
        for(int i=0;i<parts.length-1;i++)if(parts[i].equalsIgnoreCase("textures")){
            String ext=last.toLowerCase(Locale.ROOT);
            if(!ext.endsWith(".dds")&&!ext.endsWith(".png")&&!ext.endsWith(".tga")&&!ext.endsWith(".bmp"))return null;
            StringBuilder s=new StringBuilder("textures");
            for(int j=i+1;j<parts.length;j++){if(parts[j].isEmpty())throw new IOException("Empty path");s.append('/').append(parts[j]);}
            return s.toString();
        }
        return null;
    }
    private static void parent(File f)throws IOException{
        File p=f.getParentFile();if(!p.isDirectory()&&!p.mkdirs())throw new IOException("Cannot create folder");
    }
    private static void atomicCopy(File source,File dest)throws IOException{
        parent(dest);
        Path tmp=Files.createTempFile(dest.getParentFile().toPath(),".dbc14-",".tmp");
        try{
            Files.copy(source.toPath(),tmp,StandardCopyOption.REPLACE_EXISTING);
            try{Files.move(tmp,dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,dest.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    private static void removeTree(File f){
        File[] list=f.listFiles();if(list!=null)for(File x:list)removeTree(x);f.delete();
    }
    private static File base(Context c,Container container){
        return new File(c.getFilesDir(),"dbc14-patch-backups/"+container.id);
    }
    static String apply(Context context,Container container,Uri uri,boolean rawProfile)throws IOException{
        File dest=profileDir(container), base=base(context,container);
        if(!base.isDirectory()&&!base.mkdirs())throw new IOException("Cannot create backup directory");
        File transaction=new File(base,"patch-"+UUID.randomUUID());
        if(!transaction.mkdir())throw new IOException("Cannot create patch workspace");
        File incoming=new File(transaction,"incoming"), backup=new File(transaction,"backup");
        incoming.mkdirs();backup.mkdirs();
        TreeSet<String> paths=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        List<String> applied=new ArrayList<>();
        long bytes=0;
        try{
            if(rawProfile){
                try(InputStream in=context.getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Cannot open profile");
                    File f=child(incoming,"PMD000.SAV");bytes=copy(in,f,64L*1024*1024);paths.add("PMD000.SAV");
                }
            }else{
                InputStream raw=context.getContentResolver().openInputStream(uri);
                if(raw==null)throw new IOException("Cannot open ZIP");
                try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw))){
                    int count=0;ZipEntry e;
                    while((e=zip.getNextEntry())!=null){
                        if(++count>40000)throw new IOException("Too many entries");
                        String rel=relative(e.getName());
                        if(!e.isDirectory()&&rel!=null){
                            if(!paths.add(rel))throw new IOException("Duplicate patch path: "+rel);
                            bytes+=copy(zip,child(incoming,rel),Math.min(LIMIT-bytes,rel.equals("PMD000.SAV")?64L*1024*1024:64L*1024*1024));
                        }else{
                            byte[] buf=new byte[8192];int n;
                            while((n=zip.read(buf))!=-1){bytes+=n;if(bytes>LIMIT)throw new IOException("Archive too large");}
                        }
                        zip.closeEntry();
                    }
                }
            }
            if(paths.isEmpty())throw new IOException("No PMD000.SAV or supported textures found");
            File save=new File(incoming,"PMD000.SAV");
            if(save.isFile())validateProfile(save);
            ArrayList<String> existing=new ArrayList<>();
            for(String rel:paths){
                File original=child(dest,rel);
                if(original.exists()){
                    if(!original.isFile())throw new IOException("Unexpected destination: "+rel);
                    atomicCopy(original,child(backup,rel));existing.add(rel);
                }
            }
            Files.write(new File(transaction,"paths.txt").toPath(),paths,java.nio.charset.StandardCharsets.UTF_8);
            Files.write(new File(transaction,"existing.txt").toPath(),existing,java.nio.charset.StandardCharsets.UTF_8);
            // Record destination before modifying it. Pending backups can be restored after interruption.
            Files.write(new File(transaction,"destination.txt").toPath(),
                Collections.singletonList(dest.getCanonicalPath()),java.nio.charset.StandardCharsets.UTF_8);
            Files.write(new File(transaction,"pending").toPath(),new byte[]{1});
            for(String rel:paths){
                applied.add(rel);atomicCopy(child(incoming,rel),child(dest,rel));
            }
            Files.write(new File(transaction,"complete").toPath(),new byte[]{1});
            Files.deleteIfExists(new File(transaction,"pending").toPath());
            removeTree(incoming);
            return "Installed "+paths.size()+" file(s). "+(save.isFile()||paths.contains("PMD000.SAV")?"Profile included. ":"")+"Backup: "+transaction.getName();
        }catch(IOException|RuntimeException error){
            if(new File(transaction,"pending").isFile()){
                try{restoreTransaction(container,transaction);}
                catch(Exception recovery){throw new IOException("Install interrupted; use Restore latest backup. "+error.getMessage(),error);}
            }else removeTree(transaction);
            throw new IOException(error.getMessage(),error);
        }
    }
    private static long copy(InputStream in,File file,long max)throws IOException{
        if(max<=0)throw new IOException("Patch too large");parent(file);
        long total=0;byte[] buffer=new byte[65536];
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(file))){
            int n;while((n=in.read(buffer))!=-1){total+=n;if(total>max)throw new IOException("Patch entry too large");out.write(buffer,0,n);}
        }
        if(total==0)throw new IOException("Empty patch file");
        return total;
    }
    private static void validateProfile(File f)throws IOException{
        if(f.length()<1024)throw new IOException("Profile too small");
        byte[] header=new byte[128];int n;
        try(InputStream in=new FileInputStream(f)){n=in.read(header);}
        String h=new String(header,0,Math.max(n,0),java.nio.charset.StandardCharsets.ISO_8859_1);
        if(!h.contains("Don Bradman Cricket 14 Profile"))throw new IOException("Unrecognized DBC14 PC profile");
    }
    private static void restoreTransaction(Container container,File t)throws IOException{
        File base=profileDir(container).getCanonicalFile();
        File dest=new File(Files.readAllLines(new File(t,"destination.txt").toPath()).get(0)).getCanonicalFile();
        File user=container.getUserDir().getCanonicalFile();
        if(!dest.getPath().startsWith(user.getPath()+File.separator) && !dest.equals(base))
            throw new IOException("Backup destination no longer matches this container");
        Set<String> existing=new HashSet<>(Files.readAllLines(new File(t,"existing.txt").toPath()));
        for(String rel:Files.readAllLines(new File(t,"paths.txt").toPath())){
            if(relative(rel)==null)throw new IOException("Invalid backup entry");
            File target=child(dest,rel);
            if(existing.contains(rel))atomicCopy(child(new File(t,"backup"),rel),target);
            else Files.deleteIfExists(target.toPath());
        }
        Files.write(new File(t,"restored").toPath(),new byte[]{1});
        Files.deleteIfExists(new File(t,"pending").toPath());
    }
    static String restoreLatest(Context context,Container container)throws IOException{
        File[] list=base(context,container).listFiles(f->f.isDirectory()&&!new File(f,"restored").exists()&&(new File(f,"complete").isFile()||new File(f,"pending").isFile()));
        if(list==null||list.length==0)throw new IOException("No patch backup exists for this game environment");
        Arrays.sort(list,(a,b)->Long.compare(b.lastModified(),a.lastModified()));
        restoreTransaction(container,list[0]);
        return "Restored "+list[0].getName();
    }
}

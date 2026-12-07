package com.dbc14.direct;

import android.content.Context;
import android.net.Uri;
import android.system.Os;
import java.io.*;
import java.nio.channels.*;
import java.util.*;
import java.util.zip.*;
import java.util.function.Consumer;

/** Imports a user-owned PC game ZIP, no game binaries are bundled or downloaded. */
public final class DirectGameFiles {
    private static final long MAX=16L*1024*1024*1024,MAX_ENTRY=8L*1024*1024*1024;
    private DirectGameFiles(){}
    public static final class Game {
        public final File root,exe;public final String arch;
        Game(File root,File exe,String arch){this.root=root;this.exe=exe;this.arch=arch;}
    }
    public static final class SessionLock implements Closeable {
        private final RandomAccessFile file;private final FileLock lock;
        public SessionLock(Context c)throws IOException{
            file=new RandomAccessFile(new File(c.getFilesDir(),"direct-session.lock"),"rw");
            FileLock acquired;
            try{acquired=file.getChannel().tryLock();}
            catch(OverlappingFileLockException e){file.close();throw new IOException("Another Direct session is using the game");}
            catch(IOException e){file.close();throw e;}
            if(acquired==null){file.close();throw new IOException("Another Direct session is using the game");}
            lock=acquired;
        }
        @Override public void close()throws IOException{try{lock.release();}finally{file.close();}}
    }
    static File child(File root,String name){
        File[] files=root.listFiles();if(files!=null)for(File f:files)if(f.getName().equalsIgnoreCase(name)&&f.isFile())return f;
        return null;
    }
    public static String pe(File f,boolean dll)throws IOException{
        try(RandomAccessFile in=new RandomAccessFile(f,"r")){
            if(in.length()<66||in.readUnsignedByte()!=77||in.readUnsignedByte()!=90)throw new IOException("Not a Windows executable");
            in.seek(60);int offset=Integer.reverseBytes(in.readInt());
            if(offset<64||offset>16*1024*1024||offset+26L>in.length())throw new IOException("Invalid PE header");
            in.seek(offset);if(Integer.reverseBytes(in.readInt())!=0x4550)throw new IOException("Invalid PE signature");
            int machine=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            in.seek(offset+20);int optional=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));int flags=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int magic=Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            if(optional<2||(flags&2)==0||((flags&0x2000)!=0)!=dll)throw new IOException("Wrong PE file type");
            if(machine==0x14c&&magic==0x10b)return "x86";
            if(machine==0x8664&&magic==0x20b)return "x64";
            throw new IOException("Unsupported game architecture");
        }
    }
    private static Game inspect(File root)throws IOException{
        File exe=child(root,"cricket14.exe"),data=child(root,"data-0.blobset.pc");
        if(exe==null||data==null||data.length()==0)throw new IOException("Game folder must contain cricket14.exe and data-0.blobset.pc");
        return new Game(root,exe,pe(exe,false));
    }
    public static Game current(Context c)throws IOException{return inspect(new File(c.getFilesDir(),"direct-game"));}
    private static void find(File root,int depth,List<File> found){
        if(child(root,"cricket14.exe")!=null&&child(root,"data-0.blobset.pc")!=null)found.add(root);
        if(depth==0)return;
        File[] files=root.listFiles(File::isDirectory);if(files!=null)for(File f:files)find(f,depth-1,found);
    }
    public static String importZip(Context c,Uri uri,Consumer<String> status)throws Exception{
        try(SessionLock lock=new SessionLock(c)){
            File parent=c.getFilesDir(),target=new File(parent,"direct-game"),previous=new File(parent,"direct-game.previous");
            File stage=File.createTempFile("direct-game-",".stage",parent);
            if(!stage.delete()||!stage.mkdir())throw new IOException("Cannot stage game");
            long total=0,last=0;int count=0;boolean oldMoved=false,committed=false;
            try{
                InputStream raw=c.getContentResolver().openInputStream(uri);if(raw==null)throw new IOException("Cannot open ZIP");
                Set<String> paths=new HashSet<>();
                try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(raw))){
                    ZipEntry e;byte[] b=new byte[65536];
                    while((e=zip.getNextEntry())!=null){
                        String name=e.getName();if(e.isDirectory()&&name.endsWith("/"))name=name.substring(0,name.length()-1);
                        name=DirectRuntimeAssets.safeRelative(name);
                        if(name.indexOf(':')>=0||++count>60000||!paths.add(name.toLowerCase(Locale.ROOT)))throw new IOException("Unsafe or duplicate ZIP path");
                        File f=new File(stage,name);
                        if(e.isDirectory()){DirectRuntimeAssets.directory(f);continue;}
                        DirectRuntimeAssets.directory(f.getParentFile());
                        if(f.exists())throw new IOException("Duplicate file path");
                        long n=0;
                        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){
                            int read;while((read=zip.read(b))!=-1){
                                n+=read;total+=read;
                                if(n>MAX_ENTRY||total>MAX)throw new IOException("Game ZIP exceeds size limit");
                                out.write(b,0,read);
                                if(total-last>=32L*1024*1024){last=total;if(parent.getUsableSpace()<128L*1024*1024)throw new IOException("Not enough storage");status.accept("Imported "+(total/1024/1024)+" MB");}
                            }
                        }
                        Os.chmod(f.getAbsolutePath(),0600);
                        zip.closeEntry();
                    }
                }
                List<File> roots=new ArrayList<>();find(stage,3,roots);
                if(roots.size()!=1)throw new IOException("ZIP must contain exactly one DBC14 game directory");
                Game checked=inspect(roots.get(0));
                if(DirectRuntimeAssets.exists(previous)){
                    if(!DirectRuntimeAssets.exists(target)){if(!previous.renameTo(target))throw new IOException("Cannot recover prior import");}
                    else DirectRuntimeAssets.removeTree(previous);
                }
                if(DirectRuntimeAssets.exists(target)){if(!target.renameTo(previous))throw new IOException("Cannot protect old game folder");oldMoved=true;}
                if(!checked.root.renameTo(target))throw new IOException("Cannot activate imported game");
                committed=true;
                if(oldMoved)try{DirectRuntimeAssets.removeTree(previous);}catch(IOException ignored){}
                return "Game imported: "+checked.arch+" · "+(total/1024/1024)+" MB. Original ZIP and existing career profile are unchanged.";
            }finally{
                if(!committed&&oldMoved&&!DirectRuntimeAssets.exists(target)&&!previous.renameTo(target))
                    throw new IOException("Game import rollback failed; previous folder retained");
                if(DirectRuntimeAssets.exists(stage))DirectRuntimeAssets.removeTree(stage);
            }
        }
    }
}

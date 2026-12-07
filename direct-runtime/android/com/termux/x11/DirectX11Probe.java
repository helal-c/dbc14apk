package com.termux.x11;

import android.net.LocalSocket;
import android.net.LocalSocketAddress;
import android.os.SystemClock;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** Small X11 core-protocol client for a private authenticated render self-test.
 * Draws a synthetic colour chart on the root, not any proprietary game content.
 */
final class DirectX11Probe {
    private static ByteBuffer little(int n){return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN);}
    private static ByteBuffer wrap(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    private static byte[] read(InputStream in,int n)throws IOException{byte[] b=new byte[n];new DataInputStream(in).readFully(b);return b;}
    private static int u16(ByteBuffer b,int at){return Short.toUnsignedInt(b.getShort(at));}
    private static void write(OutputStream out,ByteBuffer b)throws IOException{out.write(b.array(),0,b.position());out.flush();}
    private static ByteBuffer request(int op,int minor,int units){return little(units*4).put((byte)op).put((byte)minor).putShort((short)units);}
    private static ByteBuffer response(InputStream in)throws IOException{
        for(int i=0;i<128;i++){
            ByteBuffer b=wrap(read(in,32));
            int type=b.get(0)&127;
            if(type==0)throw new IOException("X11 protocol error "+(b.get(1)&255)+" on opcode "+(b.get(10)&255));
            if(type==1){int extra=b.getInt(4);if(extra<0||extra>16384)throw new IOException("Invalid X11 reply");if(extra!=0)read(in,extra*4);return b;}
            if(type==35){int extra=b.getInt(4);if(extra<0||extra>16384)throw new IOException("Invalid X11 event");if(extra!=0)read(in,extra*4);}
        }
        throw new IOException("No X11 reply");
    }
    static void run(File socket,byte[] cookie,Consumer<String> report)throws Exception{
        runInternal(socket,cookie,report,0,0);
    }
    static void awaitSize(File socket,byte[] cookie,int width,int height)throws Exception{
        runInternal(socket,cookie,s->{},width,height);
    }
    private static void runInternal(File socket,byte[] cookie,Consumer<String> report,int expectedW,int expectedH)throws Exception{
        LocalSocket sock=null;
        long until=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<until){
            LocalSocket candidate=new LocalSocket();
            try{candidate.connect(new LocalSocketAddress(socket.getAbsolutePath(),LocalSocketAddress.Namespace.FILESYSTEM));sock=candidate;break;}
            catch(IOException e){candidate.close();Thread.sleep(250);}
        }
        if(sock==null)throw new IOException("Private X11 socket not ready");
        try(LocalSocket active=sock){
            active.setSoTimeout(4000);
            InputStream in=active.getInputStream();OutputStream out=active.getOutputStream();
            byte[] name="MIT-MAGIC-COOKIE-1".getBytes(StandardCharsets.US_ASCII);
            ByteBuffer setup=little(12+((name.length+3)&~3)+cookie.length);
            setup.put((byte)'l').put((byte)0).putShort((short)11).putShort((short)0).putShort((short)name.length).putShort((short)cookie.length).putShort((short)0);
            setup.put(name);while(setup.position()%4!=0)setup.put((byte)0);setup.put(cookie);write(out,setup);
            ByteBuffer head=wrap(read(in,8));
            int n=u16(head,6)*4;
            if(n<0||n>262140)throw new IOException("Invalid X11 setup");
            ByteBuffer b=wrap(read(in,n));
            if((head.get(0)&255)!=1||n<32)throw new IOException("X11 authentication/setup refused");
            int rootAt=32+((u16(b,16)+3)&~3)+(b.get(21)&255)*8;
            if(rootAt+40>n||(b.get(20)&255)==0)throw new IOException("No X11 screen");
            int root=b.getInt(rootAt),base=b.getInt(4),mask=b.getInt(8),white=b.getInt(rootAt+8),black=b.getInt(rootAt+12);
            if(expectedW>0){
                long end=SystemClock.elapsedRealtime()+20000;
                while(SystemClock.elapsedRealtime()<end){
                    write(out,request(14,0,2).putInt(root));ByteBuffer geom=response(in);
                    if(u16(geom,16)==expectedW&&u16(geom,18)==expectedH)return;
                    Thread.sleep(300);
                }
                throw new IOException("Display did not reach expected game resolution "+expectedW+"x"+expectedH);
            }
            int gc=base|Integer.lowestOneBit(mask);
            if(gc==base)throw new IOException("No X11 resource IDs");
            write(out,request(55,0,5).putInt(gc).putInt(root).putInt(4).putInt(white)); // CreateGC foreground
            int lastW=0,lastH=0;
            for(int i=0;i<120;i++){ // bounded test, 60 seconds; user may stop earlier
                write(out,request(14,0,2).putInt(root));
                ByteBuffer geom=response(in);
                int w=u16(geom,16),h=u16(geom,18);
                if(w<8||h<8||w>32767||h>32767)throw new IOException("Invalid root geometry");
                if(w!=lastW||h!=lastH||i%4==0){
                    int[] colors={0x1b503c,0x357fb7,0xd0aa5f,0x946293};
                    // Root is normally a 24-bit TrueColor screen. White/black
                    // edge stripes use server-supplied pixel values.
                    for(int j=0;j<4;j++){
                        int x=w*j/4,next=w*(j+1)/4;
                        rect(out,root,gc,colors[j],x,0,next-x,h);
                    }
                    rect(out,root,gc,white,0,0,w,Math.max(2,h/80));
                    rect(out,root,gc,black,0,h-Math.max(2,h/80),w,Math.max(2,h/80));
                    rect(out,root,gc,white,0,0,Math.max(2,w/100),h);
                    rect(out,root,gc,black,w-Math.max(2,w/100),0,Math.max(2,w/100),h);
                    // Round trip catches protocol errors. This proves the server accepted
                    // drawing, not that a physical screen was visually verified.
                    write(out,request(43,0,1));response(in);
                    if(w!=lastW||h!=lastH)report.accept("Private X11 render commands accepted: "+w+" x "+h+" (confirm colour chart visually)");
                    lastW=w;lastH=h;
                }
                Thread.sleep(500);
            }
        }
    }
    private static void rect(OutputStream out,int root,int gc,int color,int x,int y,int w,int h)throws IOException{
        write(out,request(56,0,4).putInt(gc).putInt(4).putInt(color));
        write(out,request(70,0,5).putInt(root).putInt(gc).putShort((short)x).putShort((short)y).putShort((short)w).putShort((short)h));
    }
}

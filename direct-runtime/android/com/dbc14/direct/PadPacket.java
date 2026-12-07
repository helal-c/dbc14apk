package com.dbc14.direct;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Fixed size D14P v1. Local session key prevents cross-session input. */
public final class PadPacket {
    private PadPacket() {}
    public static byte[] token(String value) {
        if(value==null||!value.matches("[0-9a-fA-F]{32}"))throw new IllegalArgumentException("Use the 32 hex digit token.");
        byte[] key=new byte[16];
        for(int i=0;i<16;i++)key[i]=(byte)Integer.parseInt(value.substring(i*2,i*2+2),16);
        return key;
    }
    public static short axis(float v) {
        if(!Float.isFinite(v))return 0;
        v=Math.max(-1f,Math.min(1f,v));
        return (short)Math.round(v*(v<0?32768f:32767f));
    }
    public static float gain(float magnitude,float dead,float gain) {
        if(!Float.isFinite(magnitude)||magnitude<=dead)return 0;
        return Math.max(0,Math.min(1,(magnitude-dead)/(1-dead)*gain));
    }
    public static byte[] encode(byte[] key,int seq,int buttons,int lt,int rt,float lx,float ly,float rx,float ry) {
        if(key==null||key.length!=16)throw new IllegalArgumentException("Invalid token");
        return ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN)
            .put(new byte[]{'D','1','4','P'}).put(key).putInt(seq).putShort((short)(buttons&0xf3ff))
            .put((byte)Math.max(0,Math.min(255,lt))).put((byte)Math.max(0,Math.min(255,rt)))
            .putShort(axis(lx)).putShort(axis(ly)).putShort(axis(rx)).putShort(axis(ry)).array();
    }
}

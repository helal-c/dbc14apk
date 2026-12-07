package com.dbc14.direct;
import java.util.Arrays;
public class PadPacketTest {
    public static void main(String[] args){
        byte[] bytes=PadPacket.encode(PadPacket.token("00112233445566778899aabbccddeeff"),5,65535,255,64,-1,1,-.5f,.5f);
        StringBuilder h=new StringBuilder();for(byte x:bytes)h.append(String.format("%02x",x&255));
        if(!h.toString().equals("4431345000112233445566778899aabbccddeeff05000000fff3ff400080ff7f00c00040"))throw new AssertionError(h);
        if(PadPacket.gain(.05f,.08f,1.1f)!=0f||PadPacket.gain(1,.08f,1.1f)!=1f)throw new AssertionError("gain");
        if(PadPacket.axis(Float.NaN)!=0)throw new AssertionError("NaN");
        try{PadPacket.token("bad");throw new AssertionError("bad token accepted");}catch(IllegalArgumentException expected){}
        System.out.println("Android packet codec matches native test vector");
    }
}

package com.dbc14.direct;

import java.util.ArrayList;
import java.util.List;

/** Landscape controller geometry independent of Android; hit targets never intentionally overlap. */
public final class PadLayout {
    private PadLayout() {}
    public static final float HIT=1.08f;
    public static final class Key {
        public final int code;
        public final float x,y,r;
        Key(int code,float x,float y,float r){this.code=code;this.x=x;this.y=y;this.r=r;}
    }
    public static List<Key> keys(float w,float h){
        List<Key> out=new ArrayList<>();
        if(!(w>h&&h>0))return out;
        float r=Math.min(h*.066f,w*.033f),stick=Math.min(h*.142f,w*.071f);
        out.add(new Key(PadModes.LS,w*.13f,h*.73f,stick));
        out.add(new Key(PadModes.RS,w*.66f,h*.73f,stick));
        out.add(new Key(PadModes.LT,w*.077f,h*.18f,r));
        out.add(new Key(PadModes.LB,w*.077f,h*.37f,r));
        out.add(new Key(PadModes.RT,w*.923f,h*.18f,r));
        out.add(new Key(PadModes.RB,w*.923f,h*.37f,r));
        float f=w*.875f,cy=h*.68f,step=r*2.25f;
        out.add(new Key(PadModes.Y,f,cy-step,r));
        out.add(new Key(PadModes.A,f,cy+step,r));
        out.add(new Key(PadModes.X,f-step,cy,r));
        out.add(new Key(PadModes.B,f+step,cy,r));
        float d=w*.26f,dy=h*.32f,dr=r*.68f,ds=dr*2.25f;
        out.add(new Key(PadModes.UP,d,dy-ds,dr));
        out.add(new Key(PadModes.DOWN,d,dy+ds,dr));
        out.add(new Key(PadModes.LEFT,d-ds,dy,dr));
        out.add(new Key(PadModes.RIGHT,d+ds,dy,dr));
        out.add(new Key(PadModes.L3,w*.29f,h*.86f,r*.72f));
        out.add(new Key(PadModes.R3,w*.52f,h*.72f,r*.72f));
        out.add(new Key(PadModes.BACK,w*.43f,h*.92f,r*.74f));
        out.add(new Key(PadModes.START,w*.54f,h*.92f,r*.74f));
        return out;
    }
    public static final int TABS=1+PadModes.Mode.values().length; // PAD + five game contexts
    public static float barLeft(float w){return w*.16f;}
    public static float barRight(float w){return w*.84f;}
    public static float barTop(float h){return h*.025f;}
    public static float barBottom(float h){return h*.122f;}
    public static int tab(float x,float y,float w,float h){
        if(w<=h||x<barLeft(w)||x>=barRight(w)||y<barTop(h)||y>barBottom(h))return -1;
        return Math.min(TABS-1,(int)((x-barLeft(w))/(barRight(w)-barLeft(w))*TABS));
    }
}

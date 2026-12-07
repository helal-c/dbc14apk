package com.dbc14.direct;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PadModesTest {
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
    private static void eq(String actual,String expected){check(expected.equals(actual),actual+" != "+expected);}
    public static void main(String[] args){
        eq(PadModes.label(PadModes.Mode.MENU,PadModes.Y),"Y");
        eq(PadModes.label(PadModes.Mode.BAT,PadModes.RS),"SHOT");
        eq(PadModes.label(PadModes.Mode.PACE,PadModes.RS),"JUMP / RELEASE");
        eq(PadModes.label(PadModes.Mode.SPIN,PadModes.LS),"TYPE / SPIN");
        eq(PadModes.label(PadModes.Mode.SPIN,PadModes.RS),"RELEASE");
        for(PadModes.Mode m:new PadModes.Mode[]{PadModes.Mode.PACE,PadModes.Mode.SPIN}){
            eq(PadModes.label(m,PadModes.Y),"FULL");eq(PadModes.label(m,PadModes.A),"GOOD");eq(PadModes.label(m,PadModes.B),"SHORT");
            eq(PadModes.label(m,PadModes.X),"SHINE");eq(PadModes.label(m,PadModes.LT),"OVER/AROUND");eq(PadModes.label(m,PadModes.RT),"NEW BALL");
            for(int code:new int[]{PadModes.LS,PadModes.RS,PadModes.LT,PadModes.RT,PadModes.A,PadModes.B,PadModes.X,PadModes.Y}){
                String label=PadModes.label(m,code);check(!label.equals("SHOT")&&!label.equals("FOOTWORK")&&!label.equals("DEFEND")&&!label.equals("RUN")&&!label.equals("AGGRESSIVE"),"batting label in bowling");
            }
        }
        eq(PadModes.label(PadModes.Mode.FIELD,PadModes.Y),"STUMPS S");eq(PadModes.label(PadModes.Mode.FIELD,PadModes.X),"STUMPS N");
        eq(PadModes.label(PadModes.Mode.FIELD,PadModes.A),"THROW S");eq(PadModes.label(PadModes.Mode.FIELD,PadModes.B),"THROW N");
        eq(PadModes.label(PadModes.Mode.FIELD,PadModes.UP),"APPEAL");
        for(float ratio:new float[]{1.25f,4f/3f,16f/10f,16f/9f,2f,19.5f/9f,20f/9f,2.4f,3f}){
            float h=720,w=h*ratio;List<PadLayout.Key> keys=PadLayout.keys(w,h);
            check(keys.size()==18,"missing keys");
            Set<Integer> codes=new HashSet<>();
            for(int i=0;i<keys.size();i++){
                PadLayout.Key a=keys.get(i);float ar=a.r*PadLayout.HIT;
                check(codes.add(a.code),"duplicate key");
                check(a.x-ar>=0&&a.x+ar<=w&&a.y-ar>=0&&a.y+ar<=h,"clipped "+PadModes.original(a.code)+" at "+ratio);
                float cx=Math.max(PadLayout.barLeft(w),Math.min(PadLayout.barRight(w),a.x)),cy=Math.max(PadLayout.barTop(h),Math.min(PadLayout.barBottom(h),a.y));
                check(Math.hypot(a.x-cx,a.y-cy)>=ar,"toolbar collision "+PadModes.original(a.code));
                for(int j=i+1;j<keys.size();j++){PadLayout.Key b=keys.get(j);check(Math.hypot(a.x-b.x,a.y-b.y)>=ar+b.r*PadLayout.HIT,"overlap "+PadModes.original(a.code)+"/"+PadModes.original(b.code)+" at "+ratio);}
                for(PadModes.Mode mode:PadModes.Mode.values())check(!PadModes.label(mode,a.code).isEmpty(),"missing label");
            }
            for(int i=0;i<PadLayout.TABS;i++){
                float x=PadLayout.barLeft(w)+(PadLayout.barRight(w)-PadLayout.barLeft(w))*(i+.5f)/PadLayout.TABS;
                check(PadLayout.tab(x,h*.07f,w,h)==i,"wrong tab hit");
            }
        }
        System.out.println("Five cricket contexts, original bindings and 9 landscape ratios passed");
    }
}

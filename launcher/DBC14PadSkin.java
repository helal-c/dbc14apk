package com.winlator.inputcontrols;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.Typeface;

/** DBC14 stadium controller skin. Rendering only: existing hit boxes and XInput bindings are kept. */
public final class DBC14PadSkin {
    private static final Typeface FONT=Typeface.create("sans-serif-condensed",Typeface.BOLD);
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path arrow=new android.graphics.Path();
    private float opacity;
    public DBC14PadSkin(){p.setTypeface(FONT);p.setTextAlign(Paint.Align.CENTER);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);}
    private int shade(int color,float a){return (color&0xffffff)|(Math.round(255*Math.max(0,Math.min(1,a*opacity)))<<24);}
    private void fill(int c,float a){p.setStyle(Paint.Style.FILL);p.setColor(shade(c,a));}
    private void stroke(int c,float a,float w){p.setStyle(Paint.Style.STROKE);p.setColor(shade(c,a));p.setStrokeWidth(Math.max(1f,w));}
    private void circle(Canvas c,float x,float y,float radius,int color,float alpha){fill(color,alpha);c.drawCircle(x,y,Math.max(0,radius),p);}
    private void ring(Canvas c,float x,float y,float radius,int color,float alpha,float width){stroke(color,alpha,width);c.drawCircle(x,y,Math.max(0,radius),p);}
    private void box(Canvas c,float l,float t,float r,float b,float radius,int color,float alpha,boolean outline,float w){
        if(outline)stroke(color,alpha,w);else fill(color,alpha);
        c.drawRoundRect(l,t,r,b,radius,radius,p);
    }
    private void text(Canvas c,String value,float x,float y,float width,float size,int color){
        if(value==null||value.isEmpty())return;
        p.setTextSize(Math.max(1f,size));
        float measure=p.measureText(value);
        if(measure>width&&width>0)p.setTextSize(p.getTextSize()*width/measure);
        // Small dark stroke keeps the labels legible against the pitch.
        float baseline=y-(p.ascent()+p.descent())*.5f;
        stroke(0x0c1916,1,Math.max(1,p.getTextSize()*.13f));
        c.drawText(value,x,baseline,p);
        fill(color,1);c.drawText(value,x,baseline,p);
    }
    private static int accent(Binding b){
        switch(b){
            case GAMEPAD_BUTTON_A:return 0x7ee6a1;
            case GAMEPAD_BUTTON_B:return 0xff8c82;
            case GAMEPAD_BUTTON_X:return 0x89c5ff;
            case GAMEPAD_BUTTON_Y:return 0xf6d36c;
            case GAMEPAD_BUTTON_L2:case GAMEPAD_BUTTON_R2:return 0xf3d690;
            case GAMEPAD_BUTTON_L1:case GAMEPAD_BUTTON_R1:return 0xb3d9b4;
            default:return 0xc0e5ce;
        }
    }
    private void face(Canvas c,Rect b,ControlElement.Shape shape,Binding binding,String label,boolean pressed){
        float x=b.exactCenterX(),y=b.exactCenterY(),radius=Math.min(b.width(),b.height())*.5f;
        float w=Math.max(1.3f,radius*.065f);
        int color=accent(binding),dark=pressed?0x315e47:0x102820;
        if(shape==ControlElement.Shape.CIRCLE){
            circle(c,x,y,radius,dark,.88f);
            ring(c,x,y,radius-w*.5f,color,.96f,w);
            circle(c,x,y,radius*.76f,color,pressed?.38f:.105f);
            ring(c,x,y,radius*.76f,color,.36f,w*.65f);
        }else{
            float rr=shape==ControlElement.Shape.ROUND_RECT?radius*.86f:radius*.42f;
            box(c,b.left,b.top,b.right,b.bottom,rr,dark,.9f,false,w);
            box(c,b.left+w*.5f,b.top+w*.5f,b.right-w*.5f,b.bottom-w*.5f,rr,color,.95f,true,w);
            float inset=radius*.19f;
            box(c,b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,rr*.7f,color,pressed?.32f:.09f,false,w);
        }
        text(c,label,x,y,b.width()*.76f,radius*.93f,color);
    }
    private void stick(Canvas c,Rect b,PointF pos,String label){
        float x=b.exactCenterX(),y=b.exactCenterY(),r=Math.min(b.width(),b.height())*.5f;
        float w=Math.max(1.2f,r*.025f);
        circle(c,x,y,r,0x102820,.65f);
        ring(c,x,y,r-w*.5f,0xb7dac5,.83f,w*1.7f);
        ring(c,x,y,r*.70f,0x8cbea4,.47f,w);
        stroke(0xb7dac5,.62f,w*1.4f);
        c.drawLine(x-r*.92f,y,x-r*.79f,y,p);c.drawLine(x+r*.79f,y,x+r*.92f,y,p);
        c.drawLine(x,y-r*.92f,x,y-r*.79f,p);c.drawLine(x,y+r*.79f,x,y+r*.92f,p);
        // Keep the thumb within the visible ring while preserving the true analog deflection.
        float dx=pos==null?0:pos.x-x,dy=pos==null?0:pos.y-y;
        float len=(float)Math.hypot(dx,dy),travel=r*.54f;
        if(len>0){float factor=Math.min(1f,travel/len);dx*=factor;dy*=factor;}
        float tx=x+dx,ty=y+dy,tr=r*.40f;
        circle(c,tx,ty,tr,0x487a60,.97f);
        ring(c,tx,ty,tr-w*.5f,0xc3f0cd,.92f,w*2.1f);
        ring(c,tx,ty,tr*.63f,0x95c5a7,.45f,w);
        text(c,label,x,y+r*.78f,r*1.65f,r*.22f,0xe1f4e5);
    }
    private void dpad(Canvas c,Rect b,boolean[] state){
        float x=b.exactCenterX(),y=b.exactCenterY(),r=Math.min(b.width(),b.height())*.5f;
        float w=Math.max(1.2f,r*.033f),d=r*.32f;
        circle(c,x,y,r,0x102820,.70f);
        ring(c,x,y,r-w*.5f,0xb7dac5,.75f,w);
        for(int i=0;i<4;i++){
            c.save();c.rotate(90f*i,x,y);
            boolean on=state!=null&&state.length>i&&state[i];
            box(c,x-d,y-r*.91f,x+d,y-r*.16f,r*.13f,on?0x65ae7c:0x28483b,.94f,false,w);
            box(c,x-d,y-r*.91f,x+d,y-r*.16f,r*.13f,0xb7dac5,.76f,true,w);
            arrow.reset();arrow.moveTo(x,y-r*.75f);arrow.lineTo(x-d*.48f,y-r*.49f);arrow.lineTo(x+d*.48f,y-r*.49f);arrow.close();
            fill(0xe0f2e4,.96f);c.drawPath(arrow,p);c.restore();
        }
        circle(c,x,y,r*.12f,0x99c9ab,.85f);
    }
    public boolean draw(Canvas c,ControlElement.Type type,ControlElement.Shape shape,Rect b,Binding binding,
                        String label,PointF pos,boolean[] states,boolean pressed,float opacity){
        if(b.width()<=0||b.height()<=0||binding==null||!binding.isGamepad())return false;
        this.opacity=Math.max(.15f,Math.min(1f,opacity));
        switch(type){
            case BUTTON: face(c,b,shape,binding,label,pressed);return true;
            case STICK: stick(c,b,pos,label);return true;
            case D_PAD: dpad(c,b,states);return true;
            default:return false;
        }
    }
}

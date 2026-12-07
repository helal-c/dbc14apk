package com.dbc14.direct;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.HapticFeedbackConstants;
import android.widget.EditText;
import java.net.*;
import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** In-app overlay for the independent display host. No accessibility or global overlay permissions. */
public final class DirectPadView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final BooleanSupplier displayConnected;
    private final List<Slot> slots=new ArrayList<>();
    private Sender sender;
    private byte[] key;
    private int port,sequence;
    private boolean foreground, paired, visible=true;
    private float gain=1.1f,dead=.08f;
    private static final int LS=-1,RS=-2,LT=-3,RT=-4;
    private final Runnable tick=new Runnable(){public void run(){
        if(!foreground||!isAttachedToWindow())return;
        if(!active()){clear();send();}else send();
        invalidate();postDelayed(this,50);
    }};
    private static final class Slot {
        final String text;final int code;final float x,y,r;
        int pointer=-1;float ax,ay;
        Slot(String s,int c,float x,float y,float r){text=s;code=c;this.x=x;this.y=y;this.r=r;}
    }
    private static final class Message {
        final byte[] bytes;final int port;
        Message(byte[] b,int p){bytes=b;port=p;}
    }
    private static final class Sender extends Thread {
        final ArrayBlockingQueue<Message> queue=new ArrayBlockingQueue<>(48);
        volatile boolean closing;
        Sender(){super("DBC14-local-pad");setDaemon(true);}
        void push(Message m){if(closing)return;if(!queue.offer(m)){queue.poll();queue.offer(m);}}
        void stopAfterDrain(){closing=true;interrupt();}
        public void run(){
            try(DatagramSocket sock=new DatagramSocket()){
                InetAddress loopback=InetAddress.getByName("127.0.0.1");
                while(!closing||!queue.isEmpty()){
                    Message m;
                    try{m=queue.poll(100,TimeUnit.MILLISECONDS);}catch(InterruptedException e){continue;}
                    if(m!=null)sock.send(new DatagramPacket(m.bytes,m.bytes.length,loopback,m.port));
                }
            }catch(Exception ignored){/* receiver watchdog neutralizes disconnected input */}
        }
    }
    public DirectPadView(Context context,BooleanSupplier connected) {
        super(context);displayConnected=connected;setFocusable(false);setClickable(false);
        paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }
    private boolean active(){return foreground&&hasWindowFocus()&&displayConnected.getAsBoolean()&&getWidth()>getHeight()&&paired&&visible;}
    private void clear(){for(Slot s:slots){s.pointer=-1;s.ax=s.ay=0;}}
    private void send(){
        if(!paired||sender==null)return;
        int buttons=0,lt=0,rt=0;float lx=0,ly=0,rx=0,ry=0;
        if(active())for(Slot s:slots)if(s.pointer>=0){
            if(s.code==LS){lx=s.ax;ly=s.ay;}
            else if(s.code==RS){rx=s.ax;ry=s.ay;}
            else if(s.code==LT)lt=255;
            else if(s.code==RT)rt=255;
            else buttons|=s.code;
        }
        sender.push(new Message(PadPacket.encode(key,++sequence,buttons,lt,rt,lx,ly,rx,ry),port));
    }
    public void resumePad(){foreground=true;removeCallbacks(tick);post(tick);invalidate();}
    public void pausePad(){foreground=false;removeCallbacks(tick);clear();send();invalidate();}
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();sender=new Sender();sender.start();}
    @Override protected void onDetachedFromWindow(){pausePad();if(sender!=null)sender.stopAfterDrain();sender=null;super.onDetachedFromWindow();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus){clear();send();}invalidate();}
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
        super.onSizeChanged(w,h,oldw,oldh);clear();send();slots.clear();
        if(w<=0||h<=0||w<=h)return;
        float r=Math.min(h*.095f,w*.043f),stick=Math.min(h*.145f,w*.077f);
        slots.add(new Slot("LS",LS,w*.13f,h*.74f,stick));
        slots.add(new Slot("RS",RS,w*.70f,h*.74f,stick));
        slots.add(new Slot("LT",LT,w*.08f,h*.14f,r));
        slots.add(new Slot("LB",0x0100,w*.08f,h*.35f,r));
        slots.add(new Slot("RT",RT,w*.92f,h*.14f,r));
        slots.add(new Slot("RB",0x0200,w*.92f,h*.35f,r));
        float f=w*.89f,cy=h*.73f;
        slots.add(new Slot("Y",0x8000,f,cy-r*2.15f,r));
        slots.add(new Slot("A",0x1000,f,cy+r*2.15f,r));
        slots.add(new Slot("X",0x4000,f-r*2.15f,cy,r));
        slots.add(new Slot("B",0x2000,f+r*2.15f,cy,r));
        float d=w*.25f,dy=h*.34f,dr=r*.68f;
        slots.add(new Slot("UP",1,d,dy-dr*2,dr));slots.add(new Slot("DN",2,d,dy+dr*2,dr));
        slots.add(new Slot("L",4,d-dr*2,dy,dr));slots.add(new Slot("R",8,d+dr*2,dy,dr));
        slots.add(new Slot("L3",0x0040,w*.32f,h*.87f,r*.70f));
        slots.add(new Slot("R3",0x0080,w*.58f,h*.87f,r*.70f));
        slots.add(new Slot("BACK",0x0020,w*.44f,h*.94f,r*.72f));
        slots.add(new Slot("START",0x0010,w*.53f,h*.94f,r*.72f));
    }
    private float menuRadius(){return Math.min(getHeight()*.065f,getWidth()*.035f);}
    private boolean menuHit(float x,float y){return Math.hypot(x-getWidth()*.5f,y-menuRadius()*1.2f)<=menuRadius()*1.2f;}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(!foreground||!displayConnected.getAsBoolean()||getWidth()<=getHeight())return;
        float mr=menuRadius();
        circle(canvas,getWidth()*.5f,mr*1.2f,mr,paired?0xcc1f7050:0xcc35453d,paired?"PAD":"PAIR");
        if(!active())return;
        for(Slot s:slots){
            circle(canvas,s.x,s.y,s.r,s.pointer<0?0x66202c28:0xbb34734e,s.text);
            if(s.code==LS||s.code==RS){
                paint.setColor(0x99b0cbb3);paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(s.x+s.ax*s.r*.58f,s.y-s.ay*s.r*.58f,s.r*.34f,paint);
            }
        }
    }
    private void circle(Canvas c,float x,float y,float r,int fill,String text){
        paint.setStyle(Paint.Style.FILL);paint.setColor(fill);c.drawCircle(x,y,r,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,r*.045f));paint.setColor(0xaacfe5d1);c.drawCircle(x,y,r,paint);
        paint.setStyle(Paint.Style.FILL);paint.setTextSize(Math.min(r*.58f,r*2.7f/Math.max(1,text.length())));paint.setTextAlign(Paint.Align.CENTER);paint.setColor(Color.WHITE);
        c.drawText(text,x,y-(paint.ascent()+paint.descent())/2,paint);
    }
    private void choose(){
        if(!paired){pair();return;}
        new AlertDialog.Builder(getContext()).setTitle("DBC14 touch controller")
          .setItems(new String[]{visible?"Hide controls":"Show controls","Pair new session","Sensitivity: "+Math.round(gain*100)+"%","Disconnect"},(dialog,which)->{
            clear();send();
            if(which==0)visible=!visible;
            else if(which==1)pair();
            else if(which==2)new AlertDialog.Builder(getContext()).setTitle("Analog sensitivity")
              .setItems(new String[]{"Precision 80%","Balanced 110%","Fast 150%"},(d,i)->{gain=new float[]{.8f,1.1f,1.5f}[i];}).show();
            else {paired=false;key=null;}
            invalidate();
          }).show();
    }
    private void pair(){
        EditText field=new EditText(getContext());field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setHint("port:32-hex-token");
        new AlertDialog.Builder(getContext()).setTitle("Local Direct Engine session")
          .setMessage("Enter the pairing code displayed by the Direct launcher. No internet server or account is used.")
          .setView(field).setNegativeButton("Cancel",null).setPositiveButton("Pair",(d,w)->{
            try{
                String[] code=field.getText().toString().trim().split(":",-1);
                if(code.length!=2)throw new IllegalArgumentException();
                int p=Integer.parseInt(code[0]);if(p<1024||p>65535)throw new IllegalArgumentException();
                byte[] newKey=PadPacket.token(code[1]);clear();send();
                key=newKey;port=p;sequence=new java.security.SecureRandom().nextInt();paired=true;visible=true;send();invalidate();
            }catch(IllegalArgumentException e){new AlertDialog.Builder(getContext()).setMessage("Invalid pairing code. Use the launcher code exactly.").setPositiveButton("OK",null).show();}
          }).show();
    }
    private void update(Slot s,float x,float y){
        if(s.code!=LS&&s.code!=RS)return;
        float dx=(x-s.x)/s.r,dy=(s.y-y)/s.r;
        float length=(float)Math.hypot(dx,dy), strength=PadPacket.gain(length,dead,gain);
        s.ax=length>0?dx/length*strength:0;s.ay=length>0?dy/length*strength:0;
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        if(!foreground||!displayConnected.getAsBoolean()||getWidth()<=getHeight())return false;
        int action=event.getActionMasked(),index=event.getActionIndex(),id=event.getPointerId(index);
        float x=event.getX(index),y=event.getY(index);
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            if(menuHit(x,y)){if(action==MotionEvent.ACTION_DOWN)choose();return true;}
            if(!active())return false;
            Slot hit=null;double closest=Double.MAX_VALUE;
            for(Slot s:slots){double dist=Math.hypot(x-s.x,y-s.y)/s.r;if(s.pointer<0&&dist<=1.15&&dist<closest){hit=s;closest=dist;}}
            if(hit==null)return action!=MotionEvent.ACTION_DOWN;
            hit.pointer=id;update(hit,x,y);requestUnbufferedDispatch(event);
            if(hit.code!=LS&&hit.code!=RS)performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            send();invalidate();return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            for(Slot s:slots)if(s.pointer>=0){int i=event.findPointerIndex(s.pointer);if(i>=0)update(s,event.getX(i),event.getY(i));else{s.pointer=-1;s.ax=s.ay=0;}}
        }else if(action==MotionEvent.ACTION_CANCEL){clear();}
        else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){for(Slot s:slots)if(s.pointer==id){s.pointer=-1;s.ax=s.ay=0;}}
        send();invalidate();return true;
    }
}

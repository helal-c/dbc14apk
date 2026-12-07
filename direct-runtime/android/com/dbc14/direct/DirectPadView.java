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
    private Runnable embeddedStop;
    public void setEmbeddedStop(Runnable action){embeddedStop=action;}
    private float gain=1.1f,dead=.08f;
    private static final int LS=PadModes.LS,RS=PadModes.RS,LT=PadModes.LT,RT=PadModes.RT;
    private PadModes.Mode mode=PadModes.Mode.MENU;
    private boolean wasConnected;
    private final android.graphics.RectF shape=new android.graphics.RectF();
    private final Runnable tick=new Runnable(){public void run(){
        if(!foreground||!isAttachedToWindow())return;
        boolean connected=displayConnected.getAsBoolean();
        if(!connected&&wasConnected){clear();send();paired=false;key=null;mode=PadModes.Mode.MENU;}
        wasConnected=connected;
        if(!active())clear();
        send();invalidate();postDelayed(this,50);
    }};
    private static final class Slot {
        final int code;final float x,y,r;
        int pointer=-1;float ax,ay;
        Slot(PadLayout.Key k){code=k.code;x=k.x;y=k.y;r=k.r;}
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
        for(PadLayout.Key k:PadLayout.keys(w,h))slots.add(new Slot(k));
    }
    private int toolbarHit(float x,float y){
        if(!paired){
            float r=Math.min(getHeight()*.065f,getWidth()*.035f);
            return Math.hypot(x-getWidth()*.5f,y-r*1.2f)<=r*1.2f?0:-1;
        }
        return PadLayout.tab(x,y,getWidth(),getHeight());
    }
    private void changeMode(PadModes.Mode next){
        clear();send();mode=next;visible=true;invalidate();
    }
    private int accent(int code){
        switch(code){
            case PadModes.A:return 0xff7ee6a1;
            case PadModes.B:return 0xffff8c82;
            case PadModes.X:return 0xff89c5ff;
            case PadModes.Y:return 0xfff6d36c;
            default:return 0xffd1e7d7;
        }
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        if(!foreground||!displayConnected.getAsBoolean()||getWidth()<=getHeight())return;
        float w=getWidth(),h=getHeight();
        if(!paired){
            float r=Math.min(h*.065f,w*.035f);
            circle(canvas,w*.5f,r*1.2f,r,0xcc35453d,0xffcfe5d1);
            label(canvas,"PAIR",w*.5f,r*1.2f,r*1.65f,r*.55f,Color.WHITE);
            return;
        }
        float left=PadLayout.barLeft(w),top=PadLayout.barTop(h),bottom=PadLayout.barBottom(h);
        float width=(PadLayout.barRight(w)-left)/PadLayout.TABS, gap=Math.max(1f,h*.004f);
        for(int i=0;i<PadLayout.TABS;i++){
            boolean selected=i>0&&PadModes.Mode.values()[i-1]==mode;
            shape.set(left+i*width+gap,top,left+(i+1)*width-gap,bottom);
            paint.setStyle(Paint.Style.FILL);paint.setColor(selected?0xe52c8053:0xb51c2c25);
            canvas.drawRoundRect(shape,h*.021f,h*.021f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1f,h*.002f));paint.setColor(selected?0xffb1efc5:0x80b7dac5);
            canvas.drawRoundRect(shape,h*.021f,h*.021f,paint);
            label(canvas,i==0?"PAD":PadModes.Mode.values()[i-1].shortName,shape.centerX(),shape.centerY(),width*.80f,h*.035f,Color.WHITE);
        }
        if(!active())return;
        for(Slot s:slots){
            int accent=accent(s.code);
            circle(canvas,s.x,s.y,s.r,s.pointer<0?0x95101f1a:0xe234734e,accent);
            String caption=PadModes.label(mode,s.code),original=PadModes.original(s.code);
            if(s.code==LS||s.code==RS){
                paint.setColor(0x7096c3a6);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1f,s.r*.02f));
                canvas.drawCircle(s.x,s.y,s.r*.73f,paint);
                float tx=s.x+s.ax*s.r*.50f,ty=s.y-s.ay*s.r*.50f;
                circle(canvas,tx,ty,s.r*.34f,0xd548795e,0xffbcebc9);
                label(canvas,original,s.x,s.y-s.r*.73f,s.r*1.6f,s.r*.22f,0xffd2e4d7);
                label(canvas,caption,s.x,s.y+s.r*.75f,s.r*1.83f,s.r*.25f,Color.WHITE);
            }else if(caption.equals(original)){
                label(canvas,caption,s.x,s.y,s.r*1.62f,s.r*.58f,accent);
            }else{
                label(canvas,original,s.x,s.y-s.r*.32f,s.r*1.45f,s.r*.32f,accent);
                label(canvas,caption,s.x,s.y+s.r*.27f,s.r*1.72f,s.r*.44f,Color.WHITE);
            }
        }
    }
    private void circle(Canvas c,float x,float y,float r,int fill,int border){
        paint.setStyle(Paint.Style.FILL);paint.setColor(fill);c.drawCircle(x,y,r,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,r*.05f));paint.setColor(border);c.drawCircle(x,y,r,paint);
    }
    private void label(Canvas c,String text,float x,float y,float width,float size,int color){
        paint.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(Math.max(1f,size));
        float m=paint.measureText(text);
        if(m>width&&width>0)paint.setTextSize(paint.getTextSize()*width/m);
        float baseline=y-(paint.ascent()+paint.descent())*.5f;
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1f,paint.getTextSize()*.12f));paint.setColor(0xdd101b16);c.drawText(text,x,baseline,paint);
        paint.setStyle(Paint.Style.FILL);paint.setColor(color);c.drawText(text,x,baseline,paint);
    }
    private void choose(){
        if(embeddedStop!=null){
            clear();send();
            new AlertDialog.Builder(getContext()).setTitle("DBC14 touch controller")
              .setItems(new String[]{visible?"Hide controls":"Show controls","Sensitivity: "+Math.round(gain*100)+"%","Help: "+mode.title,"Exit game"},(d,i)->{
                if(i==0){visible=!visible;invalidate();}
                else if(i==1)new AlertDialog.Builder(getContext()).setTitle("Analog sensitivity")
                    .setItems(new String[]{"Precision 80%","Balanced 110%","Fast 150%"},(a,n)->{gain=new float[]{.8f,1.1f,1.5f}[n];}).show();
                else if(i==2)new AlertDialog.Builder(getContext()).setTitle(mode.title).setMessage(mode.help+"\n\nSelect the mode tab when play changes.").setPositiveButton("OK",null).show();
                else new AlertDialog.Builder(getContext()).setTitle("Exit game?").setMessage("Save your career in the game first. This closes the Direct runtime session.").setNegativeButton("Continue playing",null).setPositiveButton("Exit",(a,n)->{Runnable stop=embeddedStop;if(stop!=null)stop.run();}).show();
              }).show();
            return;
        }
        if(!paired){pair();return;}
        new AlertDialog.Builder(getContext()).setTitle("DBC14 touch controller")
          .setItems(new String[]{visible?"Hide controls":"Show controls","Pair new session","Sensitivity: "+Math.round(gain*100)+"%","Help: "+mode.title,"Disconnect"},(dialog,which)->{
            clear();send();
            if(which==0)visible=!visible;
            else if(which==1)pair();
            else if(which==2)new AlertDialog.Builder(getContext()).setTitle("Analog sensitivity")
              .setItems(new String[]{"Precision 80%","Balanced 110%","Fast 150%"},(d,i)->{gain=new float[]{.8f,1.1f,1.5f}[i];}).show();
            else if(which==3)new AlertDialog.Builder(getContext()).setTitle(mode.title).setMessage(mode.help+"\n\nTap a mode tab to change labels. Game state is not auto-detected.").setPositiveButton("OK",null).show();
            else {paired=false;key=null;mode=PadModes.Mode.MENU;}
            invalidate();
          }).show();
    }
    public void setLocalSession(int localPort,String token){
        if(localPort<1024||localPort>65535)throw new IllegalArgumentException("Invalid local port");
        byte[] newKey=PadPacket.token(token);clear();send();
        key=newKey;port=localPort;sequence=new java.security.SecureRandom().nextInt();paired=true;visible=true;mode=PadModes.Mode.MENU;send();invalidate();
    }
    public void endLocalSession(){clear();send();paired=false;key=null;embeddedStop=null;mode=PadModes.Mode.MENU;invalidate();}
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
                setLocalSession(p,code[1]);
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
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL){clear();send();invalidate();return true;}
        if(event.getPointerCount()==0)return false;
        int index=event.getActionIndex(),id=event.getPointerId(index);
        float x=event.getX(index),y=event.getY(index);
        if(action==MotionEvent.ACTION_DOWN||action==MotionEvent.ACTION_POINTER_DOWN){
            int tab=toolbarHit(x,y);
            if(tab>=0){
                // A toolbar tap must not interrupt an existing analog gesture.
                if(action==MotionEvent.ACTION_DOWN){if(tab==0)choose();else changeMode(PadModes.Mode.values()[tab-1]);}
                return true;
            }
            if(!active())return false;
            Slot hit=null;double closest=Double.MAX_VALUE;
            for(Slot s:slots){double dist=Math.hypot(x-s.x,y-s.y)/s.r;if(s.pointer<0&&dist<=PadLayout.HIT&&dist<closest){hit=s;closest=dist;}}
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

package com.termux.x11;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Activity-owned binding: private service, explicit user start/stop, no external terminal. */
final class DirectEmbeddedTest {
    private final MainActivity activity;
    private final FrameLayout frame;
    private boolean bound,delivered,play,dxvk;
    private int renderWidth,renderHeight;
    private Button stop;
    private TextView status;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable timeout=()->{if(bound&&!delivered)fail("Embedded display did not initialize. Check Android logcat.");};
    private final Messenger replies=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    DirectEmbeddedTest(MainActivity a,FrameLayout f){activity=a;frame=f;}
    boolean active(){return bound;}
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName n,IBinder b){
            if(!bound)return;
            try{Message m=Message.obtain(null,DirectEmbeddedService.START);m.replyTo=replies;Bundle options=new Bundle();options.putBoolean("play",play);options.putBoolean("dxvk",dxvk);options.putInt("width",renderWidth);options.putInt("height",renderHeight);m.setData(options);new Messenger(b).send(m);}
            catch(RemoteException e){fail("Embedded service disconnected");}
        }
        @Override public void onServiceDisconnected(ComponentName n){if(bound)fail("Embedded display stopped unexpectedly");}
        @Override public void onBindingDied(ComponentName n){if(bound)fail("Embedded display binding ended");}
        @Override public void onNullBinding(ComponentName n){if(bound)fail("Embedded display unavailable");}
    };
    private boolean receive(Message m){
        if(!bound)return true;
        String message=m.getData().getString(DirectEmbeddedService.KEY_TEXT,"");
        if(m.what!=DirectEmbeddedService.PAIR&&!message.isEmpty())com.dbc14.direct.DirectDiagnosticsActivity.record(activity,message);
        if(m.what==DirectEmbeddedService.READY){
            IBinder b=m.getData().getBinder(DirectEmbeddedService.KEY_BINDER);
            if(b==null)return true;
            if(!delivered){delivered=true;main.removeCallbacks(timeout);activity.connectToService(b);}
            if(status!=null)status.setText(message);
        }else if(m.what==DirectEmbeddedService.ERROR){fail(message);}
        else if(m.what==DirectEmbeddedService.PAIR){activity.directPair(m.getData().getInt("port"),m.getData().getString("token"));}
        else if(m.what==DirectEmbeddedService.PLAYING){
            // The startup panel is no longer needed. Do not cover RT/RB or the face buttons.
            // The PAD menu provides a confirmed Exit game action instead.
            if(stop!=null&&stop.getParent() instanceof View)((View)stop.getParent()).setVisibility(View.GONE);
        }
        else if(m.what==DirectEmbeddedService.FINISHED){stop();Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
        else if(m.what==DirectEmbeddedService.REPORT&&status!=null)status.setText(message);
        return true;
    }
    void start(){startInternal(false,720,false,false);}
    void play(){
        if(!com.dbc14.direct.DirectRuntimeAssets.available(activity)){Toast.makeText(activity,"Compiled native runtime not present in this test build.",Toast.LENGTH_LONG).show();return;}
        try{com.dbc14.direct.DirectGameFiles.current(activity);}catch(Exception e){Toast.makeText(activity,"Import your legal game ZIP first.",Toast.LENGTH_LONG).show();return;}
        boolean available;
        try(java.io.InputStream in=activity.getAssets().open("direct/graphics/x86/d3d9.dll")){available=true;}
        catch(java.io.IOException e){available=false;}
        final boolean haveDxvk=available;
        String[] modes=haveDxvk?new String[]{"Smooth · adaptive 540p (WineD3D)","Balanced · adaptive 720p (WineD3D)","HD · adaptive 1080p (WineD3D)","Stretch fallback · 720p (WineD3D)","Smooth · adaptive 540p (DXVK test)","Balanced · adaptive 720p (DXVK test)"}:
            new String[]{"Smooth · adaptive 540p","Balanced · adaptive 720p","HD · adaptive 1080p","Stretch fallback · 720p"};
        new android.app.AlertDialog.Builder(activity).setTitle("Direct Engine graphics")
            .setItems(modes,(d,i)->startInternal(true,new int[]{540,720,1080,720,540,720}[i],i==3,haveDxvk&&i>=4)).show();
    }
    private void startInternal(boolean game,int height,boolean stretch,boolean useDxvk){
        if(bound)return;
        if(activity.getLorieView().connected()||activity.service!=null){Toast.makeText(activity,"Close the external X11 session before the embedded test.",Toast.LENGTH_LONG).show();return;}
        play=game;dxvk=useDxvk;
        com.dbc14.direct.DirectDiagnosticsActivity.record(activity,game?"Starting game runtime":"Starting embedded display self-test");
        if(game){
            float ratio=stretch?16f/9f:Math.max(1.25f,Math.min(3f,(float)Math.max(frame.getWidth(),1)/Math.max(frame.getHeight(),1)));
            renderHeight=height;renderWidth=Math.round(height*ratio/8)*8;
            activity.prefs.fullscreen.put(true);activity.prefs.hideCutout.put(true);activity.prefs.showAdditionalKbd.put(false);
            activity.prefs.displayResolutionCustom.put(renderWidth+"x"+renderHeight);activity.prefs.displayResolutionMode.put("custom");activity.prefs.displayStretch.put(true);activity.prefs.adjustResolution.put(true);
        }
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,game?(Gravity.TOP|Gravity.RIGHT):(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL));
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xdd102820);
        status=new TextView(activity);status.setTextColor(0xffffffff);status.setText(game?"Starting game runtime...":"Starting private display test...");status.setMaxWidth((int)(250*activity.getResources().getDisplayMetrics().density));
        status.setPadding(12,6,12,6);panel.addView(status);
        stop=new Button(activity);stop.setText(game?"Cancel startup":"Stop embedded test");stop.setOnClickListener(v->stop());panel.addView(stop);frame.addView(panel,lp);
        // Ensure the panel is above the touch view; input mapping is not used in the synthetic test.
        panel.bringToFront();
        bound=activity.bindService(new Intent(activity,DirectEmbeddedService.class),connection,Context.BIND_AUTO_CREATE);
        if(!bound){frame.removeView(panel);stop=null;status=null;Toast.makeText(activity,"Cannot bind embedded display.",Toast.LENGTH_LONG).show();return;}
        main.postDelayed(timeout,game?600000:45000);
    }
    private void fail(String message){
        com.dbc14.direct.DirectDiagnosticsActivity.record(activity,message);
        stop();
        if(!activity.isFinishing()&&!activity.isDestroyed())new android.app.AlertDialog.Builder(activity)
            .setTitle("Direct Engine startup failed").setMessage(message)
            .setPositiveButton("Diagnostics",(d,i)->activity.startActivity(new Intent(activity,com.dbc14.direct.DirectDiagnosticsActivity.class)))
            .setNegativeButton("Close",null).show();
    }
    void stop(){
        main.removeCallbacks(timeout);
        boolean wasBound=bound;bound=false;delivered=false;
        if(stop!=null&&stop.getParent() instanceof View){frame.removeView((View)stop.getParent());}
        stop=null;status=null;
        if(wasBound){
            try{activity.unbindService(connection);}catch(IllegalArgumentException ignored){}
            activity.directUnpair();
            activity.disconnectService();
        }
    }
}

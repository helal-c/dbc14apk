package com.termux.x11;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;

/** Activity-owned binding: private service, explicit user start/stop, no external terminal. */
final class DirectEmbeddedTest {
    private final MainActivity activity;
    private final FrameLayout frame;
    private boolean bound,delivered;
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
            try{Message m=Message.obtain(null,DirectEmbeddedService.START);m.replyTo=replies;new Messenger(b).send(m);}
            catch(RemoteException e){fail("Embedded service disconnected");}
        }
        @Override public void onServiceDisconnected(ComponentName n){if(bound)fail("Embedded display stopped unexpectedly");}
        @Override public void onBindingDied(ComponentName n){if(bound)fail("Embedded display binding ended");}
        @Override public void onNullBinding(ComponentName n){if(bound)fail("Embedded display unavailable");}
    };
    private boolean receive(Message m){
        if(!bound)return true;
        String message=m.getData().getString(DirectEmbeddedService.KEY_TEXT,"");
        if(m.what==DirectEmbeddedService.READY){
            IBinder b=m.getData().getBinder(DirectEmbeddedService.KEY_BINDER);
            if(b==null)return true;
            if(!delivered){delivered=true;main.removeCallbacks(timeout);activity.connectToService(b);}
            if(status!=null)status.setText(message);
        }else if(m.what==DirectEmbeddedService.ERROR){fail(message);}
        else if(m.what==DirectEmbeddedService.REPORT&&status!=null)status.setText(message);
        return true;
    }
    void start(){
        if(bound)return;
        if(activity.getLorieView().connected()||activity.service!=null){Toast.makeText(activity,"Close the external X11 session before the embedded test.",Toast.LENGTH_LONG).show();return;}
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        LinearLayout panel=new LinearLayout(activity);panel.setOrientation(LinearLayout.VERTICAL);panel.setBackgroundColor(0xdd102820);
        status=new TextView(activity);status.setTextColor(0xffffffff);status.setText("Starting private display test...");
        status.setPadding(12,6,12,6);panel.addView(status);
        stop=new Button(activity);stop.setText("Stop embedded test");stop.setOnClickListener(v->stop());panel.addView(stop);frame.addView(panel,lp);
        // Ensure the panel is above the touch view; input mapping is not used in the synthetic test.
        panel.bringToFront();
        bound=activity.bindService(new Intent(activity,DirectEmbeddedService.class),connection,Context.BIND_AUTO_CREATE);
        if(!bound){frame.removeView(panel);stop=null;status=null;Toast.makeText(activity,"Cannot bind embedded display.",Toast.LENGTH_LONG).show();return;}
        main.postDelayed(timeout,45000);
    }
    private void fail(String message){stop();Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
    void stop(){
        main.removeCallbacks(timeout);
        boolean wasBound=bound;bound=false;delivered=false;
        if(stop!=null&&stop.getParent() instanceof View){frame.removeView((View)stop.getParent());}
        stop=null;status=null;
        if(wasBound){
            try{activity.unbindService(connection);}catch(IllegalArgumentException ignored){}
            activity.disconnectService();
        }
    }
}

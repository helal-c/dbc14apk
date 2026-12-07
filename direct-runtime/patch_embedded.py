#!/usr/bin/env python3
"""Private embedded X11 display smoke test. Uses the pinned independent X11 source."""
from pathlib import Path
import shutil
import argparse
BASE=Path(__file__).resolve().parent

def once(path,old,new):
    s=path.read_text(encoding="utf-8")
    if s.count(old)!=1:raise ValueError(f"Embedded anchor mismatch: {path}: {old[:100]}")
    path.write_text(s.replace(old,new),encoding="utf-8")

def patch(root):
    root=Path(root)
    java=root/"lorie/src/main/java/com/termux/x11"
    for name in ("DirectEmbeddedService.java","DirectX11Probe.java","DirectEmbeddedTest.java","DirectNativeGame.java"):
        shutil.copy2(BASE/"android/com/termux/x11"/name,java/name)
    cmd=java/"CmdEntryPoint.java"
    once(cmd,"    private boolean broadcastPending;",'''    private boolean broadcastPending;
    private static java.util.function.Consumer<IBinder> directEmbeddedReady;
    public static void startEmbedded(Context context,String[] args,java.util.function.Consumer<IBinder> ready) {
        if (directEmbeddedReady != null) throw new IllegalStateException("Embedded X11 already started");
        ctx = context.getApplicationContext();
        System.loadLibrary("Xlorie");
        directEmbeddedReady = ready;
        new CmdEntryPoint(args);
    }''')
    once(cmd,"    private void sendBroadcast() {",'''    private void sendBroadcast() {
        if (directEmbeddedReady != null) {
            handler.post(() -> directEmbeddedReady.accept(asBinder()));
            return;
        }''')
    once(cmd,'''        if (!connected())
            sendBroadcast(intent);''','''        if (!connected()) {
            if (directEmbeddedReady != null) sendBroadcast();
            else sendBroadcast(intent);
        }''')
    native=root/"lorie/src/main/cpp/lorie/cmdentrypoint.cpp"
    once(native,"    // Even in the case if it will fail for some reason everything will work fine",'''    // Embedded mode uses a private Android Binder service, not a TCP knock listener.
    if (getenv("DBC14_EMBEDDED_X11") && !strcmp(getenv("DBC14_EMBEDDED_X11"), "1")) {
        serverEnv->CallVoidMethod(thiz, sendBroadcastDelayed);
        return;
    }

    // Even in the case if it will fail for some reason everything will work fine''')
    once(native,".s_addr = INADDR_ANY } };",".s_addr = htonl(INADDR_LOOPBACK) } };")
    activity=java/"MainActivity.java"
    once(activity,"    FrameLayout frm;","    FrameLayout frm;\n    private DirectEmbeddedTest directEmbedded;\n    void directPair(int port,String token){if(dbc14Pad!=null){dbc14Pad.setLocalSession(port,token);dbc14Pad.setEmbeddedStop(()->directEmbedded.stop());}}\n    void directUnpair(){if(dbc14Pad!=null)dbc14Pad.endLocalSession();}")
    once(activity,"        frm = findViewById(R.id.frame);",'''        frm = findViewById(R.id.frame);
        directEmbedded = new DirectEmbeddedTest(this, frm);
        android.widget.Button embeddedTest = new android.widget.Button(this);
        embeddedTest.setText("Embedded display self-test");
        embeddedTest.setOnClickListener(v -> directEmbedded.start());
        ((android.widget.LinearLayout)findViewById(R.id.stub)).addView(embeddedTest);
        android.widget.Button directImport = new android.widget.Button(this);
        directImport.setText("Import legal game ZIP");
        directImport.setOnClickListener(v -> {if(!directEmbedded.active()&&!getLorieView().connected())startActivity(new Intent(this,com.dbc14.direct.DirectGameImportActivity.class));});
        ((android.widget.LinearLayout)findViewById(R.id.stub)).addView(directImport);
        android.widget.Button directPlay = new android.widget.Button(this);
        directPlay.setText(com.dbc14.direct.DirectRuntimeAssets.available(this)?"PLAY CRICKET":"PLAY (native runtime pending)");
        directPlay.setOnClickListener(v -> directEmbedded.play());
        ((android.widget.LinearLayout)findViewById(R.id.stub)).addView(directPlay);
        android.widget.Button directDiagnostics = new android.widget.Button(this);
        directDiagnostics.setText("Startup diagnostics");
        directDiagnostics.setOnClickListener(v -> {if(!directEmbedded.active()&&!getLorieView().connected())startActivity(new Intent(this,com.dbc14.direct.DirectDiagnosticsActivity.class));});
        ((android.widget.LinearLayout)findViewById(R.id.stub)).addView(directDiagnostics);''')
    once(activity,"    protected void onDestroy() {","    protected void onDestroy() {\n        if (directEmbedded != null) directEmbedded.stop();")
    once(activity,"            boolean sent = getLorieView().requestConnection();","            if (directEmbedded == null || !directEmbedded.active()) getLorieView().requestConnection();")
    manifest=root/"lorie/src/main/AndroidManifest.xml"
    once(manifest,'        <service android:name=".utils.KeyInterceptor"','''        <activity android:name="com.dbc14.direct.DirectDiagnosticsActivity" android:exported="false" android:screenOrientation="sensorLandscape" />
        <activity android:name="com.dbc14.direct.DirectGameImportActivity" android:exported="false" android:screenOrientation="sensorLandscape" />
        <service android:name=".DirectEmbeddedService" android:process=":direct_engine" android:exported="false" />
        <service android:name=".utils.KeyInterceptor"''')
    print("Embedded display service, private authenticated X11 probe and UI patched.")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("checkout",type=Path)
    patch(p.parse_args().checkout)

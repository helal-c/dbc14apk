#!/usr/bin/env python3
"""Patch the pinned Termux:X11 source with the in-app Direct controller."""
import argparse
from pathlib import Path
import shutil
import subprocess

PIN="cc507ac9659b74b48a8cb97363128f1fdb827bd1"
BASE=Path(__file__).resolve().parent

def patch(root):
    root=Path(root).resolve(strict=True)
    head=subprocess.check_output(["git","-C",str(root),"rev-parse","HEAD"],text=True).strip()
    if head!=PIN: raise ValueError("Unexpected Termux:X11 revision.")
    java=root/"lorie/src/main/java"
    activity=java/"com/termux/x11/MainActivity.java"
    s=activity.read_text(encoding="utf-8")
    changes=[
        ("    FrameLayout frm;","    FrameLayout frm;\n    private com.dbc14.direct.DirectPadView dbc14Pad;"),
        ("        frm = findViewById(R.id.frame);","        frm = findViewById(R.id.frame);\n        dbc14Pad = new com.dbc14.direct.DirectPadView(this, () -> getLorieView().connected());\n        frm.addView(dbc14Pad, new FrameLayout.LayoutParams(-1,-1));\n        frm.setMotionEventSplittingEnabled(true);"),
        ("        app.onActivityResumed(this);","        app.onActivityResumed(this);\n        if (dbc14Pad != null) dbc14Pad.resumePad();"),
        ("    public void onPause() {\n        if (redirected) {","    public void onPause() {\n        if (dbc14Pad != null) dbc14Pad.pausePad();\n        if (redirected) {"),
        ("    protected void onDestroy() {\n        handler.removeCallbacks","    protected void onDestroy() {\n        if (dbc14Pad != null) dbc14Pad.pausePad();\n        handler.removeCallbacks"),
        ("        this.isInPictureInPictureMode = isInPictureInPictureMode;","        this.isInPictureInPictureMode = isInPictureInPictureMode;\n        if (dbc14Pad != null) { if (isInPictureInPictureMode) dbc14Pad.pausePad(); else if (hasWindowFocus()) dbc14Pad.resumePad(); }"),
    ]
    for old,new in changes:
        if s.count(old)!=1: raise ValueError("Upstream anchor mismatch: "+old)
        s=s.replace(old,new)
    target=java/"com/dbc14/direct"
    target.mkdir(parents=True,exist_ok=True)
    for name in ("PadPacket.java","PadModes.java","PadLayout.java","DirectPadView.java"):
        shutil.copy2(BASE/"android/com/dbc14/direct"/name,target/name)
    activity.write_text(s,encoding="utf-8")
    print("Pinned X11 touch integration patched. No APK compiled.")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("termux_x11_checkout",type=Path)
    patch(p.parse_args().termux_x11_checkout)

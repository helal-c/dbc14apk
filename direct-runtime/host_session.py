#!/usr/bin/env python3
"""Developer session coordinator for the separately built DBC14 Direct Host.
Launches only its own local X server, with no TCP listener or root. Wine is
still supplied by trusted Termux packages; this is not a standalone APK.
"""
import argparse
from pathlib import Path
import os
import platform
import shutil
import subprocess
import sys
import time
from display_config import render_size,screen_from_xdpyinfo,dimensions

DISPLAY = ":14"
APP_ID = "com.dbc14.xtremexbd"
DEV_ID = APP_ID + ".dev"

def display_ready(xdpyinfo, env):
    try:
        result = subprocess.run([xdpyinfo], env=env, stdout=subprocess.DEVNULL,
                                stderr=subprocess.DEVNULL, timeout=3)
        return result.returncode == 0
    except subprocess.TimeoutExpired:
        return False

def x11_size(xinfo,env):
    result=subprocess.run([xinfo],env=env,text=True,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,timeout=5,check=True)
    return screen_from_xdpyinfo(result.stdout)

def set_prefs(exe,env,*values):
    result=subprocess.run([exe,*values],env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=20)
    if result.returncode or "Something went wrong" in result.stdout:
        raise RuntimeError("Display settings rejected: "+result.stdout[:500])

def wait_size(xinfo,env,expected=None,settle=3):
    deadline=time.monotonic()+20
    old=None; count=0
    while time.monotonic()<deadline:
        try:
            current=x11_size(xinfo,env)
            if current==old:count+=1
            else:old=current;count=1
            if count>=settle and (expected is None or current==expected):return current
        except (OSError,ValueError,subprocess.SubprocessError):count=0
        time.sleep(.6)
    raise RuntimeError("Android X11 display size did not settle"+(" to "+expected if expected else ""))

def launch(argv=None):
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("action",choices=("setup","run","probe"))
    p.add_argument("--game",required=True)
    p.add_argument("--emulator",choices=("auto","box64","fex"),default="auto")
    p.add_argument("--renderer",choices=("wined3d","dxvk"),default="wined3d")
    p.add_argument("--profile",choices=("smooth","balanced","hd"),default="balanced")
    p.add_argument("--touch",action="store_true")
    p.add_argument("--dev",action="store_true",help="Use the disposable CI test host")
    p.add_argument("--aspect-mode",choices=("adaptive","stretch"),default="adaptive")
    p.add_argument("--native-size",help="Optional known physical landscape dimensions; otherwise measure X11")
    p.add_argument("--debug",action="store_true")
    for flag in ("icd","dll","sha256","pad-dll","pad-sha256","probe-exe"):
        p.add_argument("--"+flag)
    args=p.parse_args(argv)
    if platform.machine().lower() not in ("arm64","aarch64") or not os.environ.get("PREFIX"):
        p.error("This developer runner requires ARM64 Termux.")
    x11=shutil.which("dbc14-x11")
    xinfo=shutil.which("xdpyinfo")
    pref=shutil.which("dbc14-x11-preference")
    if not x11 or not xinfo or not pref or not shutil.which("hangover-wine"):
        p.error("Install the matching Direct Host companion and trusted Hangover/X11 dependencies first.")
    env=os.environ.copy()
    env["DISPLAY"]=DISPLAY
    if display_ready(xinfo,env):
        p.error("Local display :14 is already active. Close the previous test session; no existing server will be stopped.")
    cmd=[sys.executable,str(Path(__file__).resolve().with_name("direct.py")),args.action,
         "--game",args.game,"--display",DISPLAY,"--emulator",args.emulator,"--renderer",args.renderer,"--profile",args.profile]
    if args.touch:cmd.append("--touch")
    if args.debug:cmd.append("--debug")
    for flag in ("icd","dll","sha256","pad-dll","pad-sha256","probe-exe"):
        val=getattr(args,flag.replace("-","_"))
        if val:cmd.extend(["--"+flag,val])
    server=None
    logdir=Path.home()/".local/share/dbc14-direct/host-logs"
    logdir.mkdir(parents=True,exist_ok=True)
    log=logdir/("x11-"+time.strftime("%Y%m%d-%H%M%S")+"-"+str(os.getpid())+".log")
    try:
        with log.open("wb") as output:
            server=subprocess.Popen([x11,DISPLAY,"-nolisten","tcp"],env=env,stdout=output,stderr=subprocess.STDOUT)
            deadline=time.monotonic()+30
            while not display_ready(xinfo,env):
                if server.poll() is not None or time.monotonic()>=deadline:
                    raise RuntimeError("Direct Host server not ready. See "+str(log))
                time.sleep(.3)
            # Explicit user-initiated foreground launch of our own package.
            component=(DEV_ID if args.dev else APP_ID)+"/com.termux.x11.MainActivity"
            start=subprocess.run(["/system/bin/am","start","-n",component],
                                 stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=15)
            if start.returncode or "Error:" in start.stdout:
                raise RuntimeError("Install/open the matching Direct Host APK: "+start.stdout.strip())
            # First use actual host dimensions, then lower the resolution with the
            # same aspect ratio. Fixed 16:9 stretch is an optional fallback.
            set_prefs(pref,env,"fullscreen:true","hideCutout:true","forceOrientation:landscape",
                      "showAdditionalKbd:false","adjustHeightForEK:false","displayResolutionMode:native")
            time.sleep(2)
            native=args.native_size or wait_size(xinfo,env,settle=4)
            dimensions(native)
            size=render_size(native,args.profile,args.aspect_mode)
            set_prefs(pref,env,"displayResolutionCustom:"+size,"displayResolutionMode:custom","displayStretch:true","adjustResolution:true")
            actual=wait_size(xinfo,env,expected=size,settle=3)
            cmd.extend(["--screen-size",actual])
            print("Direct Host ready:",native,"render:",actual,"mode:",args.aspect_mode,"log:",log,flush=True)
            if args.touch and args.action in ("run","probe"):
                print("Return to Termux for the pairing code, then open the Host and pair.",flush=True)
            return subprocess.run(cmd,env=env).returncode
    except (OSError,ValueError,RuntimeError,subprocess.SubprocessError) as e:
        print("Direct Host:",e,file=sys.stderr)
        return 2
    except KeyboardInterrupt:
        return 130
    finally:
        # Only terminate the X11 process we started. No pkill, no global force stop.
        if server is not None and server.poll() is None:
            server.terminate()
            try:server.wait(timeout=5)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()

if __name__=="__main__":
    sys.exit(launch())

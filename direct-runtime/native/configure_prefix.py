#!/usr/bin/env python3
"""Pin Termux build recipes to the Direct app's private prefix, not com.termux."""
import argparse
from pathlib import Path
import shutil
import subprocess

PIN = "03e9cd534fced86f571412e33e5865575db9566b"
IDS = {"com.dbc14.xtremexbd.dev", "com.dbc14.xtremexbd"}

def replace(path,old,new):
    s=path.read_text(encoding="utf-8")
    if s.count(old)!=1:raise ValueError(f"Unexpected pinned source anchor: {path}: {old[:80]}")
    path.write_text(s.replace(old,new),encoding="utf-8")

def configure(root,app_id):
    root=Path(root).resolve(strict=True)
    if app_id not in IDS:raise ValueError("Unexpected Direct package ID")
    if subprocess.check_output(["git","-C",str(root),"rev-parse","HEAD"],text=True).strip()!=PIN:
        raise ValueError("Unexpected Termux package recipe revision")
    replace(root/"scripts/properties.sh",'TERMUX_APP__PACKAGE_NAME="com.termux"','TERMUX_APP__PACKAGE_NAME="'+app_id+'"')
    recipe=root/"x11-packages/hangover-wine"
    shutil.copy2(Path(__file__).with_name("patch_wine_paths.py"),recipe/"direct_patch_paths.py")
    replace(recipe/"build.sh","termux_step_pre_configure() {","termux_step_pre_configure() {\n\tpython3 \"$TERMUX_PKG_BUILDER_DIR/direct_patch_paths.py\" \"$TERMUX_PKG_SRCDIR\" \"$TERMUX_PREFIX\"")
    # Do not fall into an interactive shell on a failed CI compile.
    replace(recipe/"build.sh",'make -j $TERMUX_PKG_MAKE_PROCESSES -k || bash','make -j "$TERMUX_PKG_MAKE_PROCESSES"')
    print("Configured native Bionic source build for",app_id)

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("checkout",type=Path);p.add_argument("--app-id",choices=sorted(IDS),default="com.dbc14.xtremexbd.dev")
    a=p.parse_args();configure(a.checkout,a.app_id)

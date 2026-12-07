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
    # Hosted Docker runners may deny FUSE mounts. Build with a private
    # physical NDK copy instead, preserving the upstream patch/install steps.
    toolchain=root/"scripts/build/toolchain/termux_setup_toolchain_30.sh"
    source=toolchain.read_text(encoding="utf-8")
    begin='\tif ! mountpoint -q "${TERMUX_STANDALONE_TOOLCHAIN}"; then\n'.replace(r'\$','$')
    marker='\n\tif [ -f "${TERMUX_STANDALONE_TOOLCHAIN}/.termux-standalone-toolchain" ]; then'.replace(r'\$','$')
    if source.count(begin)!=1 or source.count(marker)!=1:raise ValueError("Unexpected toolchain overlay anchors")
    a=source.index(begin);b=source.index(marker,a)
    source=source[:a]+'''	if [ ! -f "${TERMUX_STANDALONE_TOOLCHAIN}/.termux-standalone-toolchain" ]; then
		cp -a --reflink=auto "${NDK}/toolchains/llvm/prebuilt/linux-x86_64/." "${TERMUX_STANDALONE_TOOLCHAIN}/"
	fi
'''.replace(r'\$','$')+source[b:]
    toolchain.write_text(source,encoding="utf-8")

    # PulseAudio needs libsndfile, which needs the MPEG decoder. The standalone
    # mpg123 player needs PulseAudio and would put it ahead of its own dependency.
    mpg123 = root / "packages/libmpg123"
    replace(
        mpg123 / "build.sh",
        'TERMUX_PKG_BUILD_DEPENDS="pulseaudio"',
        'TERMUX_PKG_EXTRA_CONFIGURE_ARGS="--disable-components --enable-libmpg123"',
    )
    (mpg123 / "mpg123.subpackage.sh").unlink()

    # The OpenGL metapackage requires Mesa at runtime. Termux's source build
    # skips that package because its regular installations can fetch Mesa later.
    replace(root / "packages/opengl/build.sh", 'TERMUX_PKG_ANTI_BUILD_DEPENDS="mesa"\n', "")

    recipe=root/"x11-packages/hangover-wine"
    # This build uses the generic loader at both build time and runtime.
    replace(recipe / "build.sh", "sdl2, vulkan-loader, xorg-xrandr",
            "sdl2, mesa-vulkan-icd-freedreno, termux-licenses, vulkan-loader-generic, xorg-xrandr")
    replace(recipe / "build.sh",
            'TERMUX_PKG_BUILD_DEPENDS="libandroid-spawn-static, vulkan-loader-generic"\n'
            'TERMUX_PKG_ANTI_BUILD_DEPENDS="vulkan-loader"\n',
            'TERMUX_PKG_BUILD_DEPENDS="libandroid-spawn-static"\n')
    # Wine defaults to -g -O2 for guest PE builds. Keep the optimization
    # without shipping DWARF data for thousands of Windows DLLs in the APK.
    replace(recipe / "build.sh", 'TERMUX_PKG_EXTRA_CONFIGURE_ARGS="\n',
            'TERMUX_PKG_EXTRA_CONFIGURE_ARGS="\nCROSSCFLAGS=-O2\n')
    shutil.copy2(Path(__file__).with_name("patch_wine_paths.py"),recipe/"direct_patch_paths.py")
    replace(recipe/"build.sh","termux_step_pre_configure() {","termux_step_pre_configure() {\n\tpython3 \"$TERMUX_PKG_BUILDER_DIR/direct_patch_paths.py\" \"$TERMUX_PKG_SRCDIR\" \"$TERMUX_PREFIX\"")
    # Do not fall into an interactive shell on a failed CI compile.
    replace(recipe/"build.sh",'make -j $TERMUX_PKG_MAKE_PROCESSES -k || bash','make -j "$TERMUX_PKG_MAKE_PROCESSES"')
    print("Configured native Bionic source build for",app_id)

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("checkout",type=Path);p.add_argument("--app-id",choices=sorted(IDS),default="com.dbc14.xtremexbd.dev")
    a=p.parse_args();configure(a.checkout,a.app_id)

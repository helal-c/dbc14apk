#!/usr/bin/env python3
"""Wine path adaptation for APK-owned native ELF files.
Native code lives in PackageManager's read-only nativeLibraryDir; the app's
private prefix contains links and PE/data files. Resolve Wine's own location
from the compiled prefix, not the symlink-resolved /proc/self/exe or dladdr.
"""
import argparse
from pathlib import Path

def patch(root,prefix):
    if prefix not in ("/data/data/com.dbc14.xtremexbd.dev/files/usr","/data/data/com.dbc14.xtremexbd/files/usr"):
        raise ValueError("Unexpected compiled runtime prefix: "+prefix)
    wine=prefix+"/opt/hangover-wine/lib/wine/aarch64-unix"
    root=Path(root)
    def once(path,old,new):
        file=root/path;s=file.read_text(encoding="utf-8")
        if s.count(old)!=1:raise ValueError("Wine path patch mismatch: "+str(file))
        file.write_text(s.replace(old,new),encoding="utf-8")
    once("loader/main.c",'''    if ((handle = try_dlopen( get_self_exe() )) ||
        (handle = try_dlopen( argv[0] )))''',
         '    if ((handle = dlopen( "'+wine+'/ntdll.so", RTLD_NOW )) ||\n        (handle = try_dlopen( get_self_exe() )) ||\n        (handle = try_dlopen( argv[0] )))')
    once("dlls/ntdll/unix/loader.c",'''    Dl_info info;

    if (!dladdr( init_paths, &info ) || !(ntdll_dir = realpath_dirname( info.dli_fname )))
        fatal_error( "cannot get path to ntdll.so\\n" );''',
         '    /* Direct APK: preserve the compiled prefix despite APK native-file symlinks. */\n    ntdll_dir = strdup( "'+wine+'" );\n    if (!ntdll_dir) fatal_error( "cannot allocate native runtime path\\n" );')
    print("Direct Wine path anchors applied")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("source",type=Path);p.add_argument("prefix")
    a=p.parse_args();patch(a.source,a.prefix)

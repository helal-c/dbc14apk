#!/usr/bin/env python3
"""Package only keyboard data from the runner's installed Debian xkb-data."""
import argparse
from pathlib import Path
import zipfile
import hashlib
import json

REQUIRED=("rules/evdev","symbols/us","keycodes/evdev","types/complete","compat/complete")
def pack(source,dest):
    source=Path(source).resolve(strict=True);dest=Path(dest)
    dest.parent.mkdir(parents=True,exist_ok=True)
    names=set();total=0
    with zipfile.ZipFile(dest,"w",zipfile.ZIP_DEFLATED,compresslevel=6) as z:
        for f in sorted(source.rglob("*")):
            if not f.is_file():continue
            target=f.resolve(strict=True)
            if not target.is_relative_to(source):raise ValueError("XKB symlink escapes data root: "+str(f))
            name=f.relative_to(source).as_posix()
            if ".." in name or "\\" in name:raise ValueError("Unsafe XKB name")
            data=target.read_bytes();total+=len(data)
            if total>64*1024*1024 or len(names)>=5000:raise ValueError("XKB data too large")
            if name in names:raise ValueError("Duplicate XKB entry")
            names.add(name);info=zipfile.ZipInfo(name,(1980,1,1,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,data)
    if not set(REQUIRED)<=names:raise ValueError("Incomplete keyboard data")
    print(json.dumps({"files":len(names),"bytes":total,"sha256":hashlib.sha256(dest.read_bytes()).hexdigest()}))
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("source",type=Path);p.add_argument("dest",type=Path)
    a=p.parse_args();pack(a.source,a.dest)

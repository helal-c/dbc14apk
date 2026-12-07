"""Aspect-aware render dimensions and safe, isolated DBC14 INI synchronization."""
import math
import os
from pathlib import Path
import re
import tempfile

HEIGHTS={"smooth":540,"balanced":720,"hd":1080}
def dimensions(value):
    m=re.fullmatch(r"([0-9]{3,4})x([0-9]{3,4})",value)
    if not m: raise ValueError("Expected WIDTHxHEIGHT")
    w,h=map(int,m.groups())
    if not (320<=h<=4320 and h<=w<=8640 and 1.0<=w/h<=3.0):
        raise ValueError("Unsupported landscape display dimensions")
    return w,h

def render_size(native,profile,mode="adaptive"):
    w,h=dimensions(native)
    if mode not in ("adaptive","stretch"):raise ValueError("Unknown aspect mode")
    ratio=w/h if mode=="adaptive" else 16/9
    rh=min(h,HEIGHTS[profile])
    rw=max(8,int(round(rh*ratio/8))*8)
    if rw>3840:
        rh=int(3840/ratio);rw=3840
    return str(rw)+"x"+str(rh)

def screen_from_xdpyinfo(text):
    m=re.search(r"dimensions:\s*(\d+x\d+)\s+pixels",text)
    if not m:raise ValueError("X11 did not report display dimensions")
    dimensions(m.group(1))
    return m.group(1)

def update_ini(text,size):
    w,h=dimensions(size)
    for key,val in (("width",w),("height",h),("borderless",1)):
        pattern=re.compile(r"(?im)^([ \t]*"+key+r"[ \t]*=[ \t]*)[^;\r\n]*")
        if pattern.search(text):
            text=pattern.sub(lambda m:m.group(1)+str(val),text)
        else:
            text+=("" if not text or text.endswith("\n") else "\n")+key+"="+str(val)+"\n"
    return text

def sync_game_ini(prefix,size):
    prefix=Path(prefix).resolve(strict=True)
    users=prefix/"drive_c/users"
    if not users.is_dir():return "No private Wine user folder; set in-game resolution manually."
    existing=set(); possible=set()
    for user in users.iterdir():
        if user.name.lower() in ("public","default","default user","all users") or not user.is_dir():continue
        for doc in ("Documents","My Documents"):
            folder=user/doc
            if not folder.is_dir():continue
            path=(folder/"My Games/Don Bradman Cricket 14/config.ini").resolve()
            if not path.is_relative_to(prefix):continue
            possible.add(path)
            if path.is_file():existing.add(path)
    choices=existing or possible
    if len(choices)!=1:return "No unique private game config; set in-game resolution to "+size+"."
    path=choices.pop()
    if path.exists() and (not path.is_file() or path.stat().st_size>131072):
        raise ValueError("Unexpected graphics INI size or type")
    # Do not create new Wine user folder links or change shared Android files.
    path.parent.mkdir(parents=True,exist_ok=True)
    previous=path.read_bytes() if path.is_file() else None
    if previous is not None:
        try: text=previous.decode("utf-8-sig")
        except UnicodeError:return "Unsupported graphics INI encoding; change resolution in-game."
    else:
        text="; DBC14 Direct display defaults\ncharacters=1\nvsync=0\ncrowd=0\nshadows=0\nao=0\nantialiasing=0\n"
    updated=update_ini(text,size)
    if previous is not None and updated==text:return "Graphics INI already matches "+size
    if previous is not None:
        backup=path.with_name("config.ini.direct-display.bak")
        try:
            with backup.open("xb") as f:f.write(previous)
        except FileExistsError:pass
    fd,tmp=tempfile.mkstemp(prefix=".dbc14-display-",dir=path.parent)
    try:
        with os.fdopen(fd,"w",encoding="utf-8",newline="") as f:f.write(updated)
        os.replace(tmp,path)
    finally:
        if os.path.exists(tmp):os.unlink(tmp)
    return "Private graphics INI synchronized: "+size

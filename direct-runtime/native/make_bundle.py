#!/usr/bin/env python3
"""Make an APK runtime payload from locally cross-built Debian packages.
No maintainer scripts, no downloaded prebuilt Termux binary mixing, no
untrusted URLs. Native ELF files are installed by Android PackageManager,
not executed from writable data. Dependency, ABI and path errors fail closed.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import posixpath
import re
import shutil
import struct
import subprocess
import tarfile
import tempfile
import zipfile

PIN="03e9cd534fced86f571412e33e5865575db9566b"
IDS={"com.dbc14.xtremexbd","com.dbc14.xtremexbd.dev"}
# The Hangover package pulls in Wine and all three translator subpackages.
ROOTS=("hangover",)
PRELOADER = "opt/hangover-wine/lib/wine/aarch64-unix/wine-preloader"
MAX_FILE=512*1024*1024
MAX_TOTAL=2*1024*1024*1024
MAX_FILES=40000

def hashfile(path):
    with Path(path).open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()

def control(deb):
    text=subprocess.check_output(["dpkg-deb","-f",str(deb)],text=True)
    fields={};key=None
    for line in text.splitlines():
        if line.startswith((" ","\t")) and key:fields[key]+=" "+line.strip()
        elif ":" in line:key,val=line.split(":",1);fields[key]=val.strip()
    if fields.get("Architecture") not in ("aarch64","all"):raise ValueError("Unexpected architecture: "+str(deb))
    return fields

def dep_groups(value):
    for group in filter(None,(x.strip() for x in value.split(","))):
        choices=[]
        for item in group.split("|"):
            m=re.fullmatch(r"\s*([a-z0-9][a-z0-9+.-]*)(?::(?:any|native|aarch64))?(?:\s*\((<<|<=|=|>=|>>)\s*([^()]+)\))?\s*",item)
            if not m:raise ValueError("Unrecognized dependency: "+item)
            choices.append(m.groups())
        yield choices

def version_ok(version,op,want):
    return not op or bool(version and subprocess.run(["dpkg","--compare-versions",version,op,want],check=False).returncode==0)

def closure(debs,roots=ROOTS):
    byname={};provided={}
    for deb in sorted(Path(debs).glob("*.deb")):
        m=control(deb);name=m["Package"]
        if name in byname:raise ValueError("Multiple locally built versions: "+name)
        byname[name]=(deb,m)
        for alternatives in dep_groups(m.get("Provides","")):
            for alias,op,ver in alternatives:provided.setdefault(alias,[]).append((name,ver if op=="=" else None))
    selected={}
    def add(name):
        if name in selected:return
        if name not in byname:raise ValueError("Required locally built package missing: "+name)
        deb,m=byname[name];selected[name]=(deb,m)
        for group in dep_groups(",".join([m.get("Pre-Depends",""),m.get("Depends","")])):
            winner=None
            for dep,op,want in group:
                if dep in byname and version_ok(byname[dep][1]["Version"],op,want):winner=dep;break
                candidates=[n for n,v in provided.get(dep,[]) if version_ok(v,op,want)]
                if len(candidates)==1:winner=candidates[0];break
            if winner is None:raise ValueError(name+": unsatisfied dependency "+str(group))
            add(winner)
    for name in roots:add(name)
    return selected

def clean_path(name):
    if not name or "\\" in name or "\0" in name or name.startswith("/"):raise ValueError("Unsafe relative path: "+name)
    parts=PurePosixPath(name).parts
    if not parts or any(p in ("",".","..") for p in parts):raise ValueError("Unsafe path: "+name)
    if len(name.encode("utf-8"))>500:raise ValueError("Path too long")
    return "/".join(parts)

def root_relative(name,prefix):
    # dpkg archives normally use ./data/data/<package>/files/usr/...
    name=name.removeprefix("./").lstrip("/")
    if name in ("",".") or prefix.startswith(name.rstrip("/")+"/"):return None
    if name==prefix:return None
    if not name.startswith(prefix+"/"):raise ValueError("Package data outside Direct prefix: "+name)
    return clean_path(name[len(prefix)+1:])

def link_target(rel,target,prefix,hard=False):
    if "\\" in target or "\0" in target:raise ValueError("Invalid link")
    if hard or target.startswith("/"):
        result=root_relative(target,prefix)
        if result is None:raise ValueError("Link to prefix root")
    else:
        result=posixpath.normpath(posixpath.join(posixpath.dirname(rel),target))
        result=clean_path(result)
    return result

def elf_info(path, *, allow_static_preloader=False):
    with path.open("rb") as f:
        h=f.read(64)
        if not h.startswith(b"\x7fELF"):return None
        if len(h)!=64 or h[4:6]!=b"\x02\x01":raise ValueError("Not ARM64 little-endian ELF: "+str(path))
        kind,machine=struct.unpack_from("<HH",h,16)
        static_preloader = kind == 2 and allow_static_preloader
        if machine != 183 or (kind != 3 and not static_preloader):
            raise ValueError("Not a supported ARM64 ELF: "+str(path))
        entry_address = struct.unpack_from("<Q", h, 24)[0]
        phoff=struct.unpack_from("<Q",h,32)[0]
        ents,n=struct.unpack_from("<HH",h,54)
        if ents!=56 or not 1<=n<=1024 or phoff+ents*n>path.stat().st_size:raise ValueError("Malformed ELF headers")
        aligns=[];interp=None
        has_dynamic_header = False
        has_executable_entry = False
        for i in range(n):
            f.seek(phoff+i*ents)
            ptype,flags,offset,vaddr,paddr,filesz,memsz,align=struct.unpack("<IIQQQQQQ",f.read(56))
            if ptype==1:
                if filesz>memsz or offset+filesz>path.stat().st_size or align<4096:raise ValueError("Invalid ELF segment")
                aligns.append(align)
                if flags & 1 and vaddr <= entry_address < vaddr + filesz:
                    has_executable_entry = True
            if ptype == 2:
                has_dynamic_header = True
            if ptype==3:
                if not 1<=filesz<=256:raise ValueError("Invalid ELF interpreter")
                f.seek(offset);interp=f.read(filesz).rstrip(b"\0").decode("ascii")
                if interp not in ("/system/bin/linker64","/apex/com.android.runtime/bin/linker64"):raise ValueError("Not Android Bionic ELF: "+interp)
        if not aligns:raise ValueError("No loadable ELF segments")
        info = {"pie":interp is not None,"min_page_alignment":min(aligns)}
        if static_preloader:
            if interp is not None or has_dynamic_header or not has_executable_entry:
                raise ValueError("Wine preloader is not a static executable")
            info["static_executable"] = True
        return info

def ignored(rel):
    # The libllvm package installs these optional aliases to LLVM developer
    # commands, whose files are in packages the game runtime does not use.
    if rel in {"bin/dlltool", "bin/dwp", "bin/readtapi", "bin/windres"}:
        return True
    return rel.startswith(("include/","share/man/","share/info/","lib/pkgconfig/","share/pkgconfig/","lib/cmake/")) or rel.endswith((".a",".la",".o",".pc"))

def extract(selected,prefix,stage):
    files={};links={};total=0
    for name,(deb,meta) in selected.items():
        with subprocess.Popen(["dpkg-deb","--fsys-tarfile",str(deb)],stdout=subprocess.PIPE) as proc:
            with tarfile.open(fileobj=proc.stdout,mode="r|") as tar:
                for e in tar:
                    rel=root_relative(e.name,prefix)
                    if rel is None:
                        if not e.isdir():raise ValueError("Unexpected prefix ancestor")
                        continue
                    if e.isdir() or ignored(rel):continue
                    if rel in links or rel in files:raise ValueError("Duplicate package path: "+rel)
                    if len(files)+len(links)>=MAX_FILES:raise ValueError("Runtime has too many entries")
                    if e.issym() or e.islnk():
                        links[rel]={"target":link_target(rel,e.linkname,prefix,e.islnk()),"hard":e.islnk()}
                        continue
                    if not e.isfile() or e.size>MAX_FILE or total+e.size>MAX_TOTAL:raise ValueError("Unexpected package file: "+rel)
                    dest=stage/rel;dest.parent.mkdir(parents=True,exist_ok=True)
                    with tar.extractfile(e) as src,dest.open("xb") as out:shutil.copyfileobj(src,out,1024*1024)
                    total+=e.size;files[rel]=dest
            if proc.wait()!=0:raise ValueError("Cannot read package "+name)
    # Reject link ancestors and cycles. Directory links are intentionally not
    # followed by the packer; Java installs links only after all regular files.
    directories=set()
    for rel in (*files,*links):
        directories.update(str(p) for p in PurePosixPath(rel).parents if str(p)!=".")
    for rel in links:
        if rel in directories:raise ValueError("Link used as parent directory: "+rel)
    def resolve(rel,seen):
        if rel in seen:raise ValueError("Cyclic link: "+rel)
        if rel in files or rel in directories:return rel
        if rel not in links:raise ValueError("Missing in-prefix link target: "+rel)
        return resolve(links[rel]["target"],seen|{rel})
    for rel,entry in links.items():
        target=resolve(entry["target"],{rel})
        if entry["hard"] and target not in files:raise ValueError("Invalid hard link: "+rel)
        entry["target"]=target
    return files,links

def build(debs,app_id,out):
    if app_id not in IDS:raise ValueError("Invalid app ID")
    prefix="data/data/"+app_id+"/files/usr"
    selected=closure(debs)
    out=Path(out);out.mkdir(parents=True,exist_ok=False)
    assets=out/"assets/direct";assets.mkdir(parents=True)
    native=out/"jniLibs/arm64-v8a";native.mkdir(parents=True)
    entries=[];seen_native=set();min_align=1<<30
    with tempfile.TemporaryDirectory(prefix="dbc14-stage-") as tmp:
        files,links=extract(selected,prefix,Path(tmp))
        with zipfile.ZipFile(assets/"runtime-data.zip","w",zipfile.ZIP_DEFLATED,compresslevel=4) as z:
            for rel,f in sorted(files.items()):
                info=elf_info(f, allow_static_preloader=rel == PRELOADER)
                entry={"path":rel,"size":f.stat().st_size,"sha256":hashfile(f)}
                if info:
                    name="libdbc14_"+hashlib.sha256(rel.encode()).hexdigest()[:24]+".so"
                    if name in seen_native:raise ValueError("Native path collision")
                    seen_native.add(name);shutil.copyfile(f,native/name)
                    entry.update(kind="native",name=name,**info);min_align=min(min_align,info["min_page_alignment"])
                else:
                    z.write(f,rel);entry["kind"]="data"
                entries.append(entry)
        entries.extend({"path":rel,"kind":"link","target":link["target"]} for rel,link in sorted(links.items()))
    names={e["path"]:e for e in entries}
    for required in ("opt/hangover-wine/bin/wine","opt/hangover-wine/bin/wineserver",
                     PRELOADER,"lib/libvulkan_freedreno.so",
                     "opt/hangover-wine/lib/wine/aarch64-unix/ntdll.so",
                     "opt/hangover-wine/lib/wine/aarch64-windows/wowbox64.dll",
                     "opt/hangover-wine/lib/wine/aarch64-windows/libwow64fex.dll",
                     "opt/hangover-wine/lib/wine/aarch64-windows/libarm64ecfex.dll"):
        if required not in names:raise ValueError("Runtime file missing: "+required)
    packages=[{"name":name,"version":meta["Version"],"sha256":hashfile(deb)} for name,(deb,meta) in sorted(selected.items())]
    manifest={"schema":1,"app_id":app_id,"prefix":"/"+prefix,"recipe_commit":PIN,"packages":packages,
              "entries":entries,"native_count":len(seen_native),"minimum_elf_page_alignment":min_align}
    (assets/"runtime-manifest.json").write_text(json.dumps(manifest,separators=(",",":")),encoding="utf-8")
    print(json.dumps({"packages":len(packages),"files":len(entries),"native":len(seen_native),"minimum_elf_alignment":min_align,
                      "runtime_bytes":sum(e.get("size",0) for e in entries)},indent=2))

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("debs",type=Path);p.add_argument("out",type=Path);p.add_argument("--app-id",choices=sorted(IDS),default="com.dbc14.xtremexbd.dev")
    a=p.parse_args();build(a.debs,a.app_id,a.out)

"""Verify the entire optional DXVK artifact before integrating it into an APK."""
import argparse
import hashlib
from pathlib import Path
import struct

PIN="e4fd5e9e8d335e8a2c0814829207cbd421f7e40e"
REQUIRED={"x86/d3d9.dll","x86/direct-d3d9-probe.exe","x64/d3d9.dll","x64/direct-d3d9-probe.exe"}
EXTRAS={"DXVK-LICENSE.txt","DXVK-UPSTREAM.txt","DXVK-compatibility.patch","SHA256SUMS.txt","x86/exports.txt","x64/exports.txt"}

def pe_header(p):
    with p.open("rb") as f:
        if f.read(2)!=b"MZ":raise ValueError("Not a PE file: "+str(p))
        f.seek(60);offset=struct.unpack("<I",f.read(4))[0]
        if not 64<=offset<=min(p.stat().st_size-26,16*1024*1024):raise ValueError("Invalid PE offset")
        f.seek(offset);h=f.read(26)
    if h[:4]!=b"PE\0\0":raise ValueError("Invalid PE signature")
    machine=struct.unpack_from("<H",h,4)[0]
    flags=struct.unpack_from("<H",h,22)[0]
    magic=struct.unpack_from("<H",h,24)[0]
    return machine,flags,magic

def verify(root):
    root=Path(root).resolve(strict=True)
    actual=set()
    for f in root.rglob("*"):
        if f.is_symlink():raise ValueError("Unexpected artifact symlink: "+str(f))
        if f.is_file():actual.add(f.relative_to(root).as_posix())
    if not REQUIRED|EXTRAS<=actual or actual-(REQUIRED|EXTRAS):raise ValueError("Missing/unexpected artifact files: "+str(actual))
    if (root/"DXVK-UPSTREAM.txt").read_text().strip()!=PIN:raise ValueError("Wrong graphics revision")
    checks={}
    for line in (root/"SHA256SUMS.txt").read_text().splitlines():
        digest,name=line.split(None,1);name=name.lstrip("*").strip()
        if name not in REQUIRED or name in checks or len(digest)!=64:raise ValueError("Invalid graphics hash manifest")
        checks[name]=digest
    if set(checks)!=REQUIRED:raise ValueError("Incomplete graphics artifact")
    for name,digest in checks.items():
        f=root/name
        if not 0<f.stat().st_size<=64*1024*1024:raise ValueError("Unexpected graphics file size")
        with f.open("rb") as source:
            if hashlib.file_digest(source,"sha256").hexdigest()!=digest:raise ValueError("Checksum mismatch: "+name)
        machine,flags,magic=pe_header(f)
        expected=(0x14c,0x10b) if name.startswith("x86/") else (0x8664,0x20b)
        if (machine,magic)!=expected or not flags&2 or bool(flags&0x2000)!=name.endswith(".dll"):
            raise ValueError("Unexpected PE architecture/type: "+name)
    print("Verified four DXVK/probe binaries, two guest ABIs, source pin and SHA-256")

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("artifact",type=Path)
    verify(p.parse_args().artifact)

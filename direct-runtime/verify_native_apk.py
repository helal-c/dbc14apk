"""Ensure APK contains exactly the compiled native bytes and signed payload manifest."""
import hashlib,json,sys,zipfile
from pathlib import Path
with zipfile.ZipFile(sys.argv[1]) as z:
    manifest=json.loads(z.read("assets/direct/runtime-manifest.json"))
    files=0
    for e in manifest["entries"]:
        if e["kind"]!="native":continue
        path="lib/arm64-v8a/"+e["name"]
        with z.open(path) as f: actual=hashlib.file_digest(f,"sha256").hexdigest()
        if actual!=e["sha256"] or z.getinfo(path).file_size!=e["size"]:
            raise ValueError("Native bytes changed during APK build: "+path)
        files+=1
    if files!=manifest["native_count"]:raise ValueError("Native file count mismatch")
    assert "assets/direct/runtime-data.zip" in z.namelist()
    assert "assets/direct/input/x86/xinput1_3.dll" in z.namelist()
    assert "assets/direct/input/x64/xinput1_3.dll" in z.namelist()
    graphics_prefix="assets/direct/graphics/"
    graphics=set(n for n in z.namelist() if n.startswith(graphics_prefix) and not n.endswith("/"))
    if graphics:
        expected={"x86/d3d9.dll","x86/direct-d3d9-probe.exe","x64/d3d9.dll","x64/direct-d3d9-probe.exe"}
        checks={}
        for line in z.read(graphics_prefix+"SHA256SUMS.txt").decode("ascii").splitlines():
            h,path=line.split(None,1)
            path=path.strip().lstrip("*")
            if path in checks:raise ValueError("Duplicate graphics hash")
            checks[path]=h
        if set(checks)!=expected:raise ValueError("Incomplete graphics checksum manifest")
        for path,digest in checks.items():
            with z.open(graphics_prefix+path) as f:
                if hashlib.file_digest(f,"sha256").hexdigest()!=digest:raise ValueError("Modified graphics asset: "+path)
        print("Verified four optional DXVK/probe binaries")
    else:
        print("No DXVK assets packaged; WineD3D-only integration test")
    print("Verified",files,"APK-packaged native files")

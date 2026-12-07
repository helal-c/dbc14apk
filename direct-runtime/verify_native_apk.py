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
    print("Verified",files,"APK-packaged native files")

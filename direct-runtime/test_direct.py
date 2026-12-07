import csv
import hashlib
import os
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
import direct
import benchmark

def fake_pe(path, arch="x86", dll=False):
    m, magic = (0x14c, 0x10b) if arch=="x86" else (0x8664,0x20b)
    h=bytearray(64);h[:2]=b"MZ";struct.pack_into("<I",h,60,64)
    path.write_bytes(h+b"PE\0\0"+struct.pack("<HHIIIHH",m,1,0,0,0,2,0x2002 if dll else 2)+struct.pack("<H",magic))
    return path

class RuntimeTests(unittest.TestCase):
    def test_pe_arch_and_type(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t)/"app.exe"
            for arch in ("x86","x64"):
                self.assertEqual(direct.pe_arch(fake_pe(p,arch)),arch)
                with self.assertRaises(direct.RuntimeError_):
                    direct.pe_arch(fake_pe(p,arch,True))
            p.write_bytes(b"MZ")
            with self.assertRaises(direct.RuntimeError_): direct.pe_arch(p)

    def test_game_validation(self):
        with tempfile.TemporaryDirectory() as t:
            p=Path(t)
            fake_pe(p/"cricket14.exe")
            with self.assertRaises(direct.RuntimeError_): direct.game_info(p)
            (p/"data-0.blobset.pc").write_bytes(b"sample")
            self.assertEqual(direct.game_info(p)[2],"x86")

    def test_backend_and_prefix_isolation(self):
        self.assertEqual(direct.backend_env("x86","box64")["HODLL"],"wowbox64.dll")
        self.assertEqual(direct.backend_env("x86","fex")["HODLL"],"libwow64fex.dll")
        with self.assertRaises(direct.RuntimeError_): direct.backend_env("x64","box64")
        self.assertNotEqual(direct.prefix_for("x86","box64","dxvk"),direct.prefix_for("x86","box64","wined3d"))

    def test_local_display(self):
        self.assertEqual(direct.local_display(":1"),":1")
        for s in ("192.168.1.1:0",":1;touch /tmp/x",""):
            with self.assertRaises(direct.RuntimeError_): direct.local_display(s)

    def test_dxvk_checksum_arch_and_install(self):
        with tempfile.TemporaryDirectory() as t:
            root=Path(t)/"prefix"
            (root/"drive_c/windows/syswow64").mkdir(parents=True)
            source=fake_pe(Path(t)/"d3d9.dll",dll=True)
            with self.assertRaises(direct.RuntimeError_): direct.install_dxvk(root,"x86",source,"0"*64)
            direct.install_dxvk(root,"x86",source,direct.sha256(source))
            direct.verify_dxvk(root,"x86")
            target=direct.dll_target(root,"x86")
            target.write_bytes(b"tampered")
            with self.assertRaises(direct.RuntimeError_): direct.verify_dxvk(root,"x86")

    def test_benchmark(self):
        m=benchmark.compare([20]*300,[16]*375)
        self.assertAlmostEqual(m["fps_change_percent"],25)
        self.assertTrue(m["duration_match"])
        self.assertAlmostEqual(m["direct"]["one_percent_low_fps"],62.5)
        with tempfile.TemporaryDirectory() as t:
            p=Path(t)/"f.csv";p.write_text("frame_ms\nNaN\n")
            with self.assertRaises(ValueError):benchmark.read_frames(p)

if __name__=="__main__": unittest.main()

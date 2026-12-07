import struct
import tempfile
import unittest
from pathlib import Path
from make_bundle import clean_path,root_relative,link_target,dep_groups,elf_info
class BundleTests(unittest.TestCase):
    def test_paths(self):
        prefix="data/data/com.dbc14.xtremexbd.dev/files/usr"
        self.assertEqual(root_relative("./"+prefix+"/lib/libfoo.so",prefix),"lib/libfoo.so")
        self.assertEqual(link_target("lib/libfoo.so.1","libfoo.so",prefix),"lib/libfoo.so")
        self.assertEqual(link_target("bin/wine","../opt/hangover-wine/bin/wine",prefix),"opt/hangover-wine/bin/wine")
        for x in ("../etc/passwd","/tmp/x","a/../../x","a\\b"):
            with self.assertRaises(ValueError):clean_path(x)
        with self.assertRaises(ValueError):root_relative("./data/data/com.termux/files/usr/bin/wine",prefix)
        with self.assertRaises(ValueError):link_target("bin/wine","../../outside",prefix)
    def test_dependencies(self):
        self.assertEqual(list(dep_groups("libc++ (>= 1.2), foo | bar")),[ [("libc++",">=","1.2")],[("foo",None,None),("bar",None,None)] ])
    def test_elf(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"file";p.write_bytes(b"MZ");self.assertIsNone(elf_info(p))
            h=bytearray(64);h[:6]=b"\x7fELF\x02\x01";struct.pack_into("<HH",h,16,3,183);struct.pack_into("<Q",h,32,64);struct.pack_into("<HH",h,54,56,1)
            ph=struct.pack("<IIQQQQQQ",1,5,0,0,0,120,120,16384)
            p.write_bytes(h+ph);self.assertEqual(elf_info(p),{"pie":False,"min_page_alignment":16384})
            struct.pack_into("<H",h,18,62);p.write_bytes(h+ph)
            with self.assertRaises(ValueError):elf_info(p)
            struct.pack_into("<HHQ",h,16,2,183,64);p.write_bytes(h+ph)
            with self.assertRaises(ValueError):elf_info(p)
            self.assertEqual(elf_info(p,allow_static_preloader=True),
                             {"pie":False,"min_page_alignment":16384,"static_executable":True})
            struct.pack_into("<Q",h,24,120);p.write_bytes(h+ph)
            with self.assertRaises(ValueError):elf_info(p,allow_static_preloader=True)
if __name__=="__main__":unittest.main()

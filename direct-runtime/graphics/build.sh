#!/usr/bin/env bash
# Source-built DXVK D3D9 only; do not bundle proprietary game data.
set -euo pipefail
base="$(cd "$(dirname "$0")" && pwd)"
out="$(realpath -m "$1")"
mkdir -p "$out"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git init "$tmp/dxvk"
git -C "$tmp/dxvk" fetch --depth 1 https://github.com/doitsujin/dxvk.git e4fd5e9e8d335e8a2c0814829207cbd421f7e40e
git -C "$tmp/dxvk" checkout FETCH_HEAD
test "$(git -C "$tmp/dxvk" rev-parse HEAD)" = e4fd5e9e8d335e8a2c0814829207cbd421f7e40e
# GCC 13+ no longer supplies fixed-width integer declarations transitively.
# Apply the small, reviewable compatibility patch to this pinned upstream revision.
python3 - "$tmp/dxvk/src/util/util_bit.h" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1]);s=p.read_text();anchor='#include <cstring>'
assert s.count(anchor)==1 and '#include <cstdint>' not in s
p.write_text(s.replace(anchor,'#include <cstdint>\n'+anchor))
PY
git -C "$tmp/dxvk" diff > "$out/DXVK-compatibility.patch"
# Use the POSIX MinGW thread implementation required by DXVK.
for pair in "32:x86:i686-w64-mingw32" "64:x64:x86_64-w64-mingw32"; do
  IFS=: read -r bits arch cc <<< "$pair"
  sed -e "s/$cc-gcc'/$cc-gcc-posix'/" -e "s/$cc-g++'/$cc-g++-posix'/" "$tmp/dxvk/build-win$bits.txt" > "$tmp/cross$bits.txt"
  meson setup "$tmp/build$bits" "$tmp/dxvk" --cross-file "$tmp/cross$bits.txt" --buildtype release --strip \
    -Denable_tests=false -Denable_dxgi=false -Denable_d3d10=false -Denable_d3d11=false -Denable_d3d9=true \
    --prefix "$tmp/install$bits" --bindir . --libdir .
  ninja -C "$tmp/build$bits" -j 4 install
  mkdir -p "$out/$arch"
  install -m644 "$tmp/install$bits/d3d9.dll" "$out/$arch/d3d9.dll"
  "$cc-gcc-posix" -std=c11 -O2 -Wall -Wextra "$base/d3d9_probe.c" -o "$out/$arch/direct-d3d9-probe.exe" -luser32
  "$cc-objdump" -p "$out/$arch/d3d9.dll" | grep -E 'Direct3DCreate9$'
done
cp "$tmp/dxvk/LICENSE" "$out/DXVK-LICENSE.txt"
git -C "$tmp/dxvk" rev-parse HEAD > "$out/DXVK-UPSTREAM.txt"
(cd "$out" && sha256sum x86/*.dll x86/*.exe x64/*.dll x64/*.exe > SHA256SUMS.txt)

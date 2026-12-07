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
# Preserve the release version in DXVK logs even in a shallow exact-commit clone.
git -C "$tmp/dxvk" tag -f v1.10.3 e4fd5e9e8d335e8a2c0814829207cbd421f7e40e
test "$(git -C "$tmp/dxvk" rev-parse HEAD)" = e4fd5e9e8d335e8a2c0814829207cbd421f7e40e
# GCC 13+ does not expose fixed-width integer declarations through unrelated
# standard headers. DXVK 1.10.3 assumes these declarations in several TUs.
# Add one explicit, C++-only forced include across the pinned source build.
python3 - "$tmp/dxvk/meson.build" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])
s=p.read_text()
anchor="add_project_arguments(cpp.get_supported_arguments(compiler_args), language: 'cpp')"
assert s.count(anchor)==1
s=s.replace(anchor,anchor+"\nadd_project_arguments('-include', 'cstdint', language: 'cpp')")
version="command: ['git', 'describe', '--dirty=+']"
assert s.count(version)==1
p.write_text(s.replace(version,"command: ['git', 'describe', '--tags', '--dirty=+']"))
PY
# Recent MinGW headers provide the real D3DDEVINFO_RESOURCEMANAGER type.
# Remove the historical DXVK dummy only after both toolchains confirm it.
count=0
for cc in i686-w64-mingw32 x86_64-w64-mingw32; do
  if printf '#include <d3d9.h>\nD3DDEVINFO_RESOURCEMANAGER direct_probe;\n' |
      "$cc-g++-posix" -x c++ -std=c++17 -fsyntax-only - >/dev/null 2>&1; then
    count=$((count+1))
  fi
done
if [ "$count" = 2 ]; then
  python3 - "$tmp/dxvk/src/d3d9/d3d9_include.h" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1]);s=p.read_text()
old="""typedef struct _D3DDEVINFO_RESOURCEMANAGER
{
  char dummy;
} D3DDEVINFO_RESOURCEMANAGER, * LPD3DDEVINFO_RESOURCEMANAGER;"""
assert s.count(old)==1
p.write_text(s.replace(old,"// D3DDEVINFO_RESOURCEMANAGER is supplied by the detected MinGW SDK."))
PY
elif [ "$count" != 0 ]; then
  echo 'Mixed MinGW D3D9 SDK declarations; do not silently compile incompatible architectures.'
  exit 1
fi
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
  "$cc-objdump" -p "$out/$arch/d3d9.dll" > "$out/$arch/exports.txt"
  grep -E 'Direct3DCreate9$' "$out/$arch/exports.txt"
done
cp "$tmp/dxvk/LICENSE" "$out/DXVK-LICENSE.txt"
git -C "$tmp/dxvk" rev-parse HEAD > "$out/DXVK-UPSTREAM.txt"
(cd "$out" && sha256sum x86/*.dll x86/*.exe x64/*.dll x64/*.exe > SHA256SUMS.txt)

#!/usr/bin/env bash
# Git Bash / MSYS2 on Windows x64, LLVM-MinGW and JDK 25.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
work=$(cd "${1:?pass the build directory containing install/ and ffmpeg-8.1.2/}" && pwd)
export PATH="$work/llvm-mingw-20261215-ucrt-x86_64/bin:$PATH"
bundle="$here/../build/decoder-bundle"
prefix="$work/install"
jdk=$(cygpath -u "${JAVA_HOME:?JDK 25 is required}")
mkdir -p "$bundle"
clang -std=c17 -O2 -Wall -Wextra -Werror -shared -s -Wl,--no-insert-timestamp \
  -I"$jdk/include" -I"$jdk/include/win32" -I"$prefix/include" \
  "$here/decoder.c" -L"$prefix/lib" -lavformat-skywars2 -lavcodec-skywars2 \
  -lswscale-skywars2 -lswresample-skywars2 -lavutil-skywars2 -o "$bundle/skywars2_media.dll"
cp "$prefix"/bin/*-skywars2-*.dll "$work/ffmpeg-8.1.2/COPYING.LGPLv2.1" "$bundle/"
for notice in COPYING PATENTS; do
  cp "$work/ucrt64/share/licenses/dav1d/$notice" "$bundle/dav1d-$notice.txt"
done
cat > "$bundle/NOTICE.txt" <<'NOTICE'
SkyWars2 Media Client uses FFmpeg 8.1.2 under LGPL 2.1 or later
(https://ffmpeg.org/releases/ffmpeg-8.1.2.tar.xz), dynamically linked.
AV1 support uses dav1d 1.5.5. See ../dav1d for notices.
Matching build recipes and JNI adapter are in META-INF/skywars2/decoder-source.
To substitute a compatible FFmpeg, rebuild the bundle and JAR as described there.
NOTICE

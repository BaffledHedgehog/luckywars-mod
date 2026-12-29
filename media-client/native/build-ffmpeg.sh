#!/usr/bin/env bash
# Run in a Windows Git Bash/MSYS2 shell with the toolchain documented in FFMPEG.md.
set -euo pipefail

work=$(cd "${1:?pass the directory containing ffmpeg-8.1.2 and the toolchain}" && pwd)
cd "$work"
export PATH="$work/llvm-mingw-20261215-ucrt-x86_64/bin:$work/nasm-2.16.03:$work/usr/bin:$work/ucrt64/bin:$PATH"
mkdir -p tmp movie
export TMPDIR="$work/tmp" TMP="$work/tmp" TEMP="$work/tmp"
prefix=$(cygpath -m "$work/install")

test "$(cat ffmpeg-8.1.2/RELEASE)" = 8.1.2
test "$(pkg-config --modversion dav1d)" = 1.5.5
test -f ucrt64/lib/libdav1d.a
if test -f ucrt64/lib/libdav1d.dll.a; then
    echo "Use a build-only dav1d prefix without the import library (see FFMPEG.md)." >&2
    exit 1
fi
cd movie
../ffmpeg-8.1.2/configure \
  --prefix="$prefix" --build-suffix=-skywars2 \
  --target-os=mingw32 --arch=x86_64 --cc=clang --cxx=clang++ --ld=clang \
  --ar=llvm-ar --nm=llvm-nm --ranlib=llvm-ranlib --strip=llvm-strip \
  --windres=llvm-windres --x86asmexe=nasm \
  --enable-shared --disable-static --disable-programs --disable-doc --disable-debug \
  --disable-avdevice --disable-avfilter --disable-network --disable-autodetect \
  --disable-everything --enable-protocol=file --enable-demuxer=mov \
  --enable-libdav1d --enable-decoder=libdav1d,h264,hevc,mpeg4,mjpeg,vp9,aac,mp3,mp3float,opus,alac,pcm_s16le,pcm_s16be,pcm_s24le,pcm_s24be,pcm_s32le,pcm_s32be,pcm_u8,pcm_f32le,pcm_f32be,pcm_f64le,pcm_f64be \
  --enable-parser=av1,h264,hevc,mpeg4video,mjpeg,vp9,aac,mpegaudio,opus \
  --enable-swscale --enable-swresample --enable-w32threads --disable-pthreads --disable-os2threads \
  --extra-cflags="-ffunction-sections -fdata-sections" --extra-ldflags="-Wl,--gc-sections -Wl,--no-insert-timestamp"

grep -qx '#define CONFIG_LIBDAV1D_DECODER 1' config_components.h
grep -qx '#define CONFIG_MOV_DEMUXER 1' config_components.h
grep -qx '#define CONFIG_FILE_PROTOCOL 1' config_components.h
grep -qx '#define CONFIG_NETWORK 0' config.h
grep -qx '#define HAVE_X86ASM 1' config.h
if grep -E '^#define CONFIG_[A-Z0-9_]+_(ENCODER|MUXER) 1$' config_components.h; then
    echo 'Unexpected output codec or muxer' >&2
    exit 1
fi
make -j"$(nproc)" install
for lib in avcodec avformat avutil swscale swresample; do
    test -s "$prefix/lib/lib$lib-skywars2.dll.a"
    dll=("$prefix/bin/$lib-skywars2-"*.dll)
    test "${#dll[@]}" -eq 1 && test -s "${dll[0]}"
    llvm-objdump -p "${dll[0]}" | grep 'DLL Name:'
done

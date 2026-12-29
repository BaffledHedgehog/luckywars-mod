# Windows x86-64 phone decoder

The client uses five shared FFmpeg libraries with the `-skywars2` suffix.
The build keeps the MOV/MP4 demuxer, local file input, decoding, scaling
and resampling. The FFmpeg configuration reports LGPL 2.1 or later.
There are no FFmpeg command-line programs, network protocols, video
filters, encoders or muxers in this build. The AV1 decoder uses dav1d
linked into avcodec. The JNI library still links FFmpeg dynamically.

## Reproduce the build

Use Git Bash for Windows and a new working directory on a drive with
space for the toolchain. Use a short path without spaces. Keep these
build-only files outside the repository and the game profile.

1. Extract the [FFmpeg 8.1.2 source](https://ffmpeg.org/releases/ffmpeg-8.1.2.tar.xz)
   as `ffmpeg-8.1.2/`. The SHA-256 is
   `464beb5e7bf0c311e68b45ae2f04e9cc2af88851abb4082231742a74d97b524c`.
   The signed release uses fingerprint
   `FCF986EA15E6E293A5644F10B4322F04D67658D8`.
2. Extract [LLVM-MinGW UCRT](https://github.com/mstorsjo/llvm-mingw/releases/download/20261215/llvm-mingw-20261215-ucrt-x86_64.zip)
   and [NASM](https://www.nasm.us/pub/nasm/releasebuilds/2.16.03/win64/nasm-2.16.03-win64.zip)
   into the same directory, retaining the release folder names.
3. Extract the packages below from the [MSYS2 distribution](https://repo.msys2.org/)
   into this directory, preserving the `usr/` and `ucrt64/` paths. Omit
   `ucrt64/lib/libdav1d.dll.a` when extracting so the linker uses
   `ucrt64/lib/libdav1d.a`. Leave any system-wide installation alone.
4. From the repository root run
   `bash media-client/native/build-ffmpeg.sh /e/your-work-directory`.
   The resulting headers, import libraries and runtime DLLs are under
   `install/include`, `install/lib` and `install/bin` respectively.
   The script prints the DLL imports. Confirm that non-system imports
   resolve to the private FFmpeg DLLs and there is no dav1d DLL dependency.
5. Set `JAVA_HOME` to JDK 25. Run
   `bash media-client/native/build-bridge.sh /e/your-work-directory`.
   This compiles the JNI adapter and stages the six DLLs and notices.
6. In PowerShell, run `.\gradlew.bat -p media-client build`. To link a
   modified FFmpeg build, repeat steps 4–6 with your compatible source.
   The build regenerates the resource manifest from the staged DLLs.

| Input | SHA-256 |
|---|---|
| llvm-mingw-20261215-ucrt-x86_64.zip | `3a8a99a53ba23f48e8f9c41214e3170a97aeb1b0b7d9dd2eb4e2c514669a2797` |
| nasm-2.16.03-win64.zip | `3ee4782247bcb874378d02f7eab4e294a84d3d15f3f6ee2de2f47a46aa7226e6` |
| msys/x86_64/make-4.4.1-3-x86_64.pkg.tar.zst | `af0bdba17f06fe037f0194069adaa31a8fe45f1a11381501896aea1fae37bd5d` |
| mingw/ucrt64/mingw-w64-ucrt-x86_64-pkgconf-1~3.0.11-3-any.pkg.tar.zst | `746cf62924771fb14891f44c94610f0ab1f373f0419fd02fb0036467d9a73137` |
| mingw/ucrt64/mingw-w64-ucrt-x86_64-dav1d-1.5.5-1-any.pkg.tar.zst | `9c52b6d0beb6f1b82107be11d7f98be5b8132b00c787949eba59d5cddc415b84` |

Keep FFmpeg's `COPYING.LGPLv2.1` and dav1d's `COPYING` and `PATENTS`
from `ucrt64/share/licenses/dav1d` with the release. Preserve the source
tarball and this build recipe alongside the release evidence.

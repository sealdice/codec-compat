#!/usr/bin/env bash
# Build the Android libraries in an isolated directory. Only archives cross the KLIB boundary.
set -euo pipefail
export LC_ALL=C
export PATH="$1:$PATH"
export SOURCE_DATE_EPOCH=0
src="$(cd "$(dirname "$0")" && pwd)"
out="$2"
jobs="$3"
cc=aarch64-linux-android21-clang
mkdir -p "$out"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"

mkdir ffmpeg
tar -xJf "$4" --strip-components=1 -C ffmpeg
tar -xzf "$5" --strip-components=1 "$6/silk/interface" "$6/silk/src"
(
    cd ffmpeg
    ./configure --arch=aarch64 --target-os=android --enable-cross-compile \
        --cc="$cc" --cxx=aarch64-linux-android21-clang++ --ar=llvm-ar \
        --ranlib="llvm-ar s" --strip=llvm-strip --nm=llvm-nm \
        --enable-static --enable-pic --disable-shared --disable-symver --enable-small \
        --disable-programs --disable-doc --disable-debug --disable-autodetect \
        --disable-avdevice --disable-avfilter --disable-swscale --disable-postproc \
        --disable-network --disable-protocols --disable-everything --enable-pthreads \
        --disable-runtime-cpudetect --disable-dotprod --disable-i8mm \
        --enable-demuxer=aac,aiff,amr,flac,mp3,ogg,wav,mov,matroska,flv,asf,ape,ac3,eac3,caf \
        --enable-parser=aac,aac_latm,ac3,flac,mpegaudio,opus,vorbis \
        --enable-decoder=aac,aac_latm,alac,ape,ac3,eac3,amrnb,amrwb,flac,mp1float,mp2float,mp3float,opus,vorbis,wmav1,wmav2 \
        --enable-decoder=pcm_alaw,pcm_mulaw,pcm_s8,pcm_u8,pcm_s16le,pcm_s16be,pcm_s24le,pcm_s24be,pcm_s32le,pcm_s32be,pcm_f32le,pcm_f32be,pcm_f64le,pcm_f64be,adpcm_ima_wav,adpcm_ms \
        --extra-cflags="-ffunction-sections -fdata-sections"
    make -s -j"$jobs"
)
# The fixed-point SILK SDK expects wrapping arithmetic. Do not compile its 32-bit ARM assembly.
"$cc" -c -O2 -fPIC -fwrapv -fno-strict-aliasing -ffunction-sections -fdata-sections \
    -Isilk/interface -Isilk/src silk/src/*.c
llvm-ar rcsD libsealdice_silk.a ./*.o
cp "$src"/sealdice_audio.{c,h} .
"$cc" -std=c11 -O2 -fPIC -Wall -Wextra -Werror -c -Iffmpeg -Isilk/interface sealdice_audio.c
# Kotlin/Native can reorder static archives. A single indexed archive also lets
# the linker discard unreferenced objects, including the SILK decoder.
llvm-ar -M <<'MRI'
CREATE libsealdice_audio.a
ADDMOD sealdice_audio.o
ADDLIB libsealdice_silk.a
ADDLIB ffmpeg/libavformat/libavformat.a
ADDLIB ffmpeg/libavcodec/libavcodec.a
ADDLIB ffmpeg/libswresample/libswresample.a
ADDLIB ffmpeg/libavutil/libavutil.a
SAVE
END
MRI
cp libsealdice_audio.a "$out"

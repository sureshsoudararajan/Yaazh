#!/usr/bin/env bash
set -euo pipefail

# Reproducible LGPL-2.1+ audio-only FFmpeg cross-compilation script for Android.
# Usage: ./scripts/build_ffmpeg_android.sh [ffmpeg_version]

FFMPEG_VERSION="${1:-7.1.1}"
DEFAULT_FFMPEG_7_1_1_SHA256="733984395e0dbbe5c046abda2dc49a5544e7e0e1e2366bba849222ae9e3a03b1"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
THIRD_PARTY_DIR="${ROOT_DIR}/third_party/ffmpeg"
SRC_DIR="${FFMPEG_SRC_DIR:-${THIRD_PARTY_DIR}/src/ffmpeg-${FFMPEG_VERSION}}"
OUT_DIR="${ROOT_DIR}/core/audio/src/main/ffmpeg"

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/home/ubuntu/android-sdk}}"
NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK:-$(ls -d "${ANDROID_SDK}/ndk/"* | sort -V | tail -n 1)}}"
HOST_OS="linux-x86_64"
TOOLCHAIN="${NDK_DIR}/toolchains/llvm/prebuilt/${HOST_OS}"
API_LEVEL=26

MAKE_BIN="${NDK_DIR}/prebuilt/${HOST_OS}/bin/make"
if [ ! -x "${MAKE_BIN}" ]; then
    MAKE_BIN="$(command -v make)"
fi

verify_sha256() {
    local FILE_PATH="$1"
    local EXPECTED_HASH="$2"
    local ACTUAL_HASH=""
    if command -v sha256sum >/dev/null 2>&1; then
        ACTUAL_HASH="$(sha256sum "${FILE_PATH}" | awk '{print $1}')"
    elif command -v shasum >/dev/null 2>&1; then
        ACTUAL_HASH="$(shasum -a 256 "${FILE_PATH}" | awk '{print $1}')"
    else
        echo "ERROR: Neither sha256sum nor shasum is installed to verify ${FILE_PATH}." >&2
        exit 1
    fi
    if [ "${ACTUAL_HASH}" != "${EXPECTED_HASH}" ]; then
        echo "ERROR: SHA-256 mismatch for ${FILE_PATH}: expected ${EXPECTED_HASH}, got ${ACTUAL_HASH}" >&2
        rm -f "${FILE_PATH}"
        exit 1
    fi
}

mkdir -p "${THIRD_PARTY_DIR}/src" "${OUT_DIR}"

if [ -n "${FFMPEG_SRC_DIR:-}" ]; then
    if [ ! -x "${SRC_DIR}/configure" ]; then
        echo "ERROR: FFMPEG_SRC_DIR='${FFMPEG_SRC_DIR}' does not contain configure." >&2
        exit 1
    fi
    echo "Using pre-provided FFmpeg source at ${SRC_DIR}"
elif [ ! -d "${SRC_DIR}" ]; then
    EXPECTED_SHA256="${FFMPEG_SHA256:-}"
    if [ -z "${EXPECTED_SHA256}" ] && [ "${FFMPEG_VERSION}" = "7.1.1" ]; then
        EXPECTED_SHA256="${DEFAULT_FFMPEG_7_1_1_SHA256}"
    fi
    if [ -z "${EXPECTED_SHA256}" ]; then
        echo "ERROR: FFMPEG_SHA256 must be set when downloading non-default FFmpeg ${FFMPEG_VERSION} (or set FFMPEG_SRC_DIR)." >&2
        exit 1
    fi
    TARBALL="${THIRD_PARTY_DIR}/src/ffmpeg-${FFMPEG_VERSION}.tar.xz"
    if [ ! -f "${TARBALL}" ]; then
        echo "Downloading FFmpeg ${FFMPEG_VERSION}..."
        curl -fsSL "https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz" -o "${TARBALL}"
    fi
    verify_sha256 "${TARBALL}" "${EXPECTED_SHA256}"
    tar -xf "${TARBALL}" -C "${THIRD_PARTY_DIR}/src"
fi

COMMON_FLAGS=(
    --disable-everything
    --disable-programs
    --disable-doc
    --disable-htmlpages
    --disable-manpages
    --disable-podpages
    --disable-txtpages
    --disable-avdevice
    --disable-avfilter
    --disable-swscale
    --disable-postproc
    --disable-network
    --disable-symver
    --disable-static
    --enable-shared
    --enable-pic
    --enable-optimizations
    --enable-avcodec
    --enable-avformat
    --enable-avutil
    --enable-swresample
    --enable-protocol=file
    --enable-demuxer=mp3,aac,mov,wav,flac,ogg,asf,aiff,amr,ape,wv,tta,ac3,eac3,dts,dsf,iff,matroska,caf
    --enable-parser=mpegaudio,aac,aac_latm,flac,opus,vorbis,ac3,dca
    --enable-decoder=mp3,mp3float,aac,aac_latm,flac,vorbis,opus,alac,amrnb,amrwb,wmav1,wmav2,wmapro,wmalossless,ape,wavpack,tta,ac3,eac3,dca,dsd_lsbf,dsd_msbf,dsd_lsbf_planar,dsd_msbf_planar,pcm_u8,pcm_s16le,pcm_s16be,pcm_s24le,pcm_s24be,pcm_s32le,pcm_s32be,pcm_f32le,pcm_f32be,pcm_f64le,pcm_f64be,pcm_alaw,pcm_mulaw
)

build_abi() {
    local ABI="$1"
    local ARCH="$2"
    local CPU="$3"
    local TARGET_TRIPLE="$4"
    local EXTRA_FLAGS="${5:-}"

    local PREFIX="${OUT_DIR}/${ABI}"
    local BUILD_DIR="${THIRD_PARTY_DIR}/build/${ABI}"
    rm -rf "${BUILD_DIR}"
    mkdir -p "${BUILD_DIR}" "${PREFIX}"

    local CC="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${API_LEVEL}-clang"
    local CXX="${TOOLCHAIN}/bin/${TARGET_TRIPLE}${API_LEVEL}-clang++"
    local AR="${TOOLCHAIN}/bin/llvm-ar"
    local NM="${TOOLCHAIN}/bin/llvm-nm"
    local RANLIB="${TOOLCHAIN}/bin/llvm-ranlib"
    local STRIP="${TOOLCHAIN}/bin/llvm-strip"

    echo "=== Building FFmpeg ${FFMPEG_VERSION} for ${ABI} ==="
    pushd "${BUILD_DIR}" >/dev/null
    "${SRC_DIR}/configure" \
        --prefix="${PREFIX}" \
        --target-os=android \
        --arch="${ARCH}" \
        --cpu="${CPU}" \
        --enable-cross-compile \
        --cc="${CC}" \
        --cxx="${CXX}" \
        --host-cc="${TOOLCHAIN}/bin/clang" \
        --ar="${AR}" \
        --nm="${NM}" \
        --ranlib="${RANLIB}" \
        --strip="${STRIP}" \
        --sysroot="${TOOLCHAIN}/sysroot" \
        --extra-cflags="-O3 -fPIC -DANDROID -ffile-prefix-map=${ROOT_DIR}=. -ffile-prefix-map=${SRC_DIR}=ffmpeg-src -ffile-prefix-map=${BUILD_DIR}=ffmpeg-build" \
        --extra-ldflags="-Wl,-z,max-page-size=16384" \
        ${EXTRA_FLAGS} \
        "${COMMON_FLAGS[@]}"

    "${MAKE_BIN}" -j"$(nproc)"
    "${MAKE_BIN}" install
    mkdir -p "${ROOT_DIR}/core/audio/src/main/jniLibs/${ABI}"
    cp -f "${PREFIX}/lib/"*.so "${ROOT_DIR}/core/audio/src/main/jniLibs/${ABI}/"
    popd >/dev/null
}

# Enable NEON SIMD on ARM ABIs; disable x86 inline/yasm so emulator builds avoid PIC textrels.
build_abi "arm64-v8a" "aarch64" "armv8-a" "aarch64-linux-android" "--enable-neon"
build_abi "armeabi-v7a" "arm" "armv7-a" "armv7a-linux-androideabi" "--enable-neon --enable-thumb"
build_abi "x86_64" "x86_64" "x86-64" "x86_64-linux-android" "--disable-x86asm"
build_abi "x86" "x86" "i686" "i686-linux-android" "--disable-x86asm --disable-asm"

echo "FFmpeg build complete at ${OUT_DIR}"

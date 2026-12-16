#!/usr/bin/env bash
# Compile llama-server (bagian dari llama.cpp) untuk satu varian CPU Android.
#
# Dipanggil oleh workflow "Build llama-server (Android)":
#   bash ci/build-llama-server.sh <varian>
#
# Varian (satu biner statis per varian, tanpa library tambahan):
#   arm64-base     semua HP ARM 64-bit
#   arm64-dotprod  CPU dengan dotprod + fp16 (Cortex-A55/A75 ke atas)
#   arm64-i8mm     CPU dengan i8mm (Cortex-A510/A710/X2 ke atas)
#   arm32-neon     HP ARM 32-bit dengan NEON
# Aplikasi memilih varian dari /proc/cpuinfo; varian yang lebih tinggi hanya dipakai bila SEMUA inti CPU
# mendukungnya, karena instruksi yang tidak didukung membuat program mati (SIGILL).
#
# Variabel lingkungan:
#   LLAMA_CPP_TAG      wajib; tag rilis llama.cpp berbentuk b<angka>, contoh b13357
#   NDK_VERSION        versi NDK; bawaan sama dengan yang dipakai CI rilis llama.cpp
#   ANDROID_API_LEVEL  API minimum biner; bawaan 24 (Android 7)
#
# Hasil: berkas llama-server-<varian> di direktori kerja.
# Bila gagal, baris error penting dicetak sebagai anotasi GitHub, karena log mentah tidak bisa dibaca tanpa login.

set -euo pipefail

VARIANT="${1:-}"
LLAMA_CPP_TAG="${LLAMA_CPP_TAG:-}"
NDK_VERSION="${NDK_VERSION:-29.0.14206865}"
API_LEVEL="${ANDROID_API_LEVEL:-24}"

case "$VARIANT" in
  arm64-base)    ABI=arm64-v8a;   EXTRA=() ;;
  arm64-dotprod) ABI=arm64-v8a;   EXTRA=(-DGGML_CPU_ARM_ARCH=armv8.2-a+dotprod+fp16) ;;
  arm64-i8mm)    ABI=arm64-v8a;   EXTRA=(-DGGML_CPU_ARM_ARCH=armv8.6-a+i8mm+dotprod+fp16) ;;
  # _FILE_OFFSET_BITS=64: tanpa ini off_t hanya 32-bit di ARM 32-bit dan model di atas 2 GB gagal dimuat.
  arm32-neon)    ABI=armeabi-v7a; EXTRA=(-DANDROID_ARM_NEON=ON -DCMAKE_C_FLAGS=-D_FILE_OFFSET_BITS=64 -DCMAKE_CXX_FLAGS=-D_FILE_OFFSET_BITS=64) ;;
  *)
    echo "::error::Varian tidak dikenal: '$VARIANT' (pilihan: arm64-base, arm64-dotprod, arm64-i8mm, arm32-neon)"
    exit 2
    ;;
esac

if ! [[ "$LLAMA_CPP_TAG" =~ ^b[0-9]+$ ]]; then
  echo "::error::LLAMA_CPP_TAG harus berbentuk b<angka>, contoh b13357 (diterima: '$LLAMA_CPP_TAG')"
  exit 2
fi

WORK="$PWD"
LOG="$WORK/build-$VARIANT.log"
: > "$LOG"

# Perintah yang keluarannya perlu muncul di log dan di ringkasan error.
run() { "$@" 2>&1 | tee -a "$LOG"; }

on_exit() {
  local rc=$?
  [ "$rc" -eq 0 ] && return 0
  sleep 1
  local summary
  summary="$(grep -n -m 14 -E ': error|error:|undefined reference|CMake Error|fatal error' "$LOG" 2>/dev/null | cut -c1-260 | head -c 3500 || true)"
  if [ -z "$summary" ]; then
    summary="$(tail -n 8 "$LOG" 2>/dev/null | cut -c1-260 | head -c 3500 || true)"
  fi
  summary="${summary//'%'/'%25'}"
  summary="${summary//$'\r'/'%0D'}"
  summary="${summary//$'\n'/'%0A'}"
  echo "::error title=Gagal build ($VARIANT, kode $rc)::${summary:-tidak ada keluaran di log}"
}
trap on_exit EXIT

# --- NDK --------------------------------------------------------------------------------------------------
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
NDK="$SDK_ROOT/ndk/$NDK_VERSION"
if [ ! -d "$NDK" ]; then
  echo "Memasang NDK $NDK_VERSION ..."
  SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
  if [ -x "$SDKMANAGER" ]; then
    yes | "$SDKMANAGER" --licenses >/dev/null 2>&1 || true
    run "$SDKMANAGER" "ndk;$NDK_VERSION" || true
  fi
fi
if [ ! -d "$NDK" ]; then
  echo "::warning::NDK $NDK_VERSION tidak tersedia, memakai NDK bawaan runner: ${ANDROID_NDK_LATEST_HOME:-tidak ada}"
  NDK="${ANDROID_NDK_LATEST_HOME:?NDK tidak ditemukan}"
fi
TC="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
echo "NDK: $NDK"

# --- Sumber llama.cpp --------------------------------------------------------------------------------------
if [ ! -d llama.cpp ]; then
  run git clone --depth 1 --branch "$LLAMA_CPP_TAG" https://github.com/ggml-org/llama.cpp llama.cpp
fi
COMMIT="$(git -C llama.cpp rev-parse --short=7 HEAD)"

if [ "$ABI" = "armeabi-v7a" ]; then
  # Bila compiler sudah punya vcvtnq_s32_f32, definisi milik ggml bentrok ("redefinition").
  # Definisi ggml diberi nama lain; tidak berpengaruh bila compiler belum punya fungsi itu.
  hdr="llama.cpp/ggml/src/ggml-cpu/ggml-cpu-impl.h"
  if [ -f "$hdr" ] && ! grep -q 'ggml_vcvtnq_s32_f32' "$hdr"; then
    sed -i 's|inline static int32x4_t vcvtnq_s32_f32(float32x4_t v) {|#define vcvtnq_s32_f32 ggml_vcvtnq_s32_f32\n&|' "$hdr"
  fi
  grep -n 'vcvtnq_s32_f32' "$hdr" || true
fi

# --- Configure dan build -----------------------------------------------------------------------------------
# Satu biner statis; tanpa OpenMP, OpenSSL, dan UI web (aplikasi hanya memakai /health dan /v1/chat/completions).
run cmake -S llama.cpp -B build \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$ABI" \
  -DANDROID_PLATFORM="android-$API_LEVEL" \
  -DCMAKE_BUILD_TYPE=Release \
  -DBUILD_SHARED_LIBS=OFF \
  -DGGML_NATIVE=OFF \
  -DGGML_OPENMP=OFF \
  -DGGML_LLAMAFILE=OFF \
  -DLLAMA_OPENSSL=OFF \
  -DLLAMA_BUILD_UI=OFF \
  -DLLAMA_USE_PREBUILT_UI=OFF \
  -DLLAMA_BUILD_TESTS=OFF \
  -DLLAMA_BUILD_EXAMPLES=OFF \
  -DLLAMA_BUILD_NUMBER="${LLAMA_CPP_TAG#b}" \
  -DLLAMA_BUILD_COMMIT="$COMMIT" \
  "${EXTRA[@]}"

run cmake --build build --target llama-server -j"$(nproc)"

# --- Periksa hasil -----------------------------------------------------------------------------------------
BIN=build/bin/llama-server
test -s "$BIN" || { echo "::error::Tidak ada $BIN"; exit 1; }
"$TC/llvm-strip" "$BIN"
ls -l "$BIN"
file "$BIN"

echo "--- library yang dibutuhkan"
"$TC/llvm-readelf" -d "$BIN" | grep NEEDED || true
# Hanya library bawaan Android yang boleh dibutuhkan; yang lain tidak ada di HP pengguna.
BAD="$("$TC/llvm-readelf" -d "$BIN" | grep NEEDED | grep -v -E '\[(libc|libm|libdl|liblog|libandroid)\.so\]' || true)"
if [ -n "$BAD" ]; then
  echo "::error::Dependensi tak terduga: $BAD"
  exit 1
fi

case "$VARIANT" in
  arm64-*)
    "$TC/llvm-objdump" -d --mattr=+dotprod,+i8mm,+fp16 "$BIN" > disasm.txt
    DOT="$(grep -c -w -E 'sdot|udot' disasm.txt || true)"
    MM="$(grep -c -w -E 'smmla|ummla|usmmla' disasm.txt || true)"
    echo "--- instruksi: sdot/udot=$DOT, smmla/ummla/usmmla=$MM"
    case "$VARIANT" in
      arm64-base)
        # Varian dasar tidak boleh berisi instruksi yang tidak ada di semua CPU arm64.
        if [ "$DOT" -ne 0 ] || [ "$MM" -ne 0 ]; then
          echo "::error::Varian arm64-base berisi instruksi dotprod/i8mm (sdot/udot=$DOT, mmla=$MM); akan mati (SIGILL) di CPU lama"
          exit 1
        fi
        ;;
      arm64-dotprod)
        [ "$MM" -eq 0 ] || { echo "::error::Varian arm64-dotprod berisi instruksi i8mm (mmla=$MM)"; exit 1; }
        [ "$DOT" -gt 0 ] || echo "::warning::Varian arm64-dotprod tidak berisi sdot/udot; flag -march mungkin tidak terpakai"
        ;;
      arm64-i8mm)
        [ "$MM" -gt 0 ] || echo "::warning::Varian arm64-i8mm tidak berisi smmla/ummla; flag -march mungkin tidak terpakai"
        ;;
    esac
    ;;
  arm32-neon)
    echo "--- atribut ARM"
    "$TC/llvm-readelf" -A "$BIN" | grep -E 'Tag_CPU_arch|Tag_FP_arch|Tag_Advanced_SIMD_arch|Tag_ABI_VFP_args' || true
    ;;
esac

cp "$BIN" "llama-server-$VARIANT"
sha256sum "llama-server-$VARIANT"
echo "Selesai: llama-server-$VARIANT (llama.cpp $LLAMA_CPP_TAG, API $API_LEVEL)"

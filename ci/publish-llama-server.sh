#!/usr/bin/env bash
# Menerbitkan biner llama-server hasil build ke GitHub Release "llama-server".
#
# Dipanggil oleh workflow "Build llama-server (Android)" setelah semua varian selesai dibuild:
#   bash ci/publish-llama-server.sh
#
# Butuh: folder out/ berisi llama-server-<varian> untuk keempat varian, serta GH_TOKEN, GH_REPO,
# dan LLAMA_CPP_TAG di lingkungan.

set -euo pipefail

: "${LLAMA_CPP_TAG:?LLAMA_CPP_TAG belum diisi}"
RELEASE=llama-server
VARIANTS=(arm64-base arm64-dotprod arm64-i8mm arm32-neon)

ls -l out
for v in "${VARIANTS[@]}"; do
  test -s "out/llama-server-$v" || { echo "::error::Biner out/llama-server-$v tidak ada atau kosong"; exit 1; }
done
test "$(find out -type f -name 'llama-server-*' | wc -l)" -eq "${#VARIANTS[@]}" \
  || { echo "::error::Jumlah biner tidak sesuai (harus ${#VARIANTS[@]} varian)"; exit 1; }

(cd out && sha256sum llama-server-* > SHA256SUMS && cat SHA256SUMS)

NOTES="llama.cpp $LLAMA_CPP_TAG untuk Android. Varian: arm64-base (semua ARM 64-bit), arm64-dotprod (dotprod+fp16), arm64-i8mm (i8mm), arm32-neon (ARM 32-bit). Dibuat oleh workflow Build llama-server (Android) pada $(date -u +%Y-%m-%dT%H:%MZ)."
if gh release view "$RELEASE" >/dev/null 2>&1; then
  gh release edit "$RELEASE" --notes "$NOTES"
else
  gh release create "$RELEASE" --title "llama-server (Android)" --notes "$NOTES" --latest=false
fi
gh release upload "$RELEASE" out/llama-server-* out/SHA256SUMS --clobber
echo "Release $RELEASE diperbarui: $NOTES"

#!/bin/sh
set -eu
export LC_ALL=C

# Works whether invoked from repository root (.) or from web/
if [ -d "apk-parts" ]; then
  PARTS_DIR="apk-parts"
  OUT_DIR="web/downloads"
elif [ -d "../apk-parts" ]; then
  PARTS_DIR="../apk-parts"
  OUT_DIR="downloads"
else
  echo "ERROR: apk-parts directory not found from $(pwd)" >&2
  exit 1
fi

OUT_FILE="${OUT_DIR}/personal-ai.apk"
SHA_FILE="${PARTS_DIR}/personal-ai.apk.sha256"
mkdir -p "${OUT_DIR}"

sha256_of() {
  if command -v sha256sum >/dev/null 2>&1; then
    sha256sum "$1" | awk '{print $1}'
  elif command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$1" | awk '{print $1}'
  elif command -v openssl >/dev/null 2>&1; then
    openssl dgst -sha256 "$1" | awk '{print $NF}'
  fi
}

EXPECTED=""
if [ -f "${SHA_FILE}" ]; then
  EXPECTED=$(awk '{print $1}' "${SHA_FILE}" | head -n 1 | tr -d '[:space:]')
fi

# Fast path: reuse cached assembled APK when checksum already matches
if [ -f "${OUT_FILE}" ] && [ -n "${EXPECTED}" ]; then
  CACHED_SHA=$(sha256_of "${OUT_FILE}")
  if [ -n "${CACHED_SHA}" ] && [ "${CACHED_SHA}" = "${EXPECTED}" ]; then
    echo "Using cached ${OUT_FILE} (SHA-256 OK: ${CACHED_SHA})"
    exit 0
  fi
fi

# Assemble chunks in deterministic ASCII/C sorted order in a single pass
set -- "${PARTS_DIR}"/personal-ai.apk.part*
if [ ! -e "$1" ]; then
  echo "ERROR: No APK chunks found in ${PARTS_DIR}" >&2
  exit 1
fi

TMP_FILE="${OUT_FILE}.tmp"
cat "$@" > "${TMP_FILE}"
mv -f "${TMP_FILE}" "${OUT_FILE}"

SIZE=$(wc -c < "${OUT_FILE}" | tr -d '[:space:]')
echo "Assembled ${OUT_FILE} (${SIZE} bytes)"

if [ "${SIZE}" -lt 50000000 ]; then
  echo "ERROR: Assembled APK looks incomplete (${SIZE} bytes). Check Git binary/LFS settings for apk-parts/." >&2
  exit 1
fi

if [ -n "${EXPECTED}" ]; then
  ACTUAL=$(sha256_of "${OUT_FILE}")
  if [ -n "${ACTUAL}" ] && [ "${ACTUAL}" != "${EXPECTED}" ]; then
    echo "ERROR: SHA-256 mismatch! expected=${EXPECTED} actual=${ACTUAL}" >&2
    exit 1
  fi
  echo "SHA-256 OK: ${ACTUAL}"
fi

# Skip heavy full-archive decompression on Vercel since SHA-256 already proves exact bit-for-bit integrity
if [ -z "${VERCEL:-}" ] && command -v unzip >/dev/null 2>&1; then
  unzip -tq "${OUT_FILE}" >/dev/null
  echo "ZIP integrity OK"
fi

ls -lh "${OUT_FILE}"

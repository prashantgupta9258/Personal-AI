#!/bin/sh
set -eu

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
mkdir -p "${OUT_DIR}"

# Assemble chunks strictly in deterministic byte-sorted order
PARTS=$(LC_ALL=C ls -1 "${PARTS_DIR}"/personal-ai.apk.part* 2>/dev/null || true)
if [ -z "${PARTS}" ]; then
  echo "ERROR: No APK chunks found in ${PARTS_DIR}" >&2
  exit 1
fi

: > "${OUT_FILE}"
for part in ${PARTS}; do
  cat "${part}" >> "${OUT_FILE}"
done

SIZE=$(wc -c < "${OUT_FILE}" | tr -d '[:space:]')
echo "Assembled ${OUT_FILE} (${SIZE} bytes)"

if [ "${SIZE}" -lt 25000000 ]; then
  echo "ERROR: Assembled APK looks incomplete (${SIZE} bytes). Check Git binary/LFS settings for apk-parts/." >&2
  exit 1
fi

MAGIC=$(dd if="${OUT_FILE}" bs=1 count=2 2>/dev/null || true)
if [ "${MAGIC}" != "PK" ]; then
  echo "ERROR: Assembled APK does not start with ZIP PK header." >&2
  exit 1
fi

# Verify SHA-256 when checksum file is present (portable across Linux/macOS/OpenSSL)
SHA_FILE="${PARTS_DIR}/personal-ai.apk.sha256"
if [ -f "${SHA_FILE}" ]; then
  EXPECTED=$(awk '{print $1}' "${SHA_FILE}" | head -n 1 | tr -d '[:space:]')
  ACTUAL=""
  if command -v sha256sum >/dev/null 2>&1; then
    ACTUAL=$(sha256sum "${OUT_FILE}" | awk '{print $1}')
  elif command -v shasum >/dev/null 2>&1; then
    ACTUAL=$(shasum -a 256 "${OUT_FILE}" | awk '{print $1}')
  elif command -v openssl >/dev/null 2>&1; then
    ACTUAL=$(openssl dgst -sha256 "${OUT_FILE}" | awk '{print $NF}')
  fi
  if [ -n "${EXPECTED}" ] && [ -n "${ACTUAL}" ]; then
    if [ "${ACTUAL}" != "${EXPECTED}" ]; then
      echo "ERROR: SHA-256 mismatch! expected=${EXPECTED} actual=${ACTUAL}" >&2
      exit 1
    fi
    echo "SHA-256 OK: ${ACTUAL}"
  fi
fi

# Optional ZIP integrity check if unzip is available in the build image
if command -v unzip >/dev/null 2>&1; then
  unzip -tq "${OUT_FILE}" >/dev/null
  echo "ZIP integrity OK"
fi

ls -lh "${OUT_FILE}"

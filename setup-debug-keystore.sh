#!/usr/bin/env bash
set -euo pipefail

# BuildLedger persistent Android debug keystore setup script.
# Generates ./debug.keystore in the project root only if it does not already exist.
# Never overwrites an existing debug.keystore.

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
KEYSTORE_PATH="${SCRIPT_DIR}/debug.keystore"
KEY_ALIAS="androiddebugkey"
STORE_PASS="android"
KEY_PASS="android"

if [ -e "${KEYSTORE_PATH}" ]; then
  echo "Existing debug keystore found at: ${KEYSTORE_PATH}"
  echo "No changes made (existing keystore is never overwritten)."
  exit 0
fi

resolve_keytool() {
  if command -v keytool >/dev/null 2>&1; then
    command -v keytool
    return 0
  fi

  if [ -n "${JAVA_HOME:-}" ] && [ -x "${JAVA_HOME}/bin/keytool" ]; then
    echo "${JAVA_HOME}/bin/keytool"
    return 0
  fi

  # macOS: check system java_home utility
  if [ -x "/usr/libexec/java_home" ]; then
    local mac_java_home
    mac_java_home="$(/usr/libexec/java_home 2>/dev/null || true)"
    if [ -n "${mac_java_home}" ] && [ -x "${mac_java_home}/bin/keytool" ]; then
      echo "${mac_java_home}/bin/keytool"
      return 0
    fi
  fi

  # macOS: check Android Studio bundled JetBrains Runtime (JBR)
  local studio_jbr="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"
  if [ -x "${studio_jbr}" ]; then
    echo "${studio_jbr}"
    return 0
  fi

  return 1
}

KEYTOOL_BIN="$(resolve_keytool || true)"
if [ -z "${KEYTOOL_BIN}" ]; then
  echo "Error: Java 'keytool' was not found." >&2
  echo "Please install a JDK (e.g., via Homebrew or Adoptium) or Android Studio and ensure 'keytool' is on your PATH or JAVA_HOME is set." >&2
  exit 1
fi

echo "Using keytool: ${KEYTOOL_BIN}"
echo "Generating persistent Android debug keystore at: ${KEYSTORE_PATH}"

"${KEYTOOL_BIN}" -genkeypair \
  -keystore "${KEYSTORE_PATH}" \
  -storetype PKCS12 \
  -storepass "${STORE_PASS}" \
  -alias "${KEY_ALIAS}" \
  -keypass "${KEY_PASS}" \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US" \
  -noprompt

echo ""
echo "Successfully generated ${KEYSTORE_PATH}"
echo "  Alias:          ${KEY_ALIAS}"
echo "  Store password: ${STORE_PASS}"
echo "  Key password:   ${KEY_PASS}"
echo ""
echo "Certificate fingerprints:"
"${KEYTOOL_BIN}" -list -v \
  -keystore "${KEYSTORE_PATH}" \
  -alias "${KEY_ALIAS}" \
  -storepass "${STORE_PASS}" \
  -keypass "${KEY_PASS}" \
  | grep -E "SHA1:|SHA256:" || true

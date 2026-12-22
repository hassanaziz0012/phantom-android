#!/usr/bin/env bash
# On GitHub: writes keystore.properties from the PHANTOM_* secrets in the environment.
# Without them (a pull request from a fork) it does nothing and the build uses a debug key;
# with --require that's an error.
set -euo pipefail
cd "$(dirname "$0")/.."
for v in PHANTOM_KEYSTORE_BASE64 PHANTOM_STORE_PASSWORD PHANTOM_KEY_ALIAS PHANTOM_KEY_PASSWORD; do
  if [ -z "${!v:-}" ]; then
    [ "${1:-}" = --require ] && { echo "::error::secret $v is not set"; exit 1; }
    echo "::notice::$v is not set: signing with a debug key"
    exit 0
  fi
done
umask 077
keystore="$RUNNER_TEMP/release.keystore"
printf '%s' "$PHANTOM_KEYSTORE_BASE64" | base64 -d >"$keystore"
# Properties files treat backslashes as escapes.
esc() { printf '%s' "${1//\\/\\\\}"; }
{
  echo "storeFile=$keystore"
  echo "storePassword=$(esc "$PHANTOM_STORE_PASSWORD")"
  echo "keyAlias=$(esc "$PHANTOM_KEY_ALIAS")"
  echo "keyPassword=$(esc "$PHANTOM_KEY_PASSWORD")"
} >keystore.properties

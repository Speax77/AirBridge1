#!/usr/bin/env bash
# Use the same PRIVATE development key on every delivered build. Never commit the key/password.
set -euo pipefail
if [ "$#" -ne 4 ]; then
  echo "Usage: APKSIGNER=/path/to/apksigner $0 input.apk output.apk private.p12 password-file" >&2
  exit 2
fi
input="$1"
output="$2"
keystore="$3"
password_file="$4"
signer="${APKSIGNER:-apksigner}"
"$signer" sign --ks "$keystore" --ks-key-alias q-dev \
  --ks-pass "file:$password_file" \
  --out "$output" "$input"
"$signer" verify --verbose --print-certs "$output"

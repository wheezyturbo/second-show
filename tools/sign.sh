#!/bin/bash
# sign.sh IN.apk OUT.apk KEY.p12 : signs a release and prints the certificate it carries.
# The key's password comes from SECOND_SHOW_KEY_PASS, so that it never stands in a command.
set -euo pipefail
S=$(ls -d "${ANDROID_HOME:-$ANDROID_SDK_ROOT}"/build-tools/*/ | sort -V | tail -1)apksigner
"$S" sign --ks "$3" --ks-type PKCS12 --ks-pass env:SECOND_SHOW_KEY_PASS --v4-signing-enabled false --out "$2" "$1"
"$S" verify --min-sdk-version 26 --print-certs "$2" | grep -m1 'certificate SHA-256'

#!/bin/bash
# release-notes.sh 0.1.0 [CERTIFICATE-SHA-256] : what the releases page says about a version. The news
# comes from CHANGELOG.md, and what never changes comes from .github/release-foot.md.
set -euo pipefail
cd "$(dirname "$0")/.."
news=$(awk -v v="## $1 " 'index($0 " ", v) == 1 { on = 1; next } /^## / { on = 0 } on' CHANGELOG.md | sed '/./,$!d')
[ -n "$news" ] || { echo "CHANGELOG.md has nothing under $1." >&2; exit 1; }
printf '%s\n\n' "$news"
sed -e "s/{version}/$1/g" -e "s/{certificate}/${2:-not signed yet}/g" .github/release-foot.md

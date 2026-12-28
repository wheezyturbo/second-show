#!/bin/bash
# Makes the private key that signs Second Show's releases, and gives it to GitHub as two secrets of the
# repository. Run it once, on your own computer. It needs openssl and gh, GitHub's command line tool.
#
# The key goes into a folder called second-show-key in your home folder, and a copy in one file goes
# beside it. Keep that file somewhere off this computer. Without the key nobody can ever make an update
# that installs over the app, and anyone who has it can make one in your name. GitHub never gives it back.
#
# Running it again never makes a second key. It sends GitHub the one that's there. Second Show's key exists
# since version 0.2.0, so the script only takes that one. On another computer, unpack the safe copy first:
#   tar -xf second-show-key-backup.tar -C ~
#
# For your own version of the app: REPO=you/your-repository RELEASED= bash tools/make-key.sh
set -euo pipefail
umask 077
D=${1:-$HOME/second-show-key}
REPO=${REPO:-wheezyturbo/second-show}
# The SHA-256 of the certificate that signed the releases, as in .github/certificate.sha256.
RELEASED=${RELEASED-195824a2a9561ecd1e3bfa372d8263f30f4717f32bb1a55fc0bf2a4bd13f2acc}
stop() { echo "$1" >&2; exit 1; }
command -v openssl > /dev/null || stop "Install openssl first."
if [ -z "${NO_UPLOAD:-}" ]; then
  command -v gh > /dev/null || stop "Install GitHub's command line tool first: sudo pacman -S github-cli"
  # Asks for what the last step needs. "gh auth status" also fails when any other saved login is out of date.
  why=$(gh api "repos/$REPO/actions/secrets/public-key" 2>&1 > /dev/null) ||
    stop "GitHub doesn't let gh change the secrets of $REPO. It said: ${why:-nothing}
Sign in with gh auth login, or pick another saved account with gh auth switch."
fi
if [ -e "$D" ]; then
  [ -s "$D/second-show.p12" ] && [ -s "$D/password.txt" ] || stop "$D is already there, but there's no whole key in it. Move it away and start again."
  echo "Using the key that's already in $D"
elif [ -n "$RELEASED" ]; then
  stop "The key that signed the releases isn't in $D, and a new one couldn't update the app. Unpack your safe copy there first."
else
  T=$(mktemp -d "$D.XXXXXX"); trap 'rm -rf "$T"' EXIT
  openssl rand -hex 24 > "$T/password.txt"
  openssl req -x509 -newkey rsa:4096 -sha256 -nodes -days 14600 -subj "/CN=Second Show" -keyout "$T/plain.pem" -out "$T/certificate.pem" 2> /dev/null
  openssl pkcs12 -export -name second-show -inkey "$T/plain.pem" -in "$T/certificate.pem" -out "$T/second-show.p12" -passout "file:$T/password.txt"
  rm -f "$T/plain.pem"
  mv "$T" "$D"; trap - EXIT
  echo "Made the key in $D"
fi
certificate=$(openssl pkcs12 -in "$D/second-show.p12" -passin "file:$D/password.txt" -nokeys 2> /dev/null |
  openssl x509 -noout -fingerprint -sha256 | sed 's/.*=//; s/://g' | tr A-F a-f) || stop "The key in $D doesn't open with its password. Nothing was sent."
[ -z "$RELEASED" ] || [ "$certificate" = "$RELEASED" ] || stop "The key in $D isn't the one that signed the releases. Nothing was sent."
echo "Its certificate's SHA-256 is $certificate"
tar -cf "$D-backup.tar" -C "$(dirname "$D")" "$(basename "$D")"
echo "The copy to keep safe is $D-backup.tar"
[ -n "${NO_UPLOAD:-}" ] && exit 0
base64 < "$D/second-show.p12" | tr -d '\r\n' | gh secret set SECOND_SHOW_KEY --repo "$REPO" &&
  tr -d '\r\n' < "$D/password.txt" | gh secret set SECOND_SHOW_KEY_PASS --repo "$REPO" ||
  stop "The key is made, but GitHub didn't take it. Run this again."
echo "GitHub has the key now, as two secrets of $REPO."

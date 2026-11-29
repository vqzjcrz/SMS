#!/data/data/com.termux/files/usr/bin/bash
# Sign a QuietSMS build on your phone with Termux, then open the installer.
#
#   bash sign-termux.sh                 # newest QuietSMS download in Downloads
#   bash sign-termux.sh path/to/QuietSMS-1.0.5.zip   # or the .apk inside it
#
# Your key is expected at  Internal storage/QuietSMS/quietsms-release.jks
# (override with KEYSTORE=/path/to/key.jks, KEY_ALIAS=name).
set -euo pipefail

KS="${KEYSTORE:-$HOME/storage/shared/QuietSMS/quietsms-release.jks}"
ALIAS="${KEY_ALIAS:-quietsms}"

[ -d "$HOME/storage/shared" ] || { echo "Granting storage access..."; termux-setup-storage; sleep 3; }
command -v apksigner >/dev/null || pkg install -y apksigner
command -v unzip >/dev/null || pkg install -y unzip

IN="${1:-}"
if [ -z "$IN" ]; then
  IN=$(ls -t "$HOME"/storage/downloads/QuietSMS-*.zip "$HOME"/storage/downloads/QuietSMS-*.apk 2>/dev/null | grep -v -- '-signed\.apk$' | head -1 || true)
fi
[ -n "$IN" ] && [ -f "$IN" ] || { echo "No QuietSMS build found. Download the latest build artifact to Downloads, or pass its path."; exit 1; }
[ -f "$KS" ] || { echo "Key not found at $KS. Copy quietsms-release.jks there (or set KEYSTORE=...)."; exit 1; }

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
case "$IN" in
  *.zip) unzip -o -q "$IN" -d "$WORK"; APK=$(ls "$WORK"/*.apk | head -1) ;;
  *) APK="$IN" ;;
esac

NAME=$(basename "$APK" .apk); NAME=${NAME%-unsigned}
OUT="$HOME/storage/downloads/$NAME-signed.apk"
echo "Signing $(basename "$APK") with key '$ALIAS' (you'll be asked for the key password)..."
apksigner sign --ks "$KS" --ks-key-alias "$ALIAS" --out "$OUT" "$APK"
apksigner verify "$OUT"
rm -f "$OUT.idsig"
echo "Signed: $OUT"
termux-open "$OUT" 2>/dev/null || echo "Open it from Downloads to install."

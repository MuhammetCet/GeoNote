#!/usr/bin/env bash
# Mağaza görsellerini üretir (Git Bash). Ham ekranlar: docs/store/ham/<ad>.png -> docs/store/cikti/<ad>.png (1080x1920)
cd "$(dirname "$0")" || exit 1
CHROME="/c/Program Files/Google/Chrome/Application/chrome.exe"; D="$(pwd -W)"; P="$(cygpath -m "${TMPDIR:-/tmp}")/geonote-store-chrome"
mkdir -p cikti
cek() { "$CHROME" --headless=new --user-data-dir="$P" --hide-scrollbars --allow-file-access-from-files --force-device-scale-factor=1 --virtual-time-budget=6000 --window-size="$2" --screenshot="$D/cikti/$1.png" "file:///$3" >/dev/null 2>&1 && echo "$1.png"; }
D_URL="${D// /%20}"
cek tanitim-1024x500 1024,500 "$D_URL/feature.html"
cek ikon-512 512,512 "$D_URL/icon.html"
while IFS='|' read -r ad baslik alt; do
  [ -f "ham/$ad.png" ] || { echo "atlandı: ham/$ad.png yok"; continue; }
  q=$(python -c "import sys,urllib.parse as u;sys.stdout.write(u.urlencode({'t':sys.argv[1],'a':sys.argv[2],'img':'ham/'+sys.argv[3]+'.png'}))" "$baslik" "$alt" "$ad")
  cek "$ad" 1080,1920 "$D_URL/frame.html?$q"
done < basliklar.txt

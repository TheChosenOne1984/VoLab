#!/usr/bin/env bash
# Play Store feature graphic (1024×500, no transparency) in German and English: logo with text on the left,
# a short line on the right. Needs ImageMagick 7 and Noto Sans. Output: docs/store/feature_graphic_{de,en}.png
set -euo pipefail
cd "$(dirname "$0")/.."
BG='#FDF8F2'; INK='#1F6B5B'; GREY='#4A4A48'
FONT_BOLD=/usr/share/fonts/noto/NotoSans-Bold.ttf
FONT=/usr/share/fonts/noto/NotoSans-Regular.ttf
make() { # lang headline subline
    magick -size 1024x500 "xc:$BG" \
        \( image/VoLab_Logo_Text.png -trim +repage -resize x420 \) -gravity west -geometry +70+0 -composite \
        -gravity northwest -font "$FONT_BOLD" -fill "$INK" -pointsize 40 -annotate +440+150 "$2" \
        -font "$FONT" -fill "$GREY" -pointsize 28 -interline-spacing 8 -annotate +440+280 "$3" \
        -alpha off -depth 8 "docs/store/feature_graphic_$1.png"
}
make de $'Vokabeln lernen –\nprivat und ohne Werbung' $'Foto-Import, Spiele und Duell.\nAlles bleibt auf dem Gerät.'
make en $'Learn vocabulary –\nprivate and ad-free' $'Photo import, games and duels.\nEverything stays on the device.'

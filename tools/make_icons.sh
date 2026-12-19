#!/usr/bin/env bash
# Generates the app icon and the in-app logos from the two transparent PNGs in image/.
# Needs ImageMagick 7 (`magick`) with WebP. Run from anywhere: tools/make_icons.sh
#
# - Launcher icon (adaptive): foreground = logo on a 108 dp canvas, logo height 680/1080 of it (68 dp). The logo's
#   bounding box corners are empty, so it fits inside the round mask (72 dp visible); checked against circle and
#   square masks. Background = cream colour (ic_launcher_background in values/colors.xml).
# - Themed icon (Android 13+, "monochrome"): the logo's dark outlines as a mask; the system tints it.
# - In-app logos: trimmed, scaled down, WebP (drawable-nodpi, sized in Compose).
# - Play Store icon: 512 px PNG, not packaged into the app.
set -euo pipefail
cd "$(dirname "$0")/.."
LOGO=image/VoLab_Logo.png
LOGO_TEXT=image/VoLab_Logo_Text.png
RES=app/src/main/res
BG='#FDF8F2'
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT

# 1080 px master canvases (= 108 dp at 10 px/dp).
magick "$LOGO" -trim +repage -resize x680 -background none -gravity center -extent 1080x1080 "$TMP/fg.png"
magick "$LOGO" -trim +repage -background white -alpha remove -colorspace gray -threshold 55% -negate \
    -resize x680 -background black -gravity center -extent 1080x1080 "$TMP/mask.png"
magick -size 1080x1080 xc:white "$TMP/mask.png" -alpha off -compose CopyOpacity -composite "$TMP/mono.png"

for d in mdpi:108 hdpi:162 xhdpi:216 xxhdpi:324 xxxhdpi:432; do
    dir="$RES/mipmap-${d%%:*}"; px=${d##*:}
    mkdir -p "$dir"
    magick "$TMP/fg.png" -resize ${px}x${px} -define webp:lossless=true "$dir/ic_launcher_foreground.webp"
    magick "$TMP/mono.png" -resize ${px}x${px} -define webp:lossless=true "$dir/ic_launcher_monochrome.webp"
done

mkdir -p "$RES/drawable-nodpi"
magick "$LOGO" -trim +repage -resize x480 -quality 90 -define webp:alpha-quality=100 "$RES/drawable-nodpi/volab_logo.webp"
magick "$LOGO_TEXT" -trim +repage -resize x800 -quality 90 -define webp:alpha-quality=100 "$RES/drawable-nodpi/volab_logo_text.webp"

magick -size 1080x1080 xc:"$BG" "$TMP/fg.png" -composite -resize 512x512 app/src/main/ic_launcher-playstore.png
echo "icons written"

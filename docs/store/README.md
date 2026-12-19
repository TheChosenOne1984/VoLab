# Play-Store-Material

| Was | Datei | Play Console |
|---|---|---|
| Texte (Name, Kurz- und Langbeschreibung, App-Zugriff) | `listing.de.md`, `listing.en.md` | Store-Eintrag → Haupt-Store-Eintrag (Deutsch als Standard, Englisch als Übersetzung) |
| App-Symbol 512 × 512 | `icon_512.png` | Grafiken → App-Symbol |
| Grafik für den Store 1024 × 500 | `feature_graphic_de.png`, `feature_graphic_en.png` | Grafiken → Vorstellungsgrafik |
| Handy-Screenshots 1080 × 1920 (9:16) | `screenshots/{de,en}/phone/` | Smartphone-Screenshots (2–8) |
| Tablet-Screenshots 1600 × 2560 | `screenshots/{de,en}/tablet/` | Tablet-Screenshots, 10 Zoll (die gleichen gehen auch für 7 Zoll) |

Reihenfolge der Screenshots: 1 Start (Wer lernt heute?), 2 Listen, 3 Lernen mit Auswahl, 4 Paare finden,
5 Duell einrichten, 6 KI-Vorschläge prüfen, 7 Datenschutz.

## Neu erzeugen

- Texte: Längen prüfen mit `python3 docs/store/check_lengths.py`.
- Screenshots: Emulator starten, dann `tools/store_screenshots.sh`. Der Test `StoreScreenshots` legt Beispieldaten an
  (Mia, Ben, Lena; Tiere und Schule) und läuft **nur auf dem Emulator**, weil er die App-Daten löscht.
- Store-Grafik: `tools/make_feature_graphic.sh` (ImageMagick, Schrift Noto Sans).
- App-Symbol: `tools/make_icons.sh` erzeugt `app/src/main/ic_launcher-playstore.png`; `icon_512.png` ist eine Kopie.

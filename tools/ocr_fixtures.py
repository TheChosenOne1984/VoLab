#!/usr/bin/env python3
"""Generates synthetic ML Kit-like OCR results (JSON) for the offline layout tests.

Each fixture is a list of rows; a row is a list of cells (x position, text). Words get boxes from a simple
font model (char width = 0.52 × height). `one_line_per_row` mimics ML Kit merging a whole row into one line;
otherwise every cell is its own line. `angle` rotates the whole page (skewed photo).
Run: python3 tools/ocr_fixtures.py  → app/src/test/resources/ocr/*.json
"""
import json, math, os, random

OUT = os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'test', 'resources', 'ocr')
H = 30          # text height in px
PITCH = 60      # row pitch in px
CW = 0.52 * H   # char width
SPACE = 0.4 * H


def words(x, y, text):
    out = []
    for w in text.split(' '):
        width = max(1, len(w)) * CW
        out.append((w, x, y, x + width, y + H))
        x += width + SPACE
    return out


def rot(px, py, ang, cx, cy):
    a = math.radians(ang)
    dx, dy = px - cx, py - cy
    # clockwise in y-down coordinates
    return cx + dx * math.cos(a) - dy * math.sin(a), cy + dx * math.sin(a) + dy * math.cos(a)


def aabb(x0, y0, x1, y1, ang, cx, cy):
    pts = [rot(x, y, ang, cx, cy) for x, y in ((x0, y0), (x1, y0), (x0, y1), (x1, y1))]
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    return [round(min(xs)), round(min(ys)), round(max(xs)), round(max(ys))]


def build(name, rows, width=1200, angle=0.0, one_line_per_row=False, gaps=None, seed=1):
    rnd = random.Random(seed)
    height = 120 + PITCH * len(rows)
    cx, cy = width / 2, height / 2
    lines = []
    y = 60
    for i, row in enumerate(rows):
        y_row = y + (gaps[i] if gaps and i in gaps else 0)
        groups = []
        for (x, text) in row:
            groups.append(words(x, y_row, text))
        if one_line_per_row:
            groups = [[w for g in groups for w in g]]
        for g in groups:
            if not g:
                continue
            els = []
            for (t, x0, y0, x1, y1) in g:
                els.append({"t": t, "b": aabb(x0, y0, x1, y1, angle, cx, cy), "c": round(rnd.uniform(0.86, 0.99), 2)})
            lines.append({"angle": angle, "elements": els})
        y = y_row + PITCH
    with open(os.path.join(OUT, name + '.json'), 'w', encoding='utf-8') as f:
        json.dump({"width": width, "height": height, "lines": lines}, f, ensure_ascii=False, indent=1)


DE_EN = [("Hund", "dog"), ("Katze", "cat"), ("Haus", "house"), ("laufen", "to run"), ("Baum", "tree"),
         ("Schule", "school"), ("gehen", "to go"), ("Freund", "friend")]

# 1. Two columns with title, header and page number.
build('two_column', [[(80, "Unit 3 At home")], [(80, "Deutsch"), (600, "Englisch")]] +
      [[(80, d), (600, e)] for d, e in DE_EN] + [[(560, "42")]])

# 2. English | IPA | German (source = German is on the right).
IPA = ["[dɒɡ]", "[kæt]", "[haʊs]", "[tə rʌn]", "[triː]", "[skuːl]", "[tə ɡəʊ]", "[frend]"]
build('three_column_ipa', [[(60, e), (420, ipa), (800, d)] for (d, e), ipa in zip(DE_EN, IPA)])

# 3. List with separators, one OCR line per entry.
build('separators', [[(80, "Hund – dog")], [(80, "Katze = cat")], [(80, "Haus: house")], [(80, "laufen - to run")],
                     [(80, "Baum → tree")], [(80, "Schule ; school")]])

# 4. Multi-line entries: a wrapped translation without left cell, a wrapped source line that sits tight and starts
#    lowercase, and a normal lowercase word that must NOT be merged.
build('multiline', [[(80, "Hund"), (600, "dog")],
                    [(80, "Fahrrad"), (600, "bicycle,")],
                    [(600, "bike")],
                    [(80, "sich die Zähne"), (600, "to brush one's teeth")],
                    [(80, "putzen")],
                    [(80, "Katze"), (600, "cat")],
                    [(80, "laufen"), (600, "to run")]],
      gaps={4: -30})

# 5. Skewed photo (4°), ML Kit merged each row into one line with a wide gap.
build('skewed', [[(80, d), (600, e)] for d, e in DE_EN], angle=4.0, one_line_per_row=True)

# 6. Word | translation | example sentence.
EX = ["The dog is barking at the postman.", "My cat sleeps all day long.", "Our house has a red door.",
      "I like to run in the park.", "There is a tree in our garden.", "School starts at eight o'clock."]
build('examples', [[(60, d), (330, e), (600, ex)] for (d, e), ex in zip(DE_EN, EX)], width=1500)

# 7. Numbered rows, number in its own column.
build('numbered', [[(40, f"{i + 1}."), (120, d), (620, e)] for i, (d, e) in enumerate(DE_EN[:6])])

print("fixtures written to", os.path.normpath(OUT))

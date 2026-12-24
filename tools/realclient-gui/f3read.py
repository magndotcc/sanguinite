"""Reads the F3 text out of a screenshot with the client's own font, so that nobody has to look.

read(png, jar) -> list of text lines, as drawn at scale 1 in the default font. By hand: f3read.py PICTURE CLIENT_JAR
"""
import struct, sys, zipfile, zlib

FONT = "assets/minecraft/textures/font/ascii.png"


def png(data):
    """(width, height, rows of (r, g, b) or palette numbers), for 8-bit RGB(A) and palette pictures without interlacing."""
    pos, idat = 8, b""
    while pos < len(data):
        n, kind = struct.unpack_from(">I4s", data, pos)
        body = data[pos + 8:pos + 8 + n]
        if kind == b"IHDR":
            w, h, bits, color, _, _, lace = struct.unpack(">IIBBBBB", body)
        elif kind == b"IDAT":
            idat += body
        pos += 12 + n
    chan = {0: 1, 2: 3, 3: 1, 6: 4}[color]
    if lace or bits != 8 and chan != 1:
        raise ValueError("a kind of PNG this reader does not know")
    raw, line, step = zlib.decompress(idat), (w * bits * chan + 7) // 8, max(1, bits * chan // 8)
    prev, rows = bytearray(line), []
    for y in range(h):
        kind, cur = raw[y * (line + 1)], bytearray(raw[y * (line + 1) + 1:(y + 1) * (line + 1)])
        for i in range(line) if kind else ():
            a, b, c = cur[i - step] if i >= step else 0, prev[i], prev[i - step] if i >= step else 0
            if kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                add = a if pa <= pb and pa <= pc else b if pb <= pc else c
            else:
                add = (0, a, b, (a + b) // 2)[kind]
            cur[i] = cur[i] + add & 255
        prev = cur
        if chan == 1:
            rows.append([cur[x * bits // 8] >> (8 - bits - x * bits % 8) & (1 << bits) - 1 for x in range(w)])
        else:
            rows.append([tuple(cur[x * chan:x * chan + 3]) for x in range(w)])
    return w, h, rows


def glyphs(jar):
    """{columns of the glyph, each a number of 8 bits: character}"""
    _, _, rows = png(zipfile.ZipFile(jar).read(FONT) if not jar.endswith(".png") else open(jar, "rb").read())
    empty = rows[0][0]
    out = {}
    for code in range(33, 127):
        x, y = code % 16 * 8, code // 16 * 8
        cols = [sum((rows[y + j][x + i] != empty) << j for j in range(8)) for i in range(8)]
        while cols and not cols[-1]:
            cols.pop()
        out[tuple(cols)] = chr(code)
    return out


def read(picture, jar):
    w, h, rows = png(open(picture, "rb").read())
    font = glyphs(jar)
    longest = max(map(len, font))
    # Text is one flat, nearly white colour; every row of 8 pixels is tried as a line.
    lit = [[min(p) >= 165 and max(p) - min(p) <= 6 for p in row] for row in rows]
    found = []
    for y in range(h - 8):
        cols = [sum(lit[y + j][x] << j for j in range(8)) for x in range(w)]
        x, text, start, blank = 0, "", 0, 0
        while x < w:
            if not cols[x]:
                blank += 1
                x += 1
                if text and blank == 4 and not text.endswith(" "):  # a gap of 1 between letters, a space adds 4
                    text += " "
                if text and blank > 9:
                    found.append((y, start, text.strip()))
                    text = ""
                continue
            for n in range(min(longest, w - x), 0, -1):
                c = font.get(tuple(cols[x:x + n]))
                if c and (x + n == w or not cols[x + n]):
                    break
            else:
                if text:
                    found.append((y, start, text.strip()))
                text = ""
                x += 1
                blank = 0
                continue
            start = x if not text else start
            text, x, blank = text + c, x + n, 0
        if text:
            found.append((y, start, text.strip()))
    return [t for _, _, t in found if len(t) > 3]


if __name__ == "__main__":
    print("\n".join(read(sys.argv[1], sys.argv[2])))

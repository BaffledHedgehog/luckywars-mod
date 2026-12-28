"""Native pixel tiles for the Prisoner flail. The joints cross the centre of the text."""
from PIL import Image


# Cold blued steel, leather and the brass collars on the grip.
PALETTE = dict(zip("012345abcdef", (
    0x101020, 0x212037, 0x383950, 0x555F7A, 0x8B9EB0, 0xDBF2EF,
    0x311C30, 0x60303A, 0x9B4F38, 0xD17E41, 0xFFC665, 0xFFF3B5,
)))

# The straight, edge-on link crosses the join. The larger face-on link
# has a clear opening and catches the light mostly above the text.
LINKS = (
    (".....00000000.....",
     "...004555444300...",
     "..05443333333220..",
     ".0432211111112320.",
     "00000........00000",
     "443320......034444",
     "2222310....0322222",
     "1111210....0211111",
     "000000......000000",
     ".0211000000001120.",
     ".0322222222222210.",
     "..03333221111110..",
     "...001111112200...",
     ".....00000000....."),
    (".....00000000.....",
     "...004443345400...",
     "..04333333443320..",
     ".0322211111112320.",
     "00000........00000",
     "443320......034344",
     "2222310....0322222",
     "1111210....0211111",
     "000000......000000",
     ".0211000000001120.",
     ".0322222222222210.",
     "..03432222111110..",
     "...001111122200...",
     ".....00000000....."),
)


def sprite(part):
    width, height = {"start": (29, 20), "end": (30, 26)}.get(part, (18, 20))
    canvas = Image.new("RGBA", (width, height))

    def stamp(x, y, *rows):
        for dy, row in enumerate(rows):
            for dx, mark in enumerate(row):
                if mark != ".":
                    c = PALETTE[mark]
                    canvas.putpixel((x + dx, y + dy), (c >> 16, c >> 8 & 255, c & 255, 255))

    if part in ("middle", "middle_alt"):
        stamp(0, 3, *LINKS[part == "middle_alt"])
    elif part == "start":
        # Straight grip. Only the leather seams slope across the shaft.
        stamp(5, 6,
              "0000000000000000",
              "bcdcbcdcbcdcbcdc",
              "bcdcbcdcbcdcbcdc",
              "cabccabccabccabc",
              "babbbabbbabbbabb",
              "bbabbbabbbabbbab",
              "aabaaabaaabaaaba",
              "0000000000000000")
        stamp(0, 4,
              "..0000",
              ".0544e0",
              "0543ff0",
              "0432ee0",
              "0421ed0",
              "0321dc0",
              "0321cb0",
              "0211cb0",
              "0211ba0",
              "0121ba0",
              ".022ca0",
              "..0000")
        stamp(20, 4,
              ".00000",
              "0e45430",
              "0f543320",
              "0e4320000",
              "0e3203444",
              "0d2102222",
              "0c2101111",
              "0c2110000",
              "0b211120",
              "0b21120",
              "0a1220",
              ".0000")
    elif part == "end":
        # The chain runs behind the left point of a 26px steel head.
        stamp(0, 10, "0000000000", "4433443320", "2222222220", "1111111110", "0000000000")
        stamp(7, 3,
              ".......000000.......",
              ".....0044443200.....",
              "...00554433332200...",
              "..0544333322222210..",
              "..0433332222222110..",
              ".043333222222211110.",
              ".043322222222111110.",
              "04333222222211111110",
              "04332222222111111120",
              "03322222221111111120",
              "03222222211111111120",
              "03222222111111111120",
              "02222221111111111120",
              ".022221111111111120.",
              ".022211111111111120.",
              "..0211111111111120..",
              "..0221111111111220..",
              "...00221111112200...",
              ".....0022222200.....",
              ".......000000.......")
        # Rotate a pair of spikes around (16.5, 12.5) in quarter turns.
        # The silhouettes match, but the left and upper facets stay brighter.
        axis = ("...00...", "..0540..", "..0430..", ".045320.",
                ".044320.", "03443210", "03332110", ".000000.")
        diagonal = ("000.....", "05400...", "0454300.", ".0433320",
                    ".0332220", "..032210", "..02110.", "...000..")
        for turn, ramp in enumerate(("012345", "012345", "012234", "012234")):
            for ox, oy, rows in ((13, 0, axis), (7, 3, diagonal)):
                for dy, row in enumerate(rows):
                    for dx, shade in enumerate(row):
                        if shade == ".":
                            continue
                        x, y = dx, dy
                        if rows is axis and turn >= 2:
                            x = 7 - dx
                        if rows is diagonal and turn in (1, 2):
                            x, y = dy, dx
                        x, y = x + ox, y + oy
                        for _ in range(turn):
                            x, y = 29 - y, x - 4
                        stamp(x, y, ramp[int(shade)])
        # A tapered front point, with a bright edge and a broad shadowed base.
        stamp(12, 8,
              "....00....",
              "...0540...",
              "...0540...",
              "..045320..",
              "..044320..",
              ".03443210.",
              ".03442210.",
              "0233322110",
              ".00000000.")
    else:
        raise ValueError(part)
    return canvas

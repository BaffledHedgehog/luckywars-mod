"""Pixel masters for the two ornaments on each animated legendary frame."""
from pathlib import Path
from PIL import Image


# Each ramp runs from the shadow side of the silhouette to the brightest glint.
ICE = ("153579", "1267ac", "17b7df", "67f5ff", "b3fcff", "f9ffff")
CLOUD = ("4d398f", "7856c6", "a49dfb", "b9deff", "ffe5fb", "fffaff")
FLARE = ("8e1754", "e43125", "ff751b", "ffbb24", "fff371", "fffde1")
SPECTRUM = ("ff5888", "ffad57", "ffe968", "60f1aa", "49caff", "ad82ff")

def whirl_rows():
    """Still pose of the horizontal double curl for inventory and flat icons."""
    from math import cos, sin, sqrt, pi, floor
    rows = []
    for y in range(20):
        row = ""
        for x in range(23):
            d = y - 9.5
            side = -1 if d < 0 else 1
            color = -1
            for i, size in enumerate((7.0, 4.2)):
                s = (x - 8*i)/(22 - 8*i)
                if s < 0:
                    continue
                angle = pi * .25 - s*2*pi + i*2.1
                r = size * sqrt(1 - (1-s)**2)
                bend = sin(pi*s) * (1.55*sin(2*pi*s) + 1.2*sin(angle))
                edge = abs(abs(d) - r - side*bend)
                if edge < 1.2:
                    color = max(color, 1 if edge > .8 else floor(3.25 + 1.74*side*cos(angle)))
                if i and abs(d - r*sin(angle)) < .74:
                    color = max(color, 5 if cos(angle) > 0 else 0)
            if x >= 20 and 6 < abs(d) < 8:
                color = max(color, 3)
            if abs(x-3) + abs(y-4) <= 1:
                color = 5
            row += "." if color < 0 else str(color)
        rows.append(row)
    return rows


_WHIRL = whirl_rows()

_RAINBOW = (
    "...............",
    "...............",
    "...5.....vbbggy",
    "..454...vvbbggy",
    "...5...rvv.....",
    ".......rr...5..",
    "......0000.....",
    "...0055550.00..",
    "..055555530550.",
    ".05535555355550",
    ".05355553255530",
    ".03235535554320",
    "..023323333220.",
    "...0123221100..",
    ".......rr...5..",
    "...5...roo.....",
    "..454...ooyyggb",
    "...5.....yyggbb",
    "...............",
    "...............",
)

_BURST = (
    "...............",
    "..........2....",
    "...3........122",
    "......1.01.1344",
    "....0.212.132..",
    ".12.12232132..3",
    "..232233334.13.",
    "..02344344342..",
    "12333445444321.",
    ".1234455544320.",
    "...23455544321.",
    "..1334435433221",
    ".132234344320..",
    "...12.323.32.3.",
    "..1..12321231..",
    "....3.12.1.231.",
    ".....1.2....234",
    "..4....1.....12",
    "..........3....",
    "...............",
)

_MASTERS = {32: (_WHIRL, ICE), 33: (_RAINBOW, CLOUD), 34: (_BURST, FLARE)}

_CASINO = {
    "0": "201125", "1": "662334", "2": "bd5521", "3": "f69720",
    "4": "ffda41", "5": "fff9b0", "w": "fffef4", "r": "ff354e",
    "b": "288aff", "g": "38fca8", "p": "a81147", "m": "f43768",
}
_MACHINE = (
    "........0000000.....",
    "......00235453200...",
    ".....024421412442012",
    "....0241r1b1g1r14243",
    "....0532222222223500",
    ".00.0425555555552400",
    "0mr00300000000000324",
    "0rp045w5554555455543",
    ".00.44wrrr4rrr4rrr42",
    ".04.34w55p455p455p31",
    ".03.24w5p545p545p531",
    ".02034w5p545p545p541",
    ".0124354443444344432",
    "..003200000000000234",
    "....0454333333334543",
    "....02mpp000000ppm20",
    "....02rp02344320pr24",
    "....0133222222223322",
    "...02345544444444354",
    "...00000000000000012",
)
_PAYOUT = (
    "211.............",
    "452.........5...",
    "232........5w5..",
    ".1...00000..5...",
    "...004555400....",
    "..04552223540...",
    "..05334443320...",
    ".0453441443320..",
    ".0543411114320..",
    ".0433414444320..",
    ".0433411144320..",
    ".0433444144320..",
    ".0323111145320..",
    "..02343145320...",
    "..01233444310...",
    "...012333210....",
    ".1...01110...5..",
    "232.........5w5.",
    "452..........5..",
    "211.............",
)


def casino_sprite(part):
    if part == 1:
        source = Path(__file__).resolve().parents[1] / "resourcepack_template/updates/name_frame_parts_2026_12_27"
        with Image.open(source / "assets/skywars2/textures/font/name_frames/35_legendary_middle.png") as sheet:
            return sheet.convert("RGBA")
    rows = _MACHINE if part == 0 else _PAYOUT
    sprite = Image.new("RGBA", (len(rows[0]), 20))
    for y, row in enumerate(rows):
        assert len(row) == sprite.width
        for x, pixel in enumerate(row):
            if pixel != ".":
                sprite.putpixel((x, y), tuple(bytes.fromhex(_CASINO[pixel])) + (255,))
    return sprite


def cap(number: int, right: bool) -> Image.Image:
    """Draw the start or end sprite at the native font resolution."""
    rows, ramp = _MASTERS[number]
    palette = dict(zip("012345roygbv", ramp + SPECTRUM, strict=True))
    colors = {key: tuple(bytes.fromhex(value)) + (255,) for key, value in palette.items()}
    width = len(rows[0]) + 9  # Reserve nine transparent columns beside the nickname.
    image = Image.new("RGBA", (width, 20))
    for y, row in enumerate(rows):
        for x, pixel in enumerate(row):
            if pixel != ".":
                image.putpixel((width - 1 - x if right else x, y), colors[pixel])
    return image


def sprite(number: int, part: int) -> Image.Image:
    if number == 35:
        return casino_sprite(part)
    if part != 1:
        return cap(number, part == 2)
    # A narrow, static fallback also keeps the entire animated quad in the font atlas.
    ramp = {32: ICE, 33: SPECTRUM, 34: FLARE}[number]
    middle = Image.new("RGBA", (1, 20))
    for y in range(2, 18):
        shade = 2 if y in (2, 17) else 4 if y in (3, 16) else 1
        opacity = 255 if shade != 1 else (95 if number == 33 else 40)
        middle.putpixel((0, y), tuple(bytes.fromhex(ramp[shade])) + (opacity,))
    return middle

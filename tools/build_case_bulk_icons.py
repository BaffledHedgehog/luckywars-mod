"""Create missing bulk case icons in the source overlay. Existing files are artwork."""
import io
import json
from pathlib import Path

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / "resourcepack_template/updates/case_bulk_2026_12_27/assets/lbc"

# Transparent margin, dark outline, recessed lower edge and a bevel facing up.
CROSS = (
    "................",
    "...##......##...",
    "..#++#....#++#..",
    ".#+@@+#..#+@@+#.",
    ".#=@@@+##+@@@=#.",
    "..#=@@@++@@@=#..",
    "...#=@@@@@@=#...",
    "....#=@@@@=#....",
    "....#+@@@@=#....",
    "...#+@@@@@@=#...",
    "..#+@@@==@@@=#..",
    ".#+@@@=##=@@@=#.",
    ".#=@@=#..#=@@=#.",
    "..#==#....#==#..",
    "...##......##...",
    "................",
)
ARROW = (
    "................",
    ".......##.......",
    "......#++#......",
    ".....#++++#.....",
    "....#++@@++#....",
    "...#++@@@@++#...",
    "..#++@@@@@@++#..",
    ".#++@@@@@@@@++#.",
    ".#====@@@@====#.",
    "..####+@@=####..",
    ".....#+@@=#.....",
    ".....#+@@=#.....",
    ".....#+@@=#.....",
    ".....#====#.....",
    "......####......",
    "................",
)
CORNER = (
    "................",
    "....##..........",
    "...#++#.........",
    "..#++++#........",
    ".#++@@++#.......",
    ".#==@@==#.......",
    "..##@@##........",
    "...#+@#...##....",
    "...#+@#...#+#...",
    "...#+@####+@+#..",
    "...#+@@@@@@@@+#.",
    "...#=@@@@@@@@+#.",
    "....######=@=#..",
    "..........#=#...",
    "..........##....",
    "................",
)


def sprite(rows, colors):
    if len(rows) != 16 or any(len(row) != 16 for row in rows):
        raise ValueError("Expected 16 rows of 16 pixels")
    palette = {key: (*bytes.fromhex(color), 255) for key, color in zip("#=@+", colors, strict=True)}
    palette["."] = (0, 0, 0, 0)
    image = Image.new("RGBA", (16, 16))
    image.putdata([palette[key] for row in rows for key in row])
    stream = io.BytesIO()
    image.save(stream, format="PNG")
    return stream.getvalue()


def create(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    try:
        with path.open("xb") as file:
            file.write(data)
    except FileExistsError:
        print("Kept", path.name)


def icon(root, name, texture, *, dye=False):
    location = f"lbc:item/{name}"
    item = {"type": "minecraft:model", "model": location}
    if dye:
        # DYED_COLOR tints the generated model's first layer. Default to opaque white.
        item["tints"] = [{"type": "minecraft:dye", "default": -1}]
    model = {"parent": "minecraft:item/generated", "textures": {"layer0": location}}
    create(root / f"textures/item/{name}.png", texture)
    for folder, obj in (("models/item", model), ("items", {"model": item})):
        create(root / folder / f"{name}.json", (json.dumps(obj, indent=2) + "\n").encode())


def build(root=OVERLAY):
    icon(root, "case_bulk_cross", sprite(CROSS, ("520D1B", "BE182B", "FF3838", "FF9791")))
    grayscale = ("383838", "9C9C9C", "DEDEDE", "FFFFFF")
    icon(root, "case_bulk_arrow", sprite(ARROW, grayscale), dye=True)
    icon(root, "case_bulk_corner", sprite(CORNER, grayscale), dye=True)


if __name__ == "__main__":
    build()

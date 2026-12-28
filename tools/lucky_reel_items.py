"""Resolve the Lucky Block reel from the game's loot tables and an unpacked pack."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import re

from PIL import Image

RESOURCES = Path(__file__).resolve().parents[1] / "src/main/resources"
TABLES = RESOURCES / "data/lbc/loot_table"
FEATURED = (
    "superdice", "devilsword", "dragfireball", "bucks", "lightningegg",
    "luckygrenade", "icesword", "badwiki", "teleporter", "blazewand",
    "shadowglove", "nuke", "acidwand", "gaara", "hylian_sword", "bigfireball",
)
FLAT = {"item/generated", "item/handheld", "item/handheld_rod"}


def _models() -> tuple[set[str], set[str]]:
    # Follow the same nested draws as luckyblock. random_glack_1 can roll
    # random_item, whose custom domain is indexed in all_item_pools.json.
    direct, custom, visited = set(), set(), set()
    pending = ["luckyblock"]

    def visit(node):
        if isinstance(node, list):
            for child in node:
                visit(child)
        elif isinstance(node, dict):
            model = node.get("minecraft:item_model")
            if isinstance(model, str):
                direct.add(model)
            kind = node.get("type")
            if kind == "minecraft:loot_table":
                ref = node.get("value")
                if isinstance(ref, str) and ref.startswith("lbc:"):
                    pending.append(ref[4:])
            elif kind == "skywars2:uniform_item" and node.get("domain") == "custom" and not node.get("types") and not custom:
                pool = json.loads((RESOURCES / "skywars2/all_item_pools.json").read_bytes())
                for entry in pool["custom"]:
                    identity = entry["identity"]
                    custom.add(identity.get("minecraft:item_model", identity["carrier"]))
            for value in node.values():
                visit(value)

    while pending:
        table = pending.pop()
        if table not in visited:
            visited.add(table)
            visit(json.loads((TABLES / f"{table}.json").read_bytes()))
    return direct, custom


def _asset(assets: Path, folder: str, ref: str, suffix: str) -> Path:
    namespace, _, name = ref.rpartition(":")
    if not re.fullmatch(r"[a-z0-9_.-]*", namespace) or not re.fullmatch(r"[a-z0-9_./-]+", name):
        raise ValueError(ref)
    if namespace == ".." or name.startswith("/") or ".." in name.split("/"):
        raise ValueError(ref)
    return assets / (namespace or "minecraft") / folder / (name + suffix)


def _icon(assets: Path, ref: str) -> Path | None:
    # Skip vanilla fallbacks, composite and parameterized models. Some armour
    # models use the same authored texture for both layers, which is safe here.
    try:
        item = json.loads(_asset(assets, "items", ref, ".json").read_bytes())["model"]
        if item.get("type") not in {"model", "minecraft:model"} or item.get("tints"):
            return None
        model = json.loads(_asset(assets, "models", item["model"], ".json").read_bytes())
        if model["parent"].removeprefix("minecraft:") not in FLAT or model.get("elements"):
            return None
        layers = model["textures"]
        if any(v != layers["layer0"] for k, v in layers.items() if k.startswith("layer")):
            return None
        path = _asset(assets, "textures", layers["layer0"], ".png")
        with Image.open(path) as image:
            if image.size == (16, 16) and image.convert("RGBA").getchannel("A").getextrema() == (0, 255):
                return path
    except (OSError, KeyError, TypeError, ValueError, AttributeError):
        # A partial pack can leave references to missing models or textures.
        return None
    return None


def candidates(assets: Path) -> list[Path]:
    """Return unique absolute icon paths in stable order, independent of pack location."""
    assets = assets.resolve()
    direct, custom = _models()
    priority = {"lbc:" + name: i for i, name in enumerate(FEATURED)}

    def order(ref):
        # Stable shuffle within tiers. Hundreds of pill recolours would
        # otherwise crowd out different silhouettes when the atlas is capped.
        return (priority.get(ref, len(priority)), "pill_" in ref, ref not in direct,
                hashlib.sha256(ref.encode()).digest(), ref)

    icons = (_icon(assets, ref) for ref in sorted(direct | custom, key=order))
    return list(dict.fromkeys(icon for icon in icons if icon is not None))

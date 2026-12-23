"""Build only the New Year super-kit selection and its parent-scoped derivatives."""
from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources/data/lbc/loot_table"
LOADOUTS = ROOT / "src/main/resources/skywars2/lbc_loadouts.json"


def ref(name: str) -> dict:
    return {"type": "minecraft:loot_table", "value": "lbc:" + name}


def write(path: Path, value: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def pool(entries: list[dict]) -> dict:
    return {"pools": [{"rolls": 1, "entries": entries}]}


def main() -> None:
    kits = [x["table"].removeprefix("lbc:") for x in json.loads(LOADOUTS.read_text(encoding="utf-8"))["kits"] if x.get("table")]
    if len(kits) != 25 or len(set(kits)) != 25:
        raise ValueError(f"Expected 25 unique canonical parent kits, got {len(kits)}")

    # Each parent receives one wrapper. Base kit output stays intact; explicit
    # physical derivatives are only reachable from their owning parent.
    derivatives = {
        "kit/phd": ["new_year/super_kits/phd_pill_family"],
        "kit/steampunk": ["new_year/super_kits/steampunk_rocket"],
        "kit/palm_with_bananas": ["bananas"],
    }
    for parent in kits:
        suffix = parent.removeprefix("kit/")
        entries = [ref(parent)]
        entries.extend(ref(child) for child in derivatives.get(parent, []))
        write(RES / f"new_year/super_kits/{suffix}.json", pool(entries))

    # The canonical port has one complete table per factory output. Keep the
    # 144 variants inside the PhD family rather than at the equal-parent root.
    pill_ids = range(144)  # LbcPills.OUTPUT_COUNT
    write(RES / "new_year/super_kits/phd_pill_family.json",
          pool([ref(f"ported/pills/pill_{pill_id}") for pill_id in pill_ids]))

    # This native-prototype item was dormant in the source kit because its pool
    # had rolls=0. The native item factory supplies the complete components.
    write(RES / "new_year/super_kits/steampunk_rocket.json", {
        "pools": [{"rolls": 1, "entries": [{
            "type": "minecraft:item", "name": "skywars2:steampunk_rocket",
            "modifier": [{"type": "minecraft:set_count", "count": 3}],
        }]}]
    })

    # Keep every base kit at weight one. Wrappers consolidate base and any
    # derivative family without exposing service/reward or unrelated loot.
    write(RES / "new_year/super_kit_items.json", pool([ref(f"new_year/super_kits/{name.removeprefix('kit/')}") for name in kits]))


if __name__ == "__main__":
    main()

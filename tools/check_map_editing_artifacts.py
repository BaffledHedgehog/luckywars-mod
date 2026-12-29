#!/usr/bin/env python3
"""Verify the physical production/test-server split, including bundled Fabric dependencies.

Usage: python tools/check_map_editing_artifacts.py PRODUCTION.jar TEST-SERVER.jar
"""

from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile


AUTHORING = re.compile(r"me/skywars2/game/(?:MapAuthoring|MapDeletion)[^/]*\.class\Z")
CHECKS = re.compile(
    r"me/skywars2/(?:[^/]+/)*(?:[^/]*Checks|Vanity[^/]*Scene|NativeCheckBackend)"
    r"(?:\$[^/]*)?\.class\Z"
)
VALIDATION_CONFIG = "skywars2.validation.mixins.json"
# These fixture helpers intentionally have no command/scenario of their own.
FIXTURE_HELPERS = {
    "me/skywars2/game/items/phone/TikTokCheckFields.class",
    "me/skywars2/game/world/chess/ChessClockTestAccess.class",
}
TEST_ENTRYPOINTS = {
    "skywars2:map-editing": ["me.skywars2.game.MapAuthoringBackend"],
    "skywars2:test-checks": ["me.skywars2.game.NativeCheckBackend"],
}
REQUIRED_CLASSES = {
    "me/skywars2/game/MapAuthoring.class",
    "me/skywars2/game/MapDeletion.class",
    "me/skywars2/game/GameChecks.class",
    *(entry.replace(".", "/") + ".class" for entries in TEST_ENTRYPOINTS.values() for entry in entries),
}


def require(value: bool, message: str) -> None:
    if not value:
        raise ValueError(message)


def entries(archive: zipfile.ZipFile) -> set[str]:
    names = [row.filename for row in archive.infolist() if not row.is_dir()]
    require(len(names) == len(set(names)), f"Duplicate archive entries: {archive.filename}")
    require(archive.testzip() is None, f"Corrupt archive entry: {archive.filename}")
    return set(names)


def identical(first: zipfile.ZipFile, second: zipfile.ZipFile, name: str) -> bool:
    # Keep the byte-for-byte check without keeping both decompressed JARs resident.
    with first.open(name) as a, second.open(name) as b:
        while True:
            block = a.read(65536)
            if block != b.read(65536):
                return False
            if not block:
                return True


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def test_only(name: str) -> bool:
    return (name == VALIDATION_CONFIG or name in FIXTURE_HELPERS
            or (name.startswith("me/skywars2/validation/") and name.endswith(".class"))
            or AUTHORING.fullmatch(name) is not None
            or CHECKS.fullmatch(name) is not None)


def verify_loot_tables(names: set[str]) -> dict[str, int]:
    # processResources selects individual files. A valid new table can be left
    # out of BOTH jars, so comparing only the two archives cannot catch this.
    tools = Path(__file__).resolve().parent
    root = tools.parent / "src/main/resources"
    sources = {p.relative_to(root).as_posix() for p in (root / "data").glob("*/loot_table/**/*.json")}
    require(bool(sources), f"No source loot tables under {root}")
    excluded = set()
    for line in (tools / "loot_table_exclusions.txt").read_text("utf-8").splitlines():
        key = line.split("#", 1)[0].strip()
        if key:
            require(bool(re.fullmatch(r"[a-z0-9_.-]+:[a-z0-9_./-]+", key)), f"Invalid loot table ID: {key}")
            excluded.add("data/" + key.replace(":", "/loot_table/") + ".json")
    missing = sources - names
    require(missing <= excluded, f"Source loot tables missing from production JAR: {sorted(missing - excluded)}")
    require(excluded <= missing, f"Remove stale loot table exclusions: {sorted(excluded - missing)}")
    return {"source": len(sources), "packaged": len(sources) - len(missing), "excluded": len(excluded)}


def verify(production: Path, test_server: Path) -> dict[str, object]:
    require(production.resolve() != test_server.resolve(), "Two distinct artifacts are required")
    with zipfile.ZipFile(production) as main, zipfile.ZipFile(test_server) as test:
        return verify_contents(production, test_server, main, test)


def verify_contents(production: Path, test_server: Path, main: zipfile.ZipFile, test: zipfile.ZipFile) -> dict[str, object]:
    normal = entries(main)
    loot = verify_loot_tables(set(normal))
    catalog = json.loads(main.read("skywars2/loot_test_catalog.json"))
    declared = set(catalog["packaged_tables"]) | set(catalog["tables"]) | set(catalog["hidden_aliases"])
    absent = sorted(key for key in declared if "data/" + key.replace(":", "/loot_table/") + ".json" not in normal)
    require(not absent, f"Loot catalog entries missing from production JAR: {absent}")
    testing = entries(test)
    forbidden = sorted(name for name in normal if test_only(name))
    require(not forbidden, f"Production contains test-only entries: {forbidden}")
    authoring = {name for name in testing if AUTHORING.fullmatch(name)}
    required = REQUIRED_CLASSES | {VALIDATION_CONFIG}
    require(required <= set(testing), f"Missing test-server entries: {sorted(required - set(testing))}")
    require(set(normal) <= set(testing), f"Test server dropped production entries: {sorted(set(normal) - set(testing))}")
    extras = set(testing) - set(normal)
    unexpected = sorted(name for name in extras if not test_only(name))
    require(not unexpected, f"Unexpected test-only entries: {unexpected}")
    changed = [name for name in main.namelist() if name in normal and name != "fabric.mod.json" and not identical(main, test, name)]
    require(not changed, f"Shared production entries changed bytes: {sorted(changed)}")
    require("fabric.mod.json" in normal and "META-INF/MANIFEST.MF" in normal, "Missing Fabric metadata/manifest")
    metadata = json.loads(main.read("fabric.mod.json"))
    entrypoints = metadata.setdefault("entrypoints", {})
    require(not set(TEST_ENTRYPOINTS) & entrypoints.keys(), "Production exposes test entrypoints")
    mixins = metadata.setdefault("mixins", [])
    require(VALIDATION_CONFIG not in mixins, "Production registers the validation mixin config")
    nested = [entry["file"] for entry in metadata.get("jars", [])]
    require(bool(nested), "Production Fabric metadata has no bundled Jar-in-Jar dependencies")
    for name in nested:
        require(name in normal and name in testing, f"Missing declared bundled dependency: {name}")
        require(name.endswith(".jar"), f"Unexpected bundled dependency path: {name}")
    entrypoints.update(TEST_ENTRYPOINTS)
    mixins.append(VALIDATION_CONFIG)
    require(json.loads(test.read("fabric.mod.json")) == metadata,
            "Test Fabric metadata must add only the check entrypoints and validation mixins")
    validation = json.loads(test.read(VALIDATION_CONFIG))
    prefix = validation["package"].replace(".", "/") + "/"
    for environment in ("mixins", "server", "client"):
        for mixin in validation.get(environment, []):
            require(prefix + mixin.replace(".", "/") + ".class" in testing,
                    f"Missing validation mixin class: {mixin}")
    return {
        "production": str(production.resolve()),
        "lootTables": loot,
        "productionSha256": digest(production),
        "testServer": str(test_server.resolve()),
        "testServerSha256": digest(test_server),
        "sharedEntriesByteIdentical": len(normal) - 1,
        "testOnlyAuthoringClasses": sorted(authoring),
        "testOnlyEntries": len(extras),
        "bundledDependenciesRetained": nested,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("production", type=Path)
    parser.add_argument("test_server", type=Path)
    args = parser.parse_args()
    try:
        result = verify(args.production, args.test_server)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        parser.exit(1, f"Artifact split check failed: {error}\n")
    print(json.dumps(result, indent=2))


if __name__ == "__main__":
    main()

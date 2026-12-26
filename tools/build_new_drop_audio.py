"""Prepare private upgrader cues and merge only the owned manual-pack additions.

Source recordings stay outside the repository. Requires imageio-ffmpeg and numpy.
Never replaces existing quantity textures that the pack author may have redrawn.
"""
from pathlib import Path
import argparse
import copy
import hashlib
import json
import subprocess
import tempfile
import wave

import imageio_ffmpeg
import numpy as np
from build_santofact_assets import protected, write

ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / "resourcepack_template/updates/new_drop_audio_keys_2026_12_26"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run_audio(args):
    result = subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-hide_banner", "-v", "error", "-y", *args],
                            capture_output=True)
    if result.returncode:
        raise RuntimeError("Audio conversion failed; original recordings preserved")


def metrics(path):
    with tempfile.TemporaryDirectory(prefix="luckywars-audio-") as temporary:
        decoded = Path(temporary) / "decoded.wav"
        run_audio(["-i", str(path), "-map_metadata", "-1", "-c:a", "pcm_s16le", str(decoded)])
        with wave.open(str(decoded)) as source:
            channels, rate, count = source.getnchannels(), source.getframerate(), source.getnframes()
            samples = np.frombuffer(source.readframes(count), "<i2").reshape(-1, channels) / 32768
        peak = float(np.abs(samples).max())
        assert channels == 2 and rate == 48000 and 0 < peak < .99
        assert np.all(np.sqrt(np.mean(samples ** 2, axis=0)) > .0001)
        edge = int(rate * .005)
        return {"seconds": count / rate, "channels": channels, "rate": rate, "peak": peak,
                "rmsDb": float(20 * np.log10(np.sqrt(np.mean(samples ** 2)))),
                "first5msPeak": float(np.abs(samples[:edge]).max()),
                "last5msPeak": float(np.abs(samples[-edge:]).max()), "sha256": sha(path)}


def build_audio(args):
    report = {}
    filters = {
        "open": (args.opening,
                 "highpass=f=80,lowpass=f=12000,afftdn=nr=14:nf=-52:tn=1,"
                 "atrim=start=1.14:end=4.97,asetpts=PTS-STARTPTS,"
                 "afade=t=in:d=0.008,afade=t=out:st=3.78:d=0.05,volume=10dB,"
                 "alimiter=limit=0.8:level=0:latency=1"),
        "loss": (args.violin,
                 "atrim=start=0.1:end=1.2,asetpts=PTS-STARTPTS,highpass=f=100,"
                 "afade=t=in:d=0.015,afade=t=out:st=0.95:d=0.15,volume=12dB,"
                 "alimiter=limit=0.8:level=0:latency=1"),
        "spin_tick": (args.tick,
                      "atrim=start=0.018:end=0.14,asetpts=PTS-STARTPTS,highpass=f=100,"
                      "afade=t=in:d=0.002,afade=t=out:st=0.082:d=0.04,volume=3dB,"
                      "alimiter=limit=0.7:level=0:latency=1"),
    }
    for name, (source, filtering) in filters.items():
        before = sha(source)
        target = OVERLAY / f"assets/skywars2/sounds/ui/new_drop/{name}.ogg"
        target.parent.mkdir(parents=True, exist_ok=True)
        run_audio(["-i", str(source), "-map_metadata", "-1", "-af", filtering,
                   "-ar", "48000", "-ac", "2", "-c:a", "libvorbis", "-q:a", "5", str(target)])
        assert sha(source) == before
        report[name] = {"sourceSha256": before, "filter": filtering, **metrics(target)}
    events = {f"ui.new_drop.{name}": {"sounds": [{"name": f"skywars2:ui/new_drop/{name}",
               "stream": False, "preload": True}]} for name in filters}
    write(OVERLAY / "assets/skywars2/sounds.json", events)
    return report, events


def merge_pack(pack, events):
    before = protected(pack)
    originals = {}
    variants = []
    retired = []
    for name in ("unknown_key", "halloween_key"):
        item = pack / f"assets/lbc/items/{name}.json"
        model = pack / f"assets/lbc/models/item/{name}.json"
        texture = pack / f"assets/minecraft/textures/item/{name}.png"
        canonical = texture.with_name(name + "_x1.png")
        if texture.exists() and canonical.exists() and texture.read_bytes() != canonical.read_bytes():
            raise RuntimeError(f"Preserve different source drawings: {name}")
        source = texture if texture.exists() else canonical
        originals[item.relative_to(pack).as_posix()] = sha(item)
        originals[canonical.relative_to(pack).as_posix()] = sha(source)
        model_data = json.loads(model.read_text(encoding="utf-8"))
        item_data = json.loads(item.read_text(encoding="utf-8"))
        assert model_data["textures"]["layer0"] in (f"minecraft:item/{name}", f"minecraft:item/{name}_x1")
        assert item_data["model"]["model"] == f"lbc:item/{name}"
        base_alias = copy.deepcopy(model_data)
        base_alias["textures"]["layer0"] = f"minecraft:item/{name}_x1"
        write(OVERLAY / f"assets/lbc/models/item/{name}.json", base_alias)
        for count in (1, 5, 10):
            variant = f"{name}_x{count}"
            new_item, new_model = copy.deepcopy(item_data), copy.deepcopy(model_data)
            new_item["model"]["model"] = f"lbc:item/{variant}"
            new_model["textures"]["layer0"] = f"minecraft:item/{variant}"
            for relative, value in ((f"assets/lbc/items/{variant}.json", new_item),
                                    (f"assets/lbc/models/item/{variant}.json", new_model)):
                target = pack / relative
                if target.exists() and json.loads(target.read_text(encoding="utf-8")) != value:
                    raise RuntimeError(f"Preserve authored variant: {relative}")
                write(OVERLAY / relative, value)
            relative = f"assets/minecraft/textures/item/{variant}.png"
            target = pack / relative
            data = target.read_bytes() if target.exists() else source.read_bytes()
            output = OVERLAY / relative
            output.parent.mkdir(parents=True, exist_ok=True)
            output.write_bytes(data)
            variants.append(relative)
        retired.append(texture)

    sounds = pack / "assets/skywars2/sounds.json"
    text = sounds.read_text(encoding="utf-8") if sounds.exists() else "{}\n"
    existing = json.loads(text)
    additions = {}
    for key, value in events.items():
        if key in existing and existing[key] != value:
            raise RuntimeError(f"Preserve authored sound event: {key}")
        if key not in existing:
            additions[key] = value
    if additions:
        sounds.parent.mkdir(parents=True, exist_ok=True)
        # Preserve every existing byte/provider, appending only new event members.
        prefix = text.rstrip()[:-1].rstrip()
        sounds.write_text(prefix + ("," if existing else "") + "\n" +
                          json.dumps(additions, indent=2, ensure_ascii=True)[1:-1] + "\n}\n", encoding="utf-8")
    merged = json.loads(sounds.read_text(encoding="utf-8"))
    assert all(merged[key] == value for key, value in existing.items())
    for source in (OVERLAY / "assets").rglob("*"):
        if source.is_file() and source.relative_to(OVERLAY).as_posix() != "assets/skywars2/sounds.json":
            target = pack / source.relative_to(OVERLAY)
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(source.read_bytes())
    for texture in retired:
        if texture.exists():
            canonical = texture.with_name(texture.stem + "_x1.png")
            if texture.read_bytes() != canonical.read_bytes():
                raise RuntimeError(f"Concurrent source edit; preserving PNG: {texture.name}")
            texture.unlink()
    assert protected(pack) == before
    assert all(sha(pack / relative) == value for relative, value in originals.items())
    return {"preservedFontShaderFiles": len(before), "preservedOriginalKeys": originals,
            "quantityTextures": variants, "preservedSoundEvents": len(existing),
            "retiredDuplicateBases": [path.name for path in retired]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--opening", type=Path, required=True)
    parser.add_argument("--violin", type=Path, required=True)
    parser.add_argument("--tick", type=Path, required=True)
    parser.add_argument("--pack", type=Path, required=True)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    report, events = build_audio(args)
    report["pack"] = merge_pack(args.pack, events)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    write(args.report, report)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()

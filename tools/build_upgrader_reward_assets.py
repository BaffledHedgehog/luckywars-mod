"""Build original pixel reward borders and convert the user's supplied audio only.

No external downloads, composition, source-image rewrites or shader replacements.
Spin tails permit exact native resume despite sound packets having no seek field.
"""
from pathlib import Path
import argparse
import hashlib
import json
import math
import subprocess
import tempfile
import wave

import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw
from build_santofact_assets import protected, write

ROOT = Path(__file__).resolve().parents[1]
OVERLAY = ROOT / "resourcepack_template/updates/upgrader_reward_2026_12_27"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def ffmpeg(args):
    result = subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-v", "error", "-y", *args], capture_output=True)
    if result.returncode:
        raise RuntimeError("Audio conversion failed; original supplied files preserved")


def pcm(path, out):
    ffmpeg(["-i", str(path), "-map_metadata", "-1", "-ar", "48000", "-ac", "2", "-c:a", "pcm_s16le", str(out)])
    with wave.open(str(out)) as source:
        assert source.getnchannels() == 2 and source.getframerate() == 48000
        return np.frombuffer(source.readframes(source.getnframes()), "<i2").reshape(-1, 2).copy()


def save_pcm(path, samples):
    with wave.open(str(path), "wb") as out:
        out.setnchannels(2)
        out.setsampwidth(2)
        out.setframerate(48000)
        out.writeframes(samples.astype("<i2").tobytes())


def encode(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    ffmpeg(["-i", str(source), "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "5", str(target)])


def border():
    # Original 22px geometry: constant outer gold, circulating hot glint, offset
    # sparkles and a breathing inner edge. No Noita artwork/shader is imported.
    frames = []
    perimeter = ([(x, 0) for x in range(22)] + [(21, y) for y in range(1, 22)]
                 + [(x, 21) for x in range(20, -1, -1)] + [(0, y) for y in range(20, 0, -1)])
    for frame in range(24):
        tile = Image.new("RGBA", (22, 22))
        draw = ImageDraw.Draw(tile)
        pulse = .5 + .5 * math.sin(frame * math.tau / 12)
        draw.rectangle((0, 0, 21, 21), outline=(222, int(145 + pulse * 38), 21, 255))
        draw.rectangle((1, 1, 20, 20), outline=(255, 213, 80, int(30 + pulse * 70)))
        center = frame * len(perimeter) / 24
        for index, (x, y) in enumerate(perimeter):
            distance = abs((index - center + len(perimeter) / 2) % len(perimeter) - len(perimeter) / 2)
            if distance < 13:
                intensity = (1 - distance / 13) ** 2
                draw.point((x, y), fill=(255, int(185 + intensity * 70), int(25 + intensity * 230), 255))
        for phase, (x, y) in [(0, (3, 3)), (6, (18, 4)), (12, (18, 18)), (18, (4, 17))]:
            age = (frame - phase) % 24
            if age < 4:
                alpha = [130, 255, 220, 100][age]
                draw.point((x, y), fill=(255, 255, 225, alpha))
                if age in (1, 2):
                    for dx, dy in [(1, 0), (-1, 0), (0, 1), (0, -1)]:
                        draw.point((x + dx, y + dy), fill=(255, 232, 120, alpha))
        assert tile.getchannel("A").getbbox() == (0, 0, 22, 22)
        frames.append(tile)
    atlas = Image.new("RGBA", (6 * 22, 4 * 22))
    for i, tile in enumerate(frames):
        atlas.paste(tile, ((i % 6) * 22, (i // 6) * 22))
    path = OVERLAY / "assets/skywars2/textures/font/new_drop_reward.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(path)
    write(OVERLAY / "assets/skywars2/font/new_drop_reward.json", {"providers": [{
        "type": "bitmap", "file": "skywars2:font/new_drop_reward.png", "height": 22, "ascent": 16,
        "chars": ["".join(chr(0xE000 + row * 6 + col) for col in range(6)) for row in range(4)]}]})
    assert len({hashlib.sha256(tile.tobytes()).hexdigest() for tile in frames}) == 24
    return {"frames": 24, "size": [22, 22], "advance": 23, "cycleTicks": 48}


def audio(args, temporary):
    events = {"ui.new_drop.spin_tick": {"replace": True, "sounds": []}}
    report = {}
    sound_dir = OVERLAY / "assets/skywars2/sounds/ui/new_drop"
    for name, source in [("loss", args.loss), ("win", args.win)]:
        samples = pcm(source, temporary / (name + ".wav"))
        # Preserve the supplied short cues and their timing; only guard codec overshoot.
        gain = min(1., .85 * 32768 / max(1., float(np.abs(samples.astype(float)).max())))
        save_pcm(temporary / (name + "-safe.wav"), samples * gain)
        encode(temporary / (name + "-safe.wav"), sound_dir / (name + "_provided.ogg"))
        events["ui.new_drop." + name] = {"replace": True, "sounds": [{"name": f"skywars2:ui/new_drop/{name}_provided", "preload": True}]}
        report[name] = {"sourceSha256": sha(source), "seconds": len(samples) / 48000}
    raw = pcm(args.spin, temporary / "source-spin.wav").astype(float) / 32768
    energy = np.array([np.sqrt(np.mean(raw[i:i + 480] ** 2)) for i in range(0, len(raw), 480)])
    active = np.flatnonzero(energy > 10 ** (-48 / 20))
    if not len(active):
        raise ValueError("Provided roulette source is silent")
    start = max(0., active[0] * .01 - .025)
    end = min(len(raw) / 48000, (active[-1] + 1) * .01 + .025)
    report["spin"] = {"sourceSha256": sha(args.spin), "trimStart": start, "trimEnd": end, "versions": {}}
    for version, ticks in [(2, 100), (1, 40)]:
        duration = ticks / 20
        speed = (end - start) / duration
        remaining = speed
        tempo = []
        while remaining > 2:
            tempo.append("atempo=2")
            remaining /= 2
        tempo.append(f"atempo={remaining:.12g}")
        filtering = (f"atrim=start={start}:end={end},asetpts=PTS-STARTPTS," + ",".join(tempo)
                     + f",volume=-2dB,afade=t=in:d=0.005,afade=t=out:st={duration-.035}:d=0.035,"
                       f"apad,atrim=duration={duration}")
        processed = temporary / f"spin-{version}.wav"
        ffmpeg(["-i", str(args.spin), "-map_metadata", "-1", "-af", filtering,
                "-ar", "48000", "-ac", "2", "-c:a", "pcm_s16le", str(processed)])
        full = pcm(processed, temporary / "decoded.wav")
        assert len(full) == ticks * 2400
        for phase in range(ticks):
            samples = full[phase * 2400:].copy()
            if phase:
                fade = min(96, len(samples))
                samples[:fade] = (samples[:fade] * np.linspace(0, 1, fade)[:, None]).astype("<i2")
            tail = temporary / "tail.wav"
            save_pcm(tail, samples)
            name = f"spin_{version}_{phase}"
            encode(tail, sound_dir / (name + ".ogg"))
            # Lazy streaming keeps 140 seek variants from preloading decoded buffers.
            events[f"ui.new_drop.spin.{version}_{phase}"] = {"replace": True, "sounds": [{"name": f"skywars2:ui/new_drop/{name}", "stream": True}]}
        report["spin"]["versions"][str(version)] = {"seconds": duration, "tempo": speed, "seekTails": ticks}
        print(f"Converted roulette version {version}: {duration}s, {ticks} native seek tails", flush=True)
    write(OVERLAY / "assets/skywars2/sounds.json", events)
    return report, events


def merge(pack, events):
    before = protected(pack)
    pngs = {p.relative_to(pack).as_posix(): sha(p) for p in (pack / "assets").rglob("*.png")}
    sounds = pack / "assets/skywars2/sounds.json"
    existing = json.loads(sounds.read_text(encoding="utf-8-sig"))
    old = dict(existing)
    for key, value in events.items():
        if key in existing and not key.startswith("ui.new_drop.") and existing[key] != value:
            raise RuntimeError("Preserve unrelated sound event: " + key)
        existing[key] = value
    # Keep authored members and Unicode escapes; no font JSON or shaders are rewritten.
    write(sounds, existing)
    for path in (OVERLAY / "assets").rglob("*"):
        if not path.is_file() or path.relative_to(OVERLAY).as_posix() == "assets/skywars2/sounds.json":
            continue
        target = pack / path.relative_to(OVERLAY)
        if target.exists() and target.suffix in {".png", ".json"} and target.read_bytes() != path.read_bytes():
            raise RuntimeError("Preserve differing authored reward visual: " + str(target))
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(path.read_bytes())
    after = protected(pack)
    assert all(after.get(name) == digest for name, digest in before.items())
    assert all(sha(pack / name) == digest for name, digest in pngs.items())
    assert all(existing[key] == value for key, value in old.items() if key not in events)
    return {"preservedFontsAndShaders": len(before), "preservedExistingPngs": len(pngs),
            "preservedUnrelatedSoundEvents": len([key for key in old if key not in events])}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("loss", "win", "spin", "pack", "report"):
        parser.add_argument("--" + name, type=Path, required=True)
    args = parser.parse_args()
    from check_santofacts_native import low_priority
    low_priority()
    sources = {name: sha(getattr(args, name)) for name in ("loss", "win", "spin")}
    report = {"border": border()}
    with tempfile.TemporaryDirectory(prefix="luckywars-upgrader-") as temporary:
        report["audio"], events = audio(args, Path(temporary))
        # Decode real compressed deliveries, checking both channels and encoded timing.
        for name, expected in [("loss_provided", report["audio"]["loss"]["seconds"]),
                               ("win_provided", report["audio"]["win"]["seconds"]),
                               ("spin_2_0", 5), ("spin_2_37", 3.15), ("spin_1_0", 2)]:
            samples = pcm(OVERLAY / f"assets/skywars2/sounds/ui/new_drop/{name}.ogg", Path(temporary) / "check.wav")
            assert abs(len(samples) / 48000 - expected) < .015
            assert np.abs(samples.astype(float)).max() < 32700
            assert np.all(np.sqrt(np.mean(samples.astype(float) ** 2, axis=0)) > 1)
    report["pack"] = merge(args.pack, events)
    assert sources == {name: sha(getattr(args, name)) for name in sources}
    write(args.report, report)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()

"""Build the shared animated Santa postfix sprite from the supplied Telegram video."""
from pathlib import Path
import argparse
import hashlib
import re
import subprocess

import imageio_ffmpeg as ffmpeg
import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import gaussian_filter

ASSETS = Path(__file__).resolve().parents[1] / "resourcepack_template/updates/suffix_30_2026_12_28/assets/skywars2"
# Each run references a pose. Indices are in presentation order, not a nominal FPS.
POSES = [(0, 0), (6, 1), (9, 2), (11, 3), (12, 0),
         (24, 1), (26, 2), (27, 0), (29, 1), (30, 2), (32, 3), (33, 0),
         (41, 1), (42, 2), (44, 4), (45, 5), (51, 6), (53, 7), (54, 4),
         (56, 5), (57, 7), (59, 4), (60, 5), (66, 6), (68, 7), (69, 8)]


def decode(video):
    if hashlib.sha256(video.read_bytes()).hexdigest() != '7984cc87e52701565cb4df20d413f7b291b4ed5914f4b31def07631bf5e83411':
        raise ValueError("This crop, matte and pose list are for the original 308x320 clip only")
    log = subprocess.run([ffmpeg.get_ffmpeg_exe(), '-i', str(video), '-vf', 'showinfo',
                          '-fps_mode', 'passthrough', '-f', 'null', '-'], capture_output=True, check=True).stderr.decode()
    timing = re.findall(r'pts_time:([\d.]+)\s+duration:\s*\d+ duration_time:([\d.]+)', log)
    stamps = [round(1000 * float(t)) for t, _ in timing] + [round(1000 * sum(map(float, timing[-1])))]
    stream = ffmpeg.read_frames(str(video), pix_fmt='rgb24', output_params=['-fps_mode', 'passthrough'])
    meta = next(stream)
    frames = np.stack([np.frombuffer(frame, np.uint8).reshape((320, 308, 3))[19:112, 92:185] for frame in stream])
    assert meta['size'] == (308, 320) and len(frames) == len(timing) == 70 and stamps[-1] == 4610
    return frames.astype(np.float32), stamps


def matte():
    # The outer contour never moves. Trace it, including both paws, the gap
    # beneath the chin and the inside of the raised sleeve. No white colour key.
    contour = [(0,65.8),(3,66.1),(6.1,68),(10,71),(12,67.5),(14,62),(14,61.1),(5,63.2),
               (9.5,55.8),(6,52.8),(1.2,50.2),(9.5,48.5),(8.3,42.4),(3.1,43.2),(6.4,39.8),
               (4.6,30),(3.3,21),(3.3,8.5),(4.4,6.9),(6.4,7),(27,15),(32.4,18.3),
               (39.5,11.8),(40.5,17.4),(49,13.3),(57,11.1),(66,9),(60,16.9),(63.4,16.3),
               (77.4,5.6),(79.5,4.7),(81.5,5.9),(82.9,11.1),(85.1,9.7),(87.4,6),(90,4.1),(93,3.8),
               (93,93),(0,93)]
    scale = 8
    alpha = Image.new("L", (93*scale, 93*scale))
    draw = ImageDraw.Draw(alpha)
    draw.polygon([(round(x*scale),round(y*scale)) for x,y in contour], 255)
    draw.polygon([(x*scale,y*scale) for x,y in [(10,74),(14,69),(19,73),(25,79),(19,86),(11,89),(14,84),(15,79)]], 0)
    return alpha.resize((93,93), Image.Resampling.LANCZOS)


def atlas(frames):
    base = np.median(frames, axis=0)
    poses = np.repeat([p for _,p in POSES], np.diff([n for n,_ in POSES]+[len(frames)]))
    # Pool repeats across the whole clip and pin the stationary contour to one
    # reference, preventing brightness pumping from H.264 block quantisation.
    y,x = np.ogrid[:93,:93]
    face = gaussian_filter(((x>=21)&(x<78)&(y>=35)&(y<73)).astype('f'),1.4)[:,:,None]
    sheet = Image.new('RGBA', (240,240))
    alpha = matte()
    for pose in range(9):
        patch = np.median(frames[poses==pose],axis=0)
        rgb = base + face * (patch-base)
        lum = rgb.mean(axis=2,keepdims=True)
        chroma = gaussian_filter(rgb-lum,(.65,.65,0))
        light = np.interp(lum,[0,35,75,120,168,198,228,248,255],[0,20,45,91,157,191,230,251,255])
        ink = lum-gaussian_filter(lum,(.88,.88,0))
        rgb = light+ink*.63+chroma*[1.23,1.35,1.38]
        frame = Image.fromarray(rgb.clip(0,255).astype('uint8'))
        frame.putalpha(alpha)
        sheet.paste(frame.resize((80,80),Image.Resampling.LANCZOS),(pose%3*80,pose//3*80))
    return sheet


def shader(stamps):
    # Both font and inventory use the same presentation timestamps. There is
    # no rounding of the 4.610 s cycle to a whole number of game ticks.
    lines = ["// Telegram source timing in milliseconds. One shared 3 by 3 sprite.",
             "vec2 igorOffset(float gameTime) {",
             "    float t = mod(gameTime * 1200000.0, " + str(stamps[-1]) + ".0);",
             "    int pose ="]
    for i,(_,pose) in enumerate(POSES[:-1]):
        lines.append(f"        t < {stamps[POSES[i+1][0]]}.0 ? {pose} :")
    lines += [f"        {POSES[-1][1]};", "    return vec2(pose % 3, pose / 3) * 80.0;", "}", ""]
    return "\n".join(lines)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('video', type=Path)
    frames, stamps = decode(parser.parse_args().video)
    texture = ASSETS/'textures/item/new_year_suffix_30.png'
    code = ASSETS/'shaders/include/igor.glsl'
    texture.parent.mkdir(exist_ok=True,parents=True)
    code.parent.mkdir(exist_ok=True,parents=True)
    atlas(frames).save(texture,optimize=True)
    code.write_text(shader(stamps),encoding="utf-8")

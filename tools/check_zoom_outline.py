"""Compare zoom and outline shaders with a known-good pack on the same GPU.

Run with a Python environment containing numpy and moderngl. Arguments are pack
roots (or their assets directories), not archives. Uses offscreen OpenGL 3.3.
GPU timestamps measure only these passes, never whole-game FPS.
"""

from pathlib import Path
import argparse, re, struct, statistics, json
from check_santofacts_native import low_priority
import numpy as np
import moderngl as m


def assets(tree):
    return tree if tree.name == "assets" else tree / "assets"


sobel = "minecraft/shaders/post/entity_sobel.fsh"
scope = "lbc/shaders/post/zoom.fsh"


def expand(path, mod=False):
    base = after if mod and (after / path).exists() else before
    src = (base / path).read_text("utf8")
    return re.sub(
        r"#include\s+<([\w]+):([^>]+)>",
        lambda e: expand(e[1] + "/shaders/include/" + e[2], mod),
        src,
    )


vert = """#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) out vec2 texCoord;
void main(){
    texCoord=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));
    gl_Position=vec4(texCoord*2.0-1.0,0.0,1.0);
}
"""


def render(ctx, prog, width, height, case, rounds=9):
    w, h = width, height
    inputs = []

    def tex(size, data):
        im = ctx.texture(size, 4, data)
        im.filter = (m.NEAREST, m.NEAREST)
        im.repeat_x = False
        im.repeat_y = False
        inputs.append(im)

    def buf(slot, *vals):
        b = ctx.buffer(struct.pack("<" + "f" * len(vals), *vals))
        b.bind_to_uniform_block(slot)
        inputs.append(b)

    target = ctx.texture((w, h), 4)
    fb = ctx.framebuffer([target])
    fb.use()
    for program in prog:
        program["InSampler"] = 0
        program["SamplerInfo"].binding = 0
    if isinstance(case, tuple):
        style, fov, t = case
        buf(0, w, h, w, h, 1, 1, 1, 1)
        buf(1, 1, 1, style, fov)
        for program in prog:
            program["AnimationSampler"] = 1
            program["BlurSampler"] = 2
            program["ZoomConfig"].binding = 1
        tex((w, h), bytes([8, 162, 210, 255]) * (w * h))
        inputs[-1].use(0)
        tex((1, 1), struct.pack("<f", t))
        inputs[-1].use(1)
        tex((1, 1), bytes([122, 30, 76, 255]))
        inputs[-1].use(2)
    else:
        buf(0, w, h, w, h)
        pixels = np.zeros((h, w, 4), dtype="u1")
        pixels[:, :, :3] = [231, 83, 19]
        if case == "tags":
            pixels[:, :, :] = np.random.default_rng(42).integers(
                0, 256, (h, w, 4), dtype="u1"
            )
            pixels[0, -1, :] = [83, 85, 78, 0]
        elif case > 0:
            pixels[:, : int(w * case), 3] = 255
        tex((w, h), pixels.tobytes())
        inputs[-1].use(0)
    draws = [ctx.vertex_array(p, []) for p in prog]

    def draw(n):
        draws[n].render(m.TRIANGLES, vertices=3)

    data = []
    for i in [0, 1]:
        draw(i)
        ctx.finish()
        data.append(fb.read(components=4, alignment=1))
    diff = np.abs(
        np.frombuffer(data[0], "u1").astype("i2") - np.frombuffer(data[1], "u1")
    )
    times = [[], []]
    for k in range(rounds):
        for i in [0, 1] if k % 2 == 0 else [1, 0]:
            q = ctx.query(time=True)
            with q:
                draw(i)
            delta = q.elapsed / 1000000
            times[i].append(delta)
    for v in [*draws, *inputs, fb, target]:
        v.release()
    assert ctx.error == "GL_NO_ERROR"
    return dict(
        size=(w, h),
        case=case,
        medianMs=[round(statistics.median(t), 4) if t else 0 for t in times],
        changed=int(np.count_nonzero(diff)),
        maxDelta=int(diff.max()),
        raw=times,
    )


if __name__ == "__main__":
    low_priority()
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("baseline", type=Path)
    ap.add_argument("candidate", type=Path)
    ap.add_argument("--results", type=Path)
    args = ap.parse_args()
    before = assets(args.baseline)
    after = assets(args.candidate)
    for path in (scope, sobel):
        if not (after / path).is_file():
            ap.error(f"Missing candidate {after / path}")
    gl = m.create_standalone_context(require=330)
    print(gl.info["GL_RENDERER"], gl.info["GL_VERSION"], flush=True)
    rows = []
    for path, cases in [
        (sobel, [0, 0.05, 0.5, 1, "tags"]),
        (
            scope,
            [
                (0, 70.0, 1.0),
                (1, 70.0, 1.0),
                (1, 23.0, 1.0),
                (1, 7.0, 1.0),
                (1, 7.0, 0.3),
            ],
        ),
    ]:
        prog = [
            gl.program(vertex_shader=vert, fragment_shader=expand(path, mod))
            for mod in (False, True)
        ]
        for case in cases:
            stat = render(gl, prog, 1920, 1080, case, 17)
            print(case, stat["medianMs"], stat["changed"], stat["maxDelta"], flush=True)
            rows.append(stat)
        for size in [
            (321, 241),
            (854, 480),
            (1279, 719),
            (1366, 768),
            (1919, 1001),
            (1024, 1333),
            (2560, 1440),
        ]:
            tests = (
                cases
                if path == sobel
                else (
                    [
                        (1, fov, t)
                        for fov in [1, 6, 15, 28, 58, 87, 174]
                        for t in [0.14, 0.58, 1.0]
                    ]
                    + [(0, 70, t) for t in [0.25, 0.61, 1.0]]
                )
            )
            for case in tests:
                stat = render(gl, prog, *size, case, 0)
                rows.append(stat)
                if stat["changed"]:
                    print(stat, flush=True)
            print(path, size, "done", flush=True)
        for p in prog:
            p.release()
    if args.results:
        args.results.write_text(json.dumps(rows, indent=2), encoding="utf8")
    gl.release()
    assert not any(row["changed"] for row in rows)
    print("Exact", len(rows))

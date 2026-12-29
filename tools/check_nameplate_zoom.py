"""Offscreen GPU regression for the rotated nameplate sprite at extreme zoom."""
import argparse
from pathlib import Path
import re
from zipfile import ZipFile

import moderngl
import numpy as np


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--client", type=Path, required=True)
    parser.add_argument("--pack", type=Path, required=True)
    args = parser.parse_args()
    assets = args.pack / "assets"
    ctx = moderngl.create_standalone_context(require=330)
    target = ctx.simple_framebuffer((480, 270), components=4)
    target.use()
    atlas = ctx.texture((256, 256), 4, b"\xff" * 256 * 256 * 4)
    atlas.use(0)
    light = ctx.texture((16, 16), 4, b"\xff" * 1024)
    light.use(2)
    vertices = ctx.buffer(reserve=4 * 9 * 4)
    uv2 = ctx.buffer(np.full(8, 240, dtype="i4").tobytes())
    eye = np.eye(4, dtype="f4")
    flat = eye.ravel().tolist()

    def include(match):
        ns, key = match.groups()
        path = f"{ns}/shaders/include/{key}"
        if ns == "minecraft":
            return client.read("assets/" + path).decode()
        return (assets / path).read_text("utf-8")

    def shader(extension):
        source = (assets / f"minecraft/shaders/core/text.{extension}").read_text("utf-8")
        source = re.sub(r"#include <(\w+):([^>]+)>", include, source)
        return source.replace("#version 330", "#version 330\n#define " + mode)

    def draw(height, angle, u, v, glyph):
        matrix = eye.copy()
        matrix[0, 0], matrix[1, 1] = height * 8 / 480, height * 8 / 270
        buffers["Projection"].write(matrix.tobytes())
        c, s = np.cos(angle), np.sin(angle)
        points = []
        for x, y in ((0, 0), (1, 0), (0, 1), (1, 1)):
            dx, dy = (x - .51) * 1.25, (y - .42) * (.2 if glyph else .25)
            # The black glyph control has the same atlas footprint as the plate.
            points.append([c*dx+s*dy, c*dy-s*dx, 0, 0, 0, 0, .25,
                           (u+.01+4.98*y)/256, (v+.01+7.98*x)/256])
        vertices.write(np.array(points, dtype="f4").tobytes())
        target.clear()
        vao.render(moderngl.TRIANGLE_STRIP)
        alpha = np.frombuffer(target.read(components=4), dtype=np.uint8)[3::4]
        assert bool(alpha.any()) == glyph, (mode, height, angle, u, v, glyph, np.count_nonzero(alpha))

    count = 0
    with ZipFile(args.client) as client:
        for mode in ("TEST_WORLD", "IS_SEE_THROUGH"):
            program = ctx.program(vertex_shader=shader("vsh"), fragment_shader=shader("fsh"))
            buffers = {}
            for binding, (name, values) in enumerate([
                ("Projection", flat), ("DynamicTransforms", flat*2+[1]*4+[0]*4),
                ("Globals", [0]*12), ("Fog", [0,0,0,1,100,200,100,200,100,100,0,0])
            ]):
                if name in program:
                    program[name].binding = binding
                    buffers[name] = ctx.buffer(np.array(values, dtype="f4").tobytes())
                    buffers[name].bind_to_uniform_block(binding)
            attributes = [(vertices, "3f 4f 2f", "Position", "Color", "UV0")]
            if mode == "TEST_WORLD":
                program["Sampler2"].value = 2
                attributes.append((uv2, "2i", "UV2"))
            vao = ctx.vertex_array(program, attributes)
            for height in (140, 320, 640, 1024, 2048, 4096, 8192, 16500, 32768, 65536):
                for angle in (0, .12):
                    for u, v in ((0, 0), (17, 9), (230, 240)):
                        draw(height, angle, u, v, False)
                        draw(height, angle, u, v, True)
                        count += 1
    print(ctx.info["GL_RENDERER"], "PASS", count, "plates and black glyph controls")


if __name__ == "__main__":
    main()

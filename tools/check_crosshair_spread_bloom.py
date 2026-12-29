"""GPU regression for Minecraft 26.3's active spread+bloom pass followed by the GUI INVERT sprite."""
import argparse
import io
import math
import re
import struct
from pathlib import Path
from zipfile import ZipFile

import moderngl as gl
import numpy as np
from PIL import Image

from check_timestop_shaderc import limit_resources


ROOT = Path(__file__).resolve().parents[1]
GUI = 'minecraft/shaders/core/position_tex_color'
POST = 'lbc/shaders/post/spread_bloom'


def main():
    limit_resources()
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, required=True)
    parser.add_argument('--overlay', type=Path)
    parser.add_argument('--preview', type=Path, help='Store magnified GPU readbacks of the test crosshairs')
    args = parser.parse_args()
    paths = (args.overlay, args.pack) if args.overlay else (args.pack,)

    def shader(name):
        source = next(p / 'assets' / name for p in paths if (p / 'assets' / name).is_file()).read_text()

        def expand(match):
            namespace, path = match[1].split(':', 1)
            return shader(f'{namespace}/shaders/include/{path}')

        return re.sub(r'^\s*#include\s+<([^>]+)>\s*$', expand, source, flags=re.M).replace(
            'gl_VertexIndex', 'gl_VertexID')

    ctx = gl.create_standalone_context(require=330)
    print(ctx.info['GL_RENDERER'], flush=True)
    post, gui = [ctx.program(vertex_shader=shader(path + '.vsh'), fragment_shader=shader(path + '.fsh'))
                 for path in (POST, GUI)]
    triangle = ctx.vertex_array(post, [])
    empty = ctx.texture((1, 1), 4, bytes(4))
    blit = ctx.buffer(struct.pack('8f', 1, 1, 1, 1, 0, 1, 0, 0))
    post['BlitConfig'].binding = 3
    blit.bind_to_uniform_block(3)

    sprite = 'assets/minecraft/textures/gui/sprites/hud/crosshair.png'
    with ZipFile(next((ROOT / '.gradle/loom-cache/minecraftMaven').rglob('*26.3.jar'))) as jar:
        image = Image.open(io.BytesIO(jar.read(sprite))).convert('RGBA')
        vanilla = ctx.program(vertex_shader=jar.read('assets/'+GUI+'.vsh').decode(),
                              fragment_shader=jar.read('assets/'+GUI+'.fsh').decode())
    assert not (args.pack / sprite).exists(), 'Expected unmodified native sprite'
    atlas = ctx.texture((32, 32), 4, bytes(32*32*4))
    atlas.write(image.tobytes(), viewport=(5, 9, 15, 15))
    atlas.filter = (gl.NEAREST, gl.NEAREST)
    dynamic = ctx.buffer(np.array([*np.eye(4).flat, *np.eye(4).flat, 1, 1, 1, 1, 0, 0, 0, 0], dtype='f4'))
    projection, globals_ = ctx.buffer(reserve=64), ctx.buffer(bytes(48))
    for i, (name, buffer) in enumerate((('DynamicTransforms', dynamic), ('Projection', projection), ('Globals', globals_))):
        for program in (gui, vanilla):
            if name in program:
                program[name].binding = i
        buffer.bind_to_uniform_block(i)

    def sprite_pass(w, h, scale, phase, program=gui):
        # Vanilla GUI uses ceil(framebuffer / scale) for the HUD anchor, but fractional projection.
        left, top = ((math.ceil(n / scale)-15)//2 for n in (w, h))
        matrix = np.eye(4, dtype='f4')
        matrix[0, 0], matrix[1, 1] = 2*scale/w, -2*scale/h
        matrix[0, 3], matrix[1, 3] = -1, 1
        projection.write(matrix.T.tobytes())
        globals_.write(struct.pack('2f', w, h), offset=32)
        vertices = np.zeros((phase + 4, 9), dtype='f4')
        for i, (x, y) in enumerate(((0, 0), (0, 15), (15, 15), (15, 0))):
            vertices[phase+i] = (left+x, top+y, 0, (5+x)/32, (9+y)/32, 1, 1, 1, 1)
        vbo = ctx.buffer(vertices)
        ibo = ctx.buffer(np.array([0, 1, 2, 2, 3, 0], dtype='u4') + phase)
        vao = ctx.vertex_array(program, [(vbo, '3f 2f 4f', 'Position', 'UV0', 'Color')], index_buffer=ibo)
        atlas.use(0)
        program['Sampler0'].value = 0
        ctx.enable(gl.BLEND)
        ctx.blend_func = gl.ONE_MINUS_DST_COLOR, gl.ONE_MINUS_SRC_COLOR, gl.ONE, gl.ZERO
        vao.render()
        ctx.disable(gl.BLEND)
        for item in (vao, ibo, vbo):
            item.release()

    count = 0
    previews = []
    for w, h in ((640, 359), (854, 480), (1366, 768), (1919, 1079), (1920, 1080), (2560, 1441), (3840, 2160)):
        base = (33, 105, 217)
        # Only the central 320x320 is needed. Retain the actual viewport and shader
        # textureSize while avoiding a full CPU framebuffer and unused depth target.
        center = ctx.texture((320, 320), 4)
        scene = ctx.framebuffer([center])
        color = ctx.texture((w, h), 4)
        color.filter = (gl.NEAREST, gl.NEAREST)
        telemetry = ctx.texture((w, h), 4)
        telemetry.write(bytes(57*4), viewport=(0, h-59, 57, 1))
        auto = max(1, min(w // 320, h // 240))
        maximum = auto + auto % 2
        crop = (w//2-160, h//2-160, 320, 320)
        y, x = np.ogrid[:320, :320]
        x, y = x+crop[0], y+crop[1]
        dx, dy = abs(x+.5-w/2), abs(y+.5-h/2)
        scene.use()
        color.write(bytes((*base, 255)) * (320*320), viewport=crop)
        ctx.viewport = (-crop[0], -crop[1], w, h)
        for scale in range(1, maximum+1):
            scene.clear(*(value/255 for value in base), 1)
            sprite_pass(w, h, scale, 0, vanilla)
            reference = np.frombuffer(scene.read(components=3, alignment=1), dtype='u1').reshape(320,320,3)
            native = np.any(reference != base, axis=2)
            assert native.sum() == 17 * scale * scale
            row = []
            for phase, (angle, zoom) in enumerate(((None, 1), (0, 1), (.5, 1), (1, 1), (1, 2), (1, 4), (.25, 16))):
                header = bytearray(57*4)
                fy = zoom / math.tan(math.radians(35))
                if angle is not None:
                    fields = [0,0,0,angle,0,0,0,1,0,0,0,0,fy*h/w,fy,0,0,1,1,0,0,0,1,0]
                    for i, value in enumerate(fields):
                        a, b, c, d = struct.pack('<f', value)
                        header[8*i:8*i+8] = bytes([a,b,201,255,c,d,202,255])
                    header[-4:] = bytes((83, 80, 82, 255))
                telemetry.write(header, viewport=(0, 58, 57, 1))
                for i, (name, texture) in enumerate((('Diffuse', color), ('Bloom', empty), ('Outline', telemetry))):
                    texture.use(i)
                    post[name+'Sampler'].value = i
                triangle.render(vertices=3)
                sprite_pass(w, h, scale, phase % 4)
                actual = np.frombuffer(scene.read(components=3, alignment=1), dtype='u1').reshape(320,320,3)
                expected = reference.copy()
                if angle:
                    tip = math.floor(math.tan(math.radians(angle))*fy*h/2+.5)
                    bar_x = (x == w//2-tip) | (x == (w-1)//2+tip)
                    bar_y = (y == h//2-tip) | (y == (h-1)//2+tip)
                    marks = (bar_x & (dy < maximum+4)) | (bar_y & (dx < maximum+4))
                    marks &= (x >= w//2-tip) & (x <= (w-1)//2+tip) & (y >= h//2-tip) & (y <= (h-1)//2+tip)
                    marks &= ((dx >= maximum+1) & (dy >= maximum+1)) | (np.maximum(dx, dy) >= maximum*5+1)
                    assert not np.any(marks & native)
                    expected[marks] = 255-np.array(base)
                    if maximum + 2 <= tip < 159:
                        assert np.any(marks & bar_x) and np.any(marks & bar_y)
                mismatch = np.count_nonzero(np.any(actual != expected, axis=2))
                assert not mismatch, (w, h, scale, angle, zoom, mismatch)
                if args.preview and w == 1920 and phase in (0, 2, 3, 4):
                    row.append(actual[119:201,119:201])
                count += 1
            if row:
                previews.append(np.hstack(row))
        print(f'PASS {w}x{h}', flush=True)
        for item in (scene, center, color, telemetry):
            item.release()
    if previews:
        pixels = np.vstack(previews)
        Image.fromarray(pixels.repeat(3, axis=0).repeat(3, axis=1)).save(args.preview)
    print(f'PASS {count} GPU reticle masks, including inactive, GUI scales, 1x/2x/4x/16x FOV zoom')


if __name__ == '__main__':
    main()

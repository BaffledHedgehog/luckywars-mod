"""GPU regression for Minecraft 26.3 outline → spread+bloom → GUI INVERT passes."""
import argparse
import io
import json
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
OUTLINE = 'minecraft/shaders/core/rendertype_outline'


def main():
    limit_resources()
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, required=True)
    parser.add_argument('--overlay', type=Path)
    parser.add_argument('--preview', type=Path, help='Store magnified GPU readbacks of the test crosshairs')
    args = parser.parse_args()
    paths = (args.overlay, args.pack) if args.overlay else (args.pack,)

    def asset(name):
        return next((p / 'assets' / name for p in paths if (p / 'assets' / name).is_file()), None)

    def shader(name):
        path = asset(name)
        source = path.read_text() if path else jar.read('assets/' + name).decode()

        def expand(match):
            namespace, path = match[1].split(':', 1)
            return shader(f'{namespace}/shaders/include/{path}')

        return re.sub(r'^\s*#include\s+<([^>]+)>\s*$', expand, source, flags=re.M).replace(
            'gl_VertexIndex', 'gl_VertexID')

    ctx = gl.create_standalone_context(require=330)
    print(ctx.info['GL_RENDERER'], flush=True)
    with ZipFile(next((ROOT / '.gradle/loom-cache/minecraftMaven').rglob('*26.3.jar'))) as jar:
        post, gui, outline = [ctx.program(vertex_shader=shader(path + '.vsh'), fragment_shader=shader(path + '.fsh'))
                              for path in (POST, GUI, OUTLINE)]
        sprite = 'minecraft/textures/gui/sprites/hud/crosshair.png'
        image = Image.open(io.BytesIO(jar.read('assets/' + sprite))).convert('RGBA')
        indicators = {}
        for state in ('full', 'background', 'progress'):
            name = sprite.replace('.png', '_attack_indicator_' + state + '.png')
            assert not asset(name), 'Expected unmodified native attack indicator'
            indicators[state] = Image.open(io.BytesIO(jar.read('assets/' + name))).convert('RGBA')
        vanilla = ctx.program(vertex_shader=jar.read('assets/'+GUI+'.vsh').decode(),
                              fragment_shader=jar.read('assets/'+GUI+'.fsh').decode())
    assert not asset(sprite), 'Expected unmodified native sprite'
    triangle = ctx.vertex_array(post, [])
    empty = ctx.texture((1, 1), 4, bytes(4))
    blit = ctx.buffer(struct.pack('8f', 1, 1, 1, 1, 0, 1, 0, 0))
    post['BlitConfig'].binding = 3
    blit.bind_to_uniform_block(3)

    atlas = ctx.texture((32, 32), 4, bytes(32*32*4))
    atlas.write(image.tobytes(), viewport=(5, 9, 15, 15))
    atlas.filter = (gl.NEAREST, gl.NEAREST)
    attack = ctx.texture((32, 32), 4, bytes(32*32*4))
    for i, indicator in enumerate(indicators.values()):
        attack.write(indicator.tobytes(), viewport=(0, (0, 16, 20)[i], *indicator.size))
    attack.filter = (gl.NEAREST, gl.NEAREST)
    dynamic = ctx.buffer(np.array([*np.eye(4).flat, *np.eye(4).flat, 1, 1, 1, 1, 0, 0, 0, 0], dtype='f4'))
    projection, globals_ = ctx.buffer(reserve=64), ctx.buffer(bytes(48))
    for i, (name, buffer) in enumerate((('DynamicTransforms', dynamic), ('Projection', projection), ('Globals', globals_))):
        for program in (gui, vanilla, outline):
            if name in program:
                program[name].binding = i
        buffer.bind_to_uniform_block(i)

    # Render the 57 reference faces sent by WeaponSpreadVisuals through the
    # live outline shaders. Do not synthesize telemetry in the post pass.
    elements = json.loads(asset('lbc/models/item/black_hole_small.json').read_text())['elements']
    marker = Image.open(asset('lbc/textures/item/zone_border.png')).convert('RGBA')
    marker_texture = ctx.texture(marker.size, 4, marker.tobytes())
    vertices = np.zeros((len(elements), 4, 9), dtype='f4')
    for i, element in enumerate(elements):
        x, y, z = element['from']
        x1, y1, z1 = element['to']
        vertices[i,:,:3] = ((x,y1,z), (x1,y1,z), (x1,y1,z1), (x,y1,z1))
        vertices[i,:,3:7] = np.array([213,118,0,255])/255
        vertices[i,:,7:] = np.array(element['faces']['up']['uv'][:2])/16
    vertices[:,:,:3] = (vertices[:,:,:3] - 8)/16
    faces = ctx.buffer(reserve=vertices.nbytes)
    indices = np.arange(len(elements), dtype='u4')[:,None]*4 + np.array([0,1,2,2,3,0], dtype='u4')
    mesh = ctx.vertex_array(outline, [(faces, '3f 4f 2f', 'Position', 'Color', 'UV0')],
                            index_buffer=ctx.buffer(indices))

    def marker_pass(w, h, angle, mode, fy):
        mask.use()
        mask.clear(viewport=(0, 58, 57, 1))
        if angle is None:
            return
        scaled = vertices.copy()
        scaled[:,:,:3] *= (angle, mode, 1)
        scaled[:,:,2] -= .5
        faces.write(scaled)
        projection.write(np.diag(np.array([fy*h/w, fy, 1, 1], dtype='f4')))
        marker_texture.use(0)
        outline['Sampler0'].value = 0
        mesh.render()

    def sprite_pass(w, h, scale, phase, program=gui, state=None):
        # Vanilla GUI uses ceil(framebuffer / scale) for the HUD anchor, but fractional projection.
        gw, gh = (math.ceil(n / scale) for n in (w, h))
        if state is None:
            left, top, sx, sy, u, v = (gw-15)//2, (gh-15)//2, 15, 15, 5, 9
        else:
            left, top, u, v = gw//2-8, gh//2+9, 0, {'full':0, 'background':16, 'progress':20}[state]
            sx, sy = (9,4) if state == 'progress' else indicators[state].size
        matrix = np.eye(4, dtype='f4')
        matrix[0, 0], matrix[1, 1] = 2*scale/w, -2*scale/h
        matrix[0, 3], matrix[1, 3] = -1, 1
        projection.write(matrix.T.tobytes())
        globals_.write(struct.pack('2f', w, h), offset=32)
        vertices = np.zeros((phase + 4, 9), dtype='f4')
        for i, (x, y) in enumerate(((0, 0), (0, sy), (sx, sy), (sx, 0))):
            vertices[phase+i] = (left+x, top+y, 0, (u+x)/32, (v+y)/32, 1, 1, 1, 1)
        vbo = ctx.buffer(vertices)
        ibo = ctx.buffer(np.array([0, 1, 2, 2, 3, 0], dtype='u4') + phase)
        vao = ctx.vertex_array(program, [(vbo, '3f 2f 4f', 'Position', 'UV0', 'Color')], index_buffer=ibo)
        (atlas if state is None else attack).use(0)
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
        mask = ctx.framebuffer([telemetry])
        telemetry.write(bytes(57*4), viewport=(0, h-59, 57, 1))
        auto = max(1, min(w // 320, h // 240))
        maximum = auto + auto % 2
        crop = (w//2-160, h//2-160, 320, 320)
        y, x = np.ogrid[:320, :320]
        x, y = x+crop[0], y+crop[1]
        dx, dy = abs(x-(w-1)//2), abs(y-h//2)
        scene.use()
        color.write(bytes((*base, 255)) * (320*320), viewport=crop)
        ctx.viewport = (-crop[0], -crop[1], w, h)
        natives = {}
        guard = 0
        for scale in range(1, maximum+1):
            scene.clear(*(value/255 for value in base), 1)
            sprite_pass(w, h, scale, 0, vanilla)
            reference = np.frombuffer(scene.read(components=3, alignment=1), dtype='u1').reshape(320,320,3)
            native = np.any(reference != base, axis=2)
            assert native.sum() == 17 * scale * scale
            guard = max(guard, np.maximum(dx, dy)[native].max())
            natives[scale] = reference, native
        for scale, (reference, native) in natives.items():
            row = []
            vanilla_angle = math.degrees(math.asin(math.sqrt(3) * .0172275))
            for phase, (angle, zoom) in enumerate(((None, 1), (0, 1), (.5, 1), (1, 1), (1, 2), (1, 4),
                                                    (.25, 16), (vanilla_angle, 1), (5, 1), (12, 1))):
                fy = zoom / math.tan(math.radians(35))
                mode = 2 if angle == 5 else 1
                marker_pass(w, h, angle, mode, fy)
                scene.use()
                for i, (name, texture) in enumerate((('Diffuse', color), ('Bloom', empty), ('Outline', telemetry))):
                    texture.use(i)
                    post[name+'Sampler'].value = i
                triangle.render(vertices=3)
                sprite_pass(w, h, scale, phase % 4)
                actual = np.frombuffer(scene.read(components=3, alignment=1), dtype='u1').reshape(320,320,3)
                expected = reference.copy()
                if angle:
                    rx = math.tan(math.radians(angle))*fy*h/2
                    ry = rx/math.cos(math.radians(angle)) if mode == 2 else rx
                    tx, ty = math.floor(rx+.5), math.floor(ry+.5)
                    length = min(tx-guard-1, ty-guard-1, 2*maximum+2)
                    if length >= 2:
                        marks = ((dy == 0) & (dx > tx-length) & (dx <= tx)) | (
                                 (dx == 0) & (dy > ty-length) & (dy <= ty))
                        assert not np.any(marks & native)
                        expected[marks] = 255-np.array(base)
                changed = np.any(actual != reference, axis=2)
                assert not np.any(changed & (dx != 0) & (dy != 0)), ('corner fragments',w,h,scale,angle,zoom)
                mismatch = np.count_nonzero(np.any(actual != expected, axis=2))
                assert not mismatch, (w, h, scale, angle, zoom, mismatch)
                if args.preview and w == 1920 and phase in (0, 2, 7, 4, 5):
                    row.append(actual[100:220,100:220])
                if phase in (0, 7, 8):
                    source = scene.read(components=4, alignment=1)
                    for states in (('full',), ('background','progress')):
                        results = []
                        for program in (vanilla, gui):
                            center.write(source)
                            for state in states:
                                sprite_pass(w, h, scale, 0, program, state)
                            results.append(scene.read(components=4, alignment=1))
                        assert results[0] == results[1] != source, ('attack indicator',w,h,scale,states)
                count += 1
            if row:
                previews.append(np.hstack(row))
        print(f'PASS {w}x{h}', flush=True)
        for item in (scene, center, color, mask, telemetry):
            item.release()
    if previews:
        pixels = np.vstack(previews)
        Image.fromarray(pixels.repeat(3, axis=0).repeat(3, axis=1)).save(args.preview)
    print(f'PASS {count} GPU reticle masks, including inactive, GUI scales, 1x/2x/4x/16x FOV zoom')


if __name__ == '__main__':
    main()

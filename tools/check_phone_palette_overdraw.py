"""Compare player/item overdraw and all phone palette bytes with an older pack."""
import argparse
import hashlib
from pathlib import Path
import re
from statistics import median
import struct
from zipfile import ZipFile

import moderngl as gl
import numpy as np

from check_timestop_shaderc import limit_resources


ROOT = Path(__file__).resolve().parents[1]
INCLUDE = 'assets/lbc/shaders/include/'
CORE = 'assets/minecraft/shaders/core/'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, required=True)
    parser.add_argument('--previous', type=Path, required=True, help='Previous ZIP or extracted assets, for palette comparison')
    args = parser.parse_args()
    limit_resources()
    ctx = gl.create_standalone_context(require=330)
    print(ctx.info['GL_RENDERER'], flush=True)
    jar = ZipFile(next((ROOT / '.gradle').rglob('minecraft-merged-d6f9bb6878-26.3.jar')))
    previous = ZipFile(args.previous) if args.previous.is_file() else None

    def shader(path, old=False):
        # Isolate the palette regression even if the user's pack has other edits.
        if old and path in (INCLUDE+'tiktok_pixels.glsl', INCLUDE+'phone_hd_pixels.glsl'):
            source = (previous.read(path) if previous else (args.previous/path).read_bytes()).decode()
        else:
            local = args.pack / path
            source = local.read_text('utf8') if local.is_file() else jar.read(path).decode()

        def resolve(match):
            namespace, name = match[1].split(':')
            return shader(f'assets/{namespace}/shaders/include/{name}', old)

        return re.sub(r'#include\s+<([^>]+)>', resolve, source).replace('gl_VertexIndex', 'gl_VertexID')

    # Exercise exact palette decode and the fractional HD three-tap filter.
    for name in ('tiktok_pixels.glsl', 'phone_hd_pixels.glsl'):
        results = []
        for old in (True, False):
            program = ctx.program(vertex_shader="""#version 330
                void main() {
                    gl_Position = vec4(vec2((gl_VertexID<<1)&2,gl_VertexID&2)*2.0-1.0,0.,1.);
                }
                """, fragment_shader='#version 330\n#define LBC_TIKTOK_FRAGMENT\n'+shader(INCLUDE+name, old)+"""
                out vec4 fragColor;
                void main() {
                    uint x = uint(gl_FragCoord.x);
                    uvec3 ids = uvec3(x, x+113u, x+213u) & 255u;
                    fragColor = vec4(lbc_tiktok_colour(ids, gl_FragCoord.y / 7.0), 1.0);
                }
                """)
            vao = ctx.vertex_array(program, [])
            frame = ctx.simple_framebuffer((256,7), components=4, dtype='f4')
            frame.use()
            vao.render(vertices=3)
            results.append(frame.read(components=4, dtype='f4'))
            for resource in [frame, vao, program]:
                resource.release()
        assert results[0] == results[1], name
        print(name, '256 colours and 7 subpixel positions match', flush=True)

    def program(name, old, define):
        def stage(ext):
            return shader(CORE+name+ext, old).replace('#version 330', '#version 330\n'+define, 1)
        return ctx.program(vertex_shader=stage('.vsh'), fragment_shader=stage('.fsh'))

    def setup(p):
        buffers = []
        for name in p:
            block = p[name]
            if not isinstance(block, gl.UniformBlock):
                continue
            block.binding = len(buffers)
            raw = bytearray(block.size)
            identity = np.eye(4, dtype='f4').tobytes()
            if name == 'DynamicTransforms':
                raw[:128] = identity*2
                struct.pack_into('4f', raw, 128, 1,1,1,1)
            elif name == 'Projection':
                raw[:64] = identity
            elif name == 'Lighting':
                struct.pack_into('3f', raw, 0, 0,0,1)
                struct.pack_into('3f', raw, 16, 0,0,1)
            elif name == 'Fog':
                struct.pack_into('6f', raw, 16, 1000,2000,1000,2000,2000,2000)
            elif name == 'Globals':
                struct.pack_into('f', raw, 12, 1)
                struct.pack_into('2f', raw, 32, 512,512)
            buffers.append(ctx.buffer(raw))
        for i, name in enumerate(('Sampler0','Sampler1','Sampler2','GlintSampler','DissolveMaskSampler')):
            if name in p:
                p[name].value = i
        vao = ctx.vertex_array(p, [(vbo,'3f 4f 2f 2i 2i 3f','Position','Color','UV0','UV1','UV2','Normal')], skip_errors=True)
        return vao, buffers

    vertices = np.array([((x,y,0),(1,1,1,1),((x+1)*.5,(y+1)*.5),(0,0),(0,0),(0,0,1))
                         for x,y in [(-1,-1),(1,-1),(1,1),(-1,-1),(1,1),(-1,1)]],
                        dtype='3f4,4f4,2f4,2i4,2i4,3f4')
    vbo = ctx.buffer(vertices.tobytes())
    frame = ctx.simple_framebuffer((512,512), components=4)
    frame.use()
    tex = ctx.texture((64,64),4)
    tex.filter = gl.NEAREST,gl.NEAREST
    extras = [ctx.texture((1,1),4,bytes(x)) for x in
              ([0,0,0,255],[210,190,170,255],[30,55,90,221],[0,0,0,255])]
    image = np.random.default_rng(42).integers(0,256,(64,64,4),dtype='u1')
    oit = '#define OIT\n#define OIT_COEFF_COUNT 4\n#define OIT_WAVELET_RANK 1\n#define OIT_ACCUMULATE'
    for name in ('entity', 'item'):
        for variant in ('', '#define OIT_ALPHA_ONLY', oit, oit+'\n#define GLINT'):
            program(name, False, variant).release()
        for foil in (False, True):
            define = '#define ALPHA_CUTOUT 0.1' + ('\n#define GLINT' if foil else '')
            shaders = [program(name, old, define) for old in (True, False)]
            objects = [setup(p) for p in shaders]
            for alpha in (255,254,0,130):
                image[:,:,3] = alpha
                tex.write(image.tobytes())
                for i,t in enumerate([tex,*extras]):
                    t.use(i)
                hashes, times = [], [[],[]]
                for repeat in range(6):
                    for i,(vao,buffers) in enumerate(objects):
                        for binding,buffer in enumerate(buffers):
                            buffer.bind_to_uniform_block(binding)
                        frame.clear()
                        with ctx.query(time=True) as q:
                            vao.render(instances=3)
                        elapsed = q.elapsed / 1e6
                        if repeat == 0:
                            hashes.append(hashlib.sha256(frame.read(components=4)).digest())
                        else:
                            times[i].append(elapsed)
                assert hashes[0] == hashes[1], (name, foil, alpha)
                print(f'{name} glint={foil} alpha={alpha} median ms for 3x512x512 '
                      f'{median(times[0]):.3f} -> {median(times[1]):.3f}', flush=True)
            for vao,buffers in objects:
                for resource in [vao,*buffers]:
                    resource.release()
            for p in shaders:
                p.release()


if __name__ == '__main__':
    main()


"""Check both stages of the victory gallery against the actual release archives."""
from argparse import ArgumentParser
from io import BytesIO
import json
from math import gcd
from pathlib import Path
from zipfile import ZipFile

from PIL import Image


def check(vanilla, server, pack):
    # GingerbreadGallery uses the complete registry, including non-placeable paintings.
    variants = {}
    for source in (vanilla, server):
        for name in source.namelist():
            path = name.split('/')
            if len(path) == 4 and path[0] == 'data' and path[2] == 'painting_variant' and name.endswith('.json'):
                variants[name] = json.loads(source.read(name))
    if not variants:
        raise ValueError('No painting variants in the supplied archives')

    def resource(name):
        for archive in (pack, vanilla):
            if name in archive.NameToInfo:
                return archive.read(name)
        raise ValueError('Missing gallery resource ' + name)

    def path(identifier, folder, ext):
        ns, _, key = identifier.rpartition(':')
        return f'assets/{ns or "minecraft"}/{folder}/{key}.{ext}'

    def image(name):
        with Image.open(BytesIO(resource(name))) as texture:
            texture.load()
            return texture.size

    ratios = set()
    for variant in variants.values():
        name = path(variant['asset_id'], 'textures/painting', 'png')
        width, height = image(name)
        if name + '.mcmeta' in pack.NameToInfo:
            animation = json.loads(resource(name + '.mcmeta')).get('animation', {})
            if width % animation.get('width', width) or height % animation.get('height', height):
                raise ValueError('Invalid frame size for ' + name)
        w, h = variant['width'], variant['height']
        divisor = gcd(w, h)
        ratios.add(f'{w // divisor}x{h // divisor}')
    for ratio in sorted(ratios):
        item = json.loads(resource(f'assets/skywars2/items/gingerbread_gallery/{ratio}.json'))
        model = json.loads(resource(path(item['model']['model'], 'models', 'json')))
        image(path(model['textures']['photo'], 'textures', 'png'))
    print(f'PASS {len(variants)} paintings and {len(ratios)} gingerbread replacements')


if __name__ == '__main__':
    parser = ArgumentParser(description=__doc__)
    for arg in ('vanilla', 'server', 'pack'):
        parser.add_argument(arg, type=Path)
    args = parser.parse_args()
    with ZipFile(args.vanilla) as vanilla, ZipFile(args.server) as server, ZipFile(args.pack) as pack:
        check(vanilla, server, pack)

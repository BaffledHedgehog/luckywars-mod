"""Local-only publisher checks; never opens deployment credentials or a network socket."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

SPEC = importlib.util.spec_from_file_location('publisher', Path(__file__).parents[1] / 'publish_resourcepack.py')
publisher = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(publisher)


class FreshRenameSftp:
    """Filesystem fixture with Aurorix's no-overwrite rename behavior."""
    def __init__(self, root):
        self.root = root
        self.fail_second = False

    def open(self, name, mode):
        return (self.root / name).open(mode)

    def stat(self, name):
        return (self.root / name).stat()

    def chmod(self, name, mode):
        (self.root / name).chmod(mode)

    def posix_rename(self, source, target):
        raise OSError('unsupported')

    def rename(self, source, target):
        if self.fail_second and target == 'fabric-live/server.properties' and '.pack-next-' in source:
            self.fail_second = False
            raise OSError('injected second-file failure')
        if (self.root / target).exists():
            raise FileExistsError(target)
        (self.root / source).rename(self.root / target)

    def remove(self, name):
        (self.root / name).unlink()


class PublisherChecks(unittest.TestCase):
    def test_chest_season_uses_vanilla_sprites_and_keeps_other_sources(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            pack = root / 'pack'
            path = 'assets/minecraft/atlases/chests.json'
            atlas = pack / path
            atlas.parent.mkdir(parents=True)
            (pack / 'pack.mcmeta').write_text('{}')
            other = {'type': 'minecraft:single', 'resource': 'example:other_chest'}
            atlas.write_text(json.dumps({'sources': [other]}))
            for season in ('new_year', 'new_year', 'normal'):
                publisher.set_chest_season(pack, season)
                publisher.build_pack(pack, root / 'pack.zip')
                with ZipFile(root / 'pack.zip') as archive:
                    self.assertEqual(set(archive.namelist()), {'pack.mcmeta', path})
                    sources = json.loads(archive.read(path))['sources']
                self.assertEqual(sources[0], other)
                self.assertEqual(len(sources), 7 if season == 'new_year' else 1)
                for entry in sources[1:]:
                    self.assertEqual(entry['resource'], entry['sprite'].replace('normal', 'christmas')
                                     .replace('trapped', 'christmas'))
            atlas.unlink()
            publisher.set_chest_season(pack, 'new_year')
            self.assertEqual(len(json.loads(atlas.read_text())['sources']), 6)
            publisher.set_chest_season(pack, 'normal')
            self.assertFalse(atlas.exists())

    def test_only_client_assets_including_uncommitted_files(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            pack = root / 'pack'
            files = {'pack.mcmeta': '{"pack":{"min_format":97,"max_format":97}}',
                     'assets/lbc/models/item/new_untracked.json': '{}',
                     'assets/lbc/font/new_untracked.json': '{}',
                     'assets/lbc/licenses/NOTICE.txt': 'redistribution notice',
                     'assets/lbc/chessroom-CREDITS.txt': 'model license',
                     'cookie.json': 'must not be packed',
                     '.github/publisher.py': 'must not be packed',
                     'assets/lbc/palette_for_artist.json': '{}',
                     'assets/lbc/models/editor.py': 'must not be packed'}
            for name, value in files.items():
                path = pack / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(value, encoding='utf-8')
            first = publisher.build_pack(pack, root / 'one.zip')
            second = publisher.build_pack(pack, root / 'two.zip')
            self.assertEqual(first['sha1'], second['sha1'])
            with ZipFile(root / 'one.zip') as archive:
                self.assertEqual(set(archive.namelist()), {'pack.mcmeta',
                    'assets/lbc/models/item/new_untracked.json', 'assets/lbc/font/new_untracked.json',
                    'assets/lbc/licenses/NOTICE.txt', 'assets/lbc/chessroom-CREDITS.txt'})

    def test_properties_preserve_every_other_setting(self):
        original = (b'# settings\r\nresource-pack=https\\://old.invalid/pack.zip\r\n'
                    b'resource-pack-sha1=old\r\nrequire-resource-pack=false\r\nrcon.password=retained\r\n')
        result = publisher.patch_properties(original, 'http://example.invalid/new.zip', 'a' * 40)
        self.assertEqual(result, original.replace(b'https\\://old.invalid/pack.zip', b'http://example.invalid/new.zip')
                         .replace(b'resource-pack-sha1=old', b'resource-pack-sha1=' + b'a' * 40))
        with self.assertRaises(publisher.PublishError):
            publisher.patch_properties(b'resource-pack=a\nresource-pack=b\n', 'x', 'a' * 40)

    def test_aurorix_failure_rolls_back_both_files_then_retry_succeeds(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'fabric-live').mkdir()
            names = ['server.properties', 'fabric-live/server.properties']
            original = b'# unchanged\nresource-pack=old\nresource-pack-sha1=old\nserver-port=25246\n'
            for name in names:
                (root / name).write_bytes(original)
            sftp = FreshRenameSftp(root)
            sftp.fail_second = True
            with self.assertRaises(OSError):
                publisher.update_aurorix(sftp, names, 'http://example.invalid/p.zip', 'b' * 40)
            for name in names:
                self.assertEqual((root / name).read_bytes(), original)
            publisher.update_aurorix(sftp, names, 'http://example.invalid/p.zip', 'b' * 40)
            for name in names:
                self.assertEqual((root / name).read_bytes(), publisher.patch_properties(
                    original, 'http://example.invalid/p.zip', 'b' * 40))
            self.assertEqual(sorted(p.relative_to(root).as_posix() for p in root.rglob('*') if p.is_file()), sorted(names))


if __name__ == '__main__':
    unittest.main()

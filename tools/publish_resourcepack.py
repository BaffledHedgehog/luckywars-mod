"""Build the working resource pack, publish to RU, and update Aurorix properties.

Passwords stay in the user's existing credential files outside this pack/repo.
The public ZIP contains client assets only, never this publisher or its config.
"""
from __future__ import annotations

import argparse
from contextlib import contextmanager
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shlex
import shutil
import sys
import time
from urllib.parse import urlsplit
from urllib.request import ProxyHandler, Request, build_opener
from uuid import uuid4
from zipfile import ZIP_DEFLATED, ZIP_STORED, ZipFile, ZipInfo


CLIENT_EXTENSIONS = {'.png', '.ogg', '.ttf', '.otf', '.fsh', '.vsh', '.glsl', '.frag', '.mcmeta'}
JSON_DIRECTORIES = {'atlases', 'blockstates', 'equipment', 'font', 'items', 'lang',
                    'models', 'particles', 'post_effect', 'shaders'}
ARCHIVE_NAME = re.compile(r'luckywars-resourcepack-[0-9a-f]{40}\.zip\Z')
MAX_BYTES = 250 * 1024 * 1024
PRIVATE_ROOT = Path(os.environ.get('LOCALAPPDATA', str(Path.home() / '.local/share'))) / 'LuckyWars/resourcepack-publisher'


class PublishError(RuntimeError):
    pass


def digest(path: Path, algorithm='sha1') -> str:
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, algorithm).hexdigest()


def is_client_asset(name: str) -> bool:
    parts = PurePosixPath(name).parts
    if len(parts) < 3 or parts[0] != 'assets' or not re.fullmatch(r'[a-z0-9_.-]+', parts[1]):
        return False
    if any(p in {'.', '..'} or p.startswith('.') for p in parts):
        return False
    # Keep redistribution notices as well as native client resources.
    if Path(name).suffix.lower() in {'.txt', '.md'} and (
            'licenses' in parts or re.search(r'license|licence|notice|credits', parts[-1], re.I)):
        return True
    if not re.fullmatch(r'[a-z0-9/._-]+', name):
        return False
    if Path(name).suffix == '.json':
        return parts[2:] == ('sounds.json',) or (len(parts) > 3 and parts[2] in JSON_DIRECTORIES)
    return Path(name).suffix in CLIENT_EXTENSIONS


def set_chest_season(pack: Path, season: str) -> None:
    """Keep the editor and future one-click publications on the same season."""
    if season not in ('new_year', 'normal') or not (pack / 'pack.mcmeta').is_file():
        raise PublishError('Invalid chest season or missing pack.mcmeta')
    atlas = pack / 'assets/minecraft/atlases/chests.json'
    if atlas.is_symlink() or not atlas.resolve().is_relative_to((pack / 'assets').resolve()):
        raise PublishError('Chest atlas must be inside assets/')
    # Both wood and trapped chests use the Christmas skin in the vanilla renderer.
    # Resolve the original client sprites so there are no duplicate PNGs in the ZIP.
    aliases = [
        {'type': 'minecraft:single', 'resource': 'minecraft:entity/chest/christmas' + part,
         'sprite': 'minecraft:entity/chest/' + kind + part}
        for kind in ('normal', 'trapped') for part in ('', '_left', '_right')
    ]
    current = json.loads(atlas.read_text('utf-8-sig')) if atlas.exists() else {'sources': []}
    sources = current['sources']
    kept = [entry for entry in sources if entry not in aliases]
    wanted = kept + aliases if season == 'new_year' else kept
    if sources == wanted:
        return
    current['sources'] = wanted
    atlas.parent.mkdir(parents=True, exist_ok=True)
    if current == {'sources': []}:
        atlas.unlink()
    else:
        temp = atlas.with_name('.chests-' + uuid4().hex)
        try:
            temp.write_text(json.dumps(current, indent=2) + '\n', encoding='utf-8')
            temp.replace(atlas)
        finally:
            temp.unlink(missing_ok=True)


def build_pack(pack: Path, output: Path) -> dict:
    pack = pack.resolve(strict=True)
    if output.suffix.lower() != '.zip' or output.resolve().is_relative_to(pack / 'assets'):
        raise PublishError('ZIP output must be outside assets/ and have a .zip extension')
    if not (pack / 'pack.mcmeta').is_file():
        raise PublishError('Selected directory has no pack.mcmeta')
    json.loads((pack / 'pack.mcmeta').read_text(encoding='utf-8-sig'))
    roots = [name for name in ('pack.mcmeta', 'pack.png', 'icon.png') if (pack / name).is_file()]
    assets = sorted(p.relative_to(pack).as_posix() for p in (pack / 'assets').rglob('*')
                    if p.is_file() and is_client_asset(p.relative_to(pack).as_posix()))
    if not assets:
        raise PublishError('Selected directory has no client assets')
    output.parent.mkdir(parents=True, exist_ok=True)
    temporary = output.with_name(output.name + '.building')
    try:
        with ZipFile(temporary, 'w', compression=ZIP_DEFLATED, compresslevel=6) as archive:
            for name in [*roots, *assets]:
                path = pack / name
                if path.is_symlink() or not path.resolve().is_relative_to(pack):
                    raise PublishError('Asset symlinks are not allowed: ' + name)
                before = path.stat()
                info = ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_STORED if path.suffix in {'.ogg', '.png'} else ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                info.file_size = before.st_size
                with path.open('rb') as source, archive.open(info, 'w') as destination:
                    shutil.copyfileobj(source, destination, length=1024 * 1024)
                after = path.stat()
                if (before.st_size, before.st_mtime_ns) != (after.st_size, after.st_mtime_ns):
                    raise PublishError('An asset changed during packaging; run again: ' + name)
        if temporary.stat().st_size > MAX_BYTES:
            raise PublishError('ZIP exceeds the vanilla 250 MiB download limit')
        with ZipFile(temporary) as archive:
            if archive.testzip() is not None:
                raise PublishError('Built ZIP failed its CRC check')
        temporary.replace(output)
    finally:
        temporary.unlink(missing_ok=True)
    return {'path': str(output), 'sha1': digest(output), 'bytes': output.stat().st_size,
            'entries': len(roots) + len(assets)}


def unquote(text: str) -> str:
    text = text.strip()
    return text[1:-1] if len(text) > 1 and text[0] == text[-1] and text[0] in "'\"" else text


def ru_credentials(config: dict) -> dict:
    lines = Path(config['credential_file']).read_text(encoding='utf-8-sig').splitlines()
    for index, line in enumerate(lines):
        found = re.search(r'\bssh\s+(\S+)@' + re.escape(config['host']) + r'(?:\s|$)', line)
        if not found:
            continue
        for following in lines[index + 1:]:
            if re.search(r'\bssh\s+', following):
                break
            password = re.match(r'\s*Password\s*:\s*(.+)', following, re.I)
            if password:
                return {'hostname': config['host'], 'port': config.get('port', 22),
                        'username': found.group(1), 'password': unquote(password.group(1))}
    raise PublishError('RU credentials were not found in the configured external file')


def aurorix_credentials(config: dict) -> dict:
    fields = {a.strip().lower(): unquote(b) for line in Path(config['credential_file']).read_text(
        encoding='utf-8-sig').splitlines() if ':' in line for a, b in [line.split(':', 1)]}
    uri = fields.get('sftp', '')
    parsed = urlsplit(uri if '://' in uri else 'sftp://' + uri.lstrip('/'))
    if not parsed.hostname or not fields.get('login') or not fields.get('password'):
        raise PublishError('Aurorix credentials are incomplete in the external file')
    return {'hostname': parsed.hostname, 'port': parsed.port or 22,
            'username': fields['login'], 'password': fields['password']}


@contextmanager
def connect(config: dict, credentials: dict):
    import paramiko
    client = paramiko.SSHClient()
    client.load_system_host_keys()
    client.load_host_keys(config['known_hosts'])
    client.set_missing_host_key_policy(paramiko.RejectPolicy())
    try:
        client.connect(**credentials, timeout=20, auth_timeout=20, banner_timeout=20,
                       look_for_keys=False, allow_agent=False)
        client.get_transport().set_keepalive(20)
        yield client
    finally:
        client.close()


def remote_sha1(client, path: str) -> str:
    _, stdout, stderr = client.exec_command('sha1sum -- ' + shlex.quote(path), timeout=120)
    text = stdout.read().decode('ascii', 'replace')
    if stdout.channel.recv_exit_status() != 0 or not re.match(r'^[0-9a-f]{40}\s', text):
        raise PublishError('Could not verify the uploaded archive on RU')
    return text[:40]


def verify_http(url: str, archive: Path) -> None:
    # Resource pack delivery must work directly, without cookies or a local proxy.
    opener = build_opener(ProxyHandler({}))
    with opener.open(Request(url, method='HEAD'), timeout=30) as response:
        if response.status != 200 or int(response.headers.get('Content-Length', -1)) != archive.stat().st_size:
            raise PublishError('Public HTTP archive size does not match the ZIP')
    with archive.open('rb') as source, opener.open(Request(url, headers={'Range': 'bytes=0-4095'}), timeout=30) as response:
        if response.status != 206 or response.read(4096) != source.read(4096):
            raise PublishError('Public HTTP range delivery does not match the ZIP')


def patch_properties(original: bytes, url: str, sha1: str) -> bytes:
    values = {'resource-pack': url, 'resource-pack-sha1': sha1}
    text = original.decode('utf-8-sig')
    ending = '\r\n' if '\r\n' in text else '\n'
    result, found = [], set()
    for line in text.splitlines(keepends=True):
        match = re.match(r'^\s*(resource-pack(?:-sha1)?)\s*[=:]', line)
        if match:
            key = match.group(1)
            if key in found:
                raise PublishError('Duplicate resource-pack key in server.properties')
            found.add(key)
            result.append(key + '=' + values[key] + ending)
        else:
            result.append(line)
    for key in values.keys() - found:
        if result and not result[-1].endswith(('\r', '\n')):
            result[-1] += ending
        result.append(key + '=' + values[key] + ending)
    data = ''.join(result).encode('utf-8')
    return (b'\xef\xbb\xbf' + data) if original.startswith(b'\xef\xbb\xbf') else data


def replace_remote(sftp, source: str, target: str) -> None:
    try:
        sftp.posix_rename(source, target)
        return
    except OSError:
        # Aurorix supports renaming to a fresh name, but refuses overwrites and
        # OpenSSH's POSIX extension. Retain the original during that short swap.
        sftp.stat(source)
        sftp.stat(target)
    previous = target + '.pack-before-' + uuid4().hex
    sftp.rename(target, previous)
    try:
        sftp.rename(source, target)
    except BaseException:
        try:
            sftp.rename(previous, target)
        except BaseException:
            raise PublishError('Original properties retained for recovery at ' + previous) from None
        raise
    sftp.remove(previous)


def update_aurorix(sftp, paths: list[str], url: str, sha1: str) -> None:
    originals, replacements, staged, modes, committed = {}, {}, {}, {}, []
    for name in paths:
        with sftp.open(name, 'rb') as stream:
            originals[name] = stream.read()
        replacements[name] = patch_properties(originals[name], url, sha1)
    try:
        for name in paths:
            temporary = name + '.pack-next-' + uuid4().hex
            staged[name] = temporary
            modes[name] = sftp.stat(name).st_mode & 0o777
            with sftp.open(temporary, 'wb') as stream:
                stream.write(replacements[name])
            sftp.chmod(temporary, modes[name])
        for name in paths:
            with sftp.open(name, 'rb') as stream:
                if stream.read() != originals[name]:
                    raise PublishError('server.properties changed during publication; retry')
            replace_remote(sftp, staged[name], name)
            committed.append(name)
        for name in paths:
            with sftp.open(name, 'rb') as stream:
                if stream.read() != replacements[name]:
                    raise PublishError('Aurorix did not retain the updated resource-pack settings')
    except BaseException:
        for name in reversed(committed):
            # Restore only if this run still owns the file; preserve concurrent edits.
            with sftp.open(name, 'rb') as stream:
                if stream.read() != replacements[name]:
                    raise PublishError('Concurrent Aurorix edit prevents automatic property rollback')
            with sftp.open(staged[name], 'wb') as stream:
                stream.write(originals[name])
            sftp.chmod(staged[name], modes[name])
            replace_remote(sftp, staged[name], name)
        raise
    finally:
        for temporary in staged.values():
            try:
                sftp.remove(temporary)
            except FileNotFoundError:
                pass


def publish(config: dict, archive: Path, info: dict) -> dict:
    ru, au = config['ru'], config['aurorix']
    directory = PurePosixPath(ru['directory'])
    if not directory.is_absolute() or '..' in directory.parts or str(directory) == '/':
        raise PublishError('Invalid RU resource-pack directory')
    name = 'luckywars-resourcepack-' + info['sha1'] + '.zip'
    target = str(directory / name)
    url = ru['public_base_url'].rstrip('/') + '/' + name
    with connect(ru, ru_credentials(ru)) as remote, remote.open_sftp() as files:
        files.get_channel().settimeout(60)
        with files.open(str(directory / '.luckywars-resourcepack-publisher'), 'rb') as marker:
            if marker.read(128) != b'luckywars-resourcepack/v1\n':
                raise PublishError('RU target directory is not owned by this publisher')
        temporary = str(directory / ('.upload-' + uuid4().hex))
        try:
            try:
                already_uploaded = files.stat(target).st_size == info['bytes'] and remote_sha1(remote, target) == info['sha1']
            except FileNotFoundError:
                already_uploaded = False
            if already_uploaded:
                print('Identical RU archive already uploaded and verified.', flush=True)
            else:
                upload_archive(files, remote, archive, temporary, target, info)
        finally:
            try:
                files.remove(temporary)
            except FileNotFoundError:
                pass
        verify_http(url, archive)
        print('Updating both Aurorix server.properties files...', flush=True)
        with connect(au, aurorix_credentials(au)) as backend, backend.open_sftp() as sftp:
            sftp.get_channel().settimeout(60)
            update_aurorix(sftp, au['properties'], url, info['sha1'])
        removed = []
        for entry in files.listdir(str(directory)):
            if ARCHIVE_NAME.fullmatch(entry) and entry != name:
                files.remove(str(directory / entry))
                removed.append(entry)
    return {**info, 'url': url, 'removedOldArchives': removed,
            'updatedProperties': au['properties'], 'serverRestarted': False,
            'publishedUtc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime())}


def upload_archive(files, remote, archive: Path, temporary: str, target: str, info: dict) -> None:
    print('Uploading ZIP to RU...', flush=True)
    last_percent = [-1]
    def progress(sent, total):
        percent = int(sent * 100 / max(1, total)) // 10 * 10
        if percent > last_percent[0]:
            last_percent[0] = percent
            print('Upload: %d%%' % percent, flush=True)
    files.put(str(archive), temporary, callback=progress)
    files.chmod(temporary, 0o644)
    if remote_sha1(remote, temporary) != info['sha1']:
        raise PublishError('Uploaded archive SHA1 does not match')
    files.posix_rename(temporary, target)


@contextmanager
def local_lock(root: Path):
    root.mkdir(parents=True, exist_ok=True)
    lock = root / 'publish.lock'
    try:
        descriptor = os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    except FileExistsError:
        raise PublishError('A resource-pack publication is already running (publish.lock)') from None
    try:
        os.write(descriptor, str(os.getpid()).encode('ascii'))
        os.close(descriptor)
        yield
    finally:
        lock.unlink(missing_ok=True)


def main(argv=None):
    if os.name == 'nt':
        # Keep compression and local disk reads below the user's game, without
        # changing thread count, affinity, or the priority of other processes.
        import ctypes
        kernel = ctypes.WinDLL('kernel32', use_last_error=True)
        kernel.GetCurrentProcess.restype = ctypes.c_void_p
        handle = kernel.GetCurrentProcess()
        kernel.SetPriorityClass.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
        kernel.SetPriorityClass(handle, 0x40)  # IDLE_PRIORITY_CLASS
        native = ctypes.WinDLL('ntdll')
        native.NtSetInformationProcess.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_void_p, ctypes.c_ulong]
        priority = ctypes.c_ulong(1)  # low I/O priority
        native.NtSetInformationProcess(handle, 33, ctypes.byref(priority), ctypes.sizeof(priority))
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--pack', type=Path, default=Path.cwd())
    parser.add_argument('--config', type=Path, default=PRIVATE_ROOT / 'config.json')
    parser.add_argument('--output', type=Path)
    parser.add_argument('--build-only', action='store_true')
    parser.add_argument('--season', choices=('new_year', 'normal'),
                        help='Switch local chest textures before building. Omit to keep the current season.')
    args = parser.parse_args(argv)
    with local_lock(PRIVATE_ROOT):
        config = json.loads(args.config.read_text(encoding='utf-8-sig')) if args.config.exists() else {}
        if not args.build_only and not config:
            raise PublishError('Missing external publisher config: ' + str(args.config))
        output = args.output or Path(config.get('output', str(PRIVATE_ROOT / 'output/luckywars-resourcepack.zip')))
        if args.season:
            set_chest_season(args.pack, args.season)
        print('Building client-only resource pack...', flush=True)
        info = build_pack(args.pack, output)
        print('ZIP: %.1f MiB, %d files' % (info['bytes'] / 1024**2, info['entries']), flush=True)
        print('SHA1: ' + info['sha1'], flush=True)
        if args.build_only:
            return info
        result = publish(config, output, info)
        (PRIVATE_ROOT / 'last-publish.json').write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
        print('resource-pack=' + result['url'])
        print('resource-pack-sha1=' + result['sha1'])
        print('Done. Aurorix uses the new settings after its next restart; this tool does not restart matches.')
        return result


if __name__ == '__main__':
    try:
        main()
    except PublishError as error:
        print('ERROR: ' + str(error), file=sys.stderr)
        sys.exit(1)
    except Exception as error:
        # Library errors can contain private endpoint details. Keep credentials out of logs.
        print('ERROR: ' + type(error).__name__ + '; check the external config and connectivity.', file=sys.stderr)
        sys.exit(1)

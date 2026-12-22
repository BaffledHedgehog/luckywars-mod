"""Install the pinned upstream Stockfish 19 x86-64 runtime for chess analysis."""

import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import platform
import shutil
import stat
import tarfile
import tempfile
import urllib.error
import urllib.request
import zipfile


PROJECT = Path(__file__).resolve().parents[1]
VERSION = "sf_19"
COMMIT = "edb0d9db6731067ec50ce619ff372b463bc4dd5d"
REPOSITORY = "https://github.com/official-stockfish/Stockfish"
RELEASE = f"{REPOSITORY}/releases/tag/{VERSION}"
ARCHIVES = PROJECT / "build" / "verification" / "chess-stockfish" / VERSION / "archives"
RUNTIME = PROJECT.parent / "runtime" / "chess"
TARGETS = {
    "windows": {
        "archive": "stockfish-windows-x86-64-universal.zip",
        "asset_id": 545574910,
        "size": 81_431_614,
        "sha256": "3c8bf1f9ea66a09350a40df4f632288285ac206d99f33ab5842c408fc30b48a7",
        "member": "stockfish-windows-x86-64-universal.exe",
        "binary": "stockfish.exe",
    },
    "linux": {
        "archive": "stockfish-linux-x86-64-universal.tar.gz",
        "asset_id": 545574859,
        "size": 81_388_977,
        "sha256": "9defc0d4e55d49c65a6d042f3e571a39fcea499ade6dbe741b53b8c65e03611f",
        "member": "stockfish-linux-x86-64-universal",
        "binary": "stockfish",
    },
}
DOCUMENTS = {
    "copying.txt": "COPYING.txt",
    "authors": "AUTHORS",
    "readme.md": "README.md",
    "top cpu contributors.txt": "Top CPU Contributors.txt",
}
REQUIRED_DOCUMENTS = {"COPYING.txt", "AUTHORS", "README.md"}


def lower_priority():
    if os.name == "nt":
        kernel = ctypes.WinDLL("kernel32", use_last_error=True)
        native = ctypes.WinDLL("ntdll")
        kernel.GetCurrentProcess.restype = ctypes.c_void_p
        kernel.SetPriorityClass.argtypes = [ctypes.c_void_p, ctypes.c_ulong]
        native.NtSetInformationProcess.argtypes = [
            ctypes.c_void_p, ctypes.c_int, ctypes.c_void_p, ctypes.c_ulong,
        ]
        handle = kernel.GetCurrentProcess()
        io_priority = ctypes.c_ulong(1)
        kernel.SetPriorityClass(handle, 0x4000)
        native.NtSetInformationProcess(handle, 33, ctypes.byref(io_priority), ctypes.sizeof(io_priority))
    elif hasattr(os, "nice"):
        os.nice(10)


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verified_archive(settings):
    name = settings["archive"]
    path = ARCHIVES / name
    if path.exists():
        if path.stat().st_size != settings["size"] or sha256(path) != settings["sha256"]:
            raise ValueError(f"Cached archive does not match the pinned asset: {path}")
        return path

    url = f"{REPOSITORY}/releases/download/{VERSION}/{name}"
    api = (
        "https://api.github.com/repos/official-stockfish/Stockfish/releases/assets/"
        f"{settings['asset_id']}?download=1"
    )
    ARCHIVES.mkdir(parents=True, exist_ok=True)
    for location in (url, api):
        request = urllib.request.Request(location, headers={
            "User-Agent": "skywars2-stockfish-installer",
            "Accept": "application/octet-stream",
        })
        try:
            response = urllib.request.urlopen(request, timeout=60)
        except urllib.error.URLError:
            if location == api:
                raise
            continue
        with response, tempfile.NamedTemporaryFile(dir=ARCHIVES, suffix=".download", delete=False) as file:
            temporary = Path(file.name)
            try:
                digest = hashlib.sha256()
                count = 0
                while chunk := response.read(512 * 1024):
                    count += len(chunk)
                    if count > settings["size"]:
                        raise ValueError(f"Download exceeded the pinned asset size: {name}")
                    digest.update(chunk)
                    file.write(chunk)
                file.close()
                if count != settings["size"] or digest.hexdigest() != settings["sha256"]:
                    raise ValueError(f"Download does not match the pinned asset: {name}")
                temporary.replace(path)
                return path
            finally:
                file.close()
                temporary.unlink(missing_ok=True)
    raise RuntimeError(f"No download location succeeded: {name}")


def copy_member(name, regular, opener, staging, settings):
    basename = PurePosixPath(name).name
    outputs = DOCUMENTS | {settings["member"].lower(): settings["binary"]}
    filename = outputs.get(basename.lower())
    if filename is None or not regular:
        return
    # Release archives can also contain documentation under their source subtree.
    parts = PurePosixPath(name).parts
    if len(parts) != 2 or parts[0] != "stockfish":
        return
    with opener() as source, (staging / filename).open("xb") as target:
        shutil.copyfileobj(source, target, 512 * 1024)


def extract(archive, staging, settings):
    if archive.suffix == ".zip":
        with zipfile.ZipFile(archive) as source:
            for member in source.infolist():
                mode = member.external_attr >> 16
                regular = not member.is_dir() and not stat.S_ISLNK(mode)
                copy_member(member.filename, regular, lambda: source.open(member), staging, settings)
    else:
        with tarfile.open(archive, "r|gz") as source:
            for member in source:
                copy_member(member.name, member.isfile(), lambda: source.extractfile(member), staging, settings)
    missing = (REQUIRED_DOCUMENTS | {settings["binary"]}) - {path.name for path in staging.iterdir()}
    if missing:
        raise ValueError(f"Release archive is missing expected members: {', '.join(sorted(missing))}")
    (staging / settings["binary"]).chmod(0o755)


def install(target, destination):
    settings = TARGETS[target]
    archive = verified_archive(settings)
    destination = destination.resolve()
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="chess-stockfish-", dir=destination.parent) as temp:
        staging = Path(temp) / "runtime"
        staging.mkdir()
        extract(archive, staging, settings)
        receipt = {
            "version": VERSION,
            "platform": target,
            "release": RELEASE,
            "sourceCommit": COMMIT,
            "source": f"{REPOSITORY}/tree/{COMMIT}",
            "sourceArchive": f"{REPOSITORY}/archive/{COMMIT}.tar.gz",
            "asset": f"{REPOSITORY}/releases/download/{VERSION}/{settings['archive']}",
            "assetSha256": settings["sha256"],
            "assetBytes": settings["size"],
            "files": {path.name: sha256(path) for path in sorted(staging.iterdir())},
        }
        receipt_text = json.dumps(receipt, indent=2) + "\n"
        (staging / "stockfish-install.json").write_text(receipt_text, encoding="utf-8", newline="\n")
        if destination.exists():
            installed = destination / "stockfish-install.json"
            if not installed.is_file() or installed.read_text(encoding="utf-8") != receipt_text:
                raise FileExistsError(f"Preserving existing runtime directory: {destination}")
            if any(not (destination / name).is_file() or sha256(destination / name) != expected
                   for name, expected in receipt["files"].items()):
                raise ValueError(f"Preserving runtime with changed contents: {destination}")
        else:
            staging.rename(destination)
        (ARCHIVES / f"{target}-install.json").write_text(receipt_text, encoding="utf-8", newline="\n")
    return destination / settings["binary"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--platform", choices=TARGETS, help="Override the local x86-64 operating system")
    parser.add_argument("--destination", type=Path, default=RUNTIME, help="Directory holding the installed engine")
    args = parser.parse_args()
    target = args.platform or platform.system().lower()
    if target not in TARGETS or (args.platform is None and platform.machine().lower() not in ("amd64", "x86_64")):
        parser.error("Choose an x86-64 Windows or Linux platform")
    lower_priority()
    print(install(target, args.destination))


if __name__ == "__main__":
    main()

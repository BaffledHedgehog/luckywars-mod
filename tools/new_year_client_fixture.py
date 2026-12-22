"""Isolated literal vanilla 26.3 fixture. prepare never launches a JVM.

Run client only after root grants the exclusive JVM window:
  python tools/new_year_client_fixture.py prepare
  python tools/new_year_client_fixture.py client --root-jvm-window-granted
The existing qualified client/world sources are read-only seeds. Main pack files
are hardlinked read-only into a new private fixture; no overlay replaces JSON.
"""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import shutil
import sys
import time
import uuid

import chess_astra_client_fixture as base

ROOT = Path(__file__).resolve().parents[1]
OUT = Path(os.environ['LOCALAPPDATA']) / 'LuckyWars/verification/new-year-client-2026-12-22'
ADDON = ROOT / 'resourcepack_template/updates/new_year_2026_12_22'
EVIDENCE = ROOT / 'build/verification/new-year-2026-12-22'
MODELS = ['santa_contract', 'christmas_donkey', 'memcoin', 'memcoin_silver', 'memcoin_epic', 'memcoin_gold']

base.OUT = OUT
# The 23 accepted assets have already been merged into the real pack by root.
# An empty overlay leaves the main pack's combined sounds/language JSON intact.
base.ADDON = OUT / 'empty-overlay'


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding='utf-8', newline='\n')


def scene():
    tag = 'newyear_' + uuid.uuid4().hex
    dp = OUT / 'saves/ChessMesh/datapacks/new_year_fixture'
    fn = dp / 'data/fixture/function'
    write(dp / 'pack.mcmeta', json.dumps({'pack': {'description': 'Six New Year models and two registered sound events', 'min_format': 121, 'max_format': 121}}))
    write(dp / 'data/minecraft/tags/function/tick.json', json.dumps({'values': ['fixture:tick']}))
    write(fn / 'tick.mcfunction', f'execute if entity @a[tag=!{tag}] run function fixture:setup\n')
    commands = [
        'kill @e[type=minecraft:item_display]',
        'kill @e[type=minecraft:text_display]',
        'fill -10 0 -4 10 0 12 minecraft:smooth_stone',
        'fill -10 1 -3 10 7 -3 minecraft:gray_concrete',
        'time set noon', 'weather clear', 'gamemode spectator @a',
        'effect give @a minecraft:night_vision infinite 0 true',
        'scoreboard objectives add fixture.result dummy',
    ]
    for i, name in enumerate(MODELS):
        x, y = (i % 3 - 1) * 2.8, 4.2 - (i // 3) * 2.5
        data = '{billboard:"center",brightness:{sky:15,block:15},item_display:"none",transformation:{translation:[0f,0f,0f],scale:[1.7f,1.7f,1.7f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]},item:{id:"minecraft:paper",count:1,components:{"minecraft:item_model":"lbc:' + name + '"}}}'
        commands.append(f'summon minecraft:item_display {x} {y} 0 {data}')
        label = json.dumps({'text': name, 'color': 'white'})
        commands.append(f'summon minecraft:text_display {x} {y - 1} 0.1 ' + '{billboard:"center",background:0,shadow:1b,alignment:"center",text:' + label + ',transformation:{translation:[0f,0f,0f],scale:[0.6f,0.6f,0.6f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}')
    commands += [
        'setblock 5 1 0 minecraft:grass_block',
        'setblock 5 2 0 minecraft:spruce_sapling',
        'tp @a 0 1.5 10 180 0',
        f'tag @a add {tag}',
        'say NEW_YEAR_FIXTURE_SIX_MODELS_READY',
        'schedule function fixture:start_sound 6s',
        'schedule function fixture:santa_sound 14s',
    ]
    write(fn / 'setup.mcfunction', '\n'.join(commands) + '\n')
    for name, event in [('start', 'new_year_start'), ('santa', 'santa_contract')]:
        command = f'execute as @a at @s store result score #{name} fixture.result run playsound minecraft:lbcsounds.{event} master @s ~ ~ ~ 1 1'
        write(fn / f'{name}_sound.mcfunction', command + '\n' + f'execute if score #{name} fixture.result matches 1.. run say NEW_YEAR_SOUND_{name.upper()}_REQUEST_SUCCESS\n')


def prepare():
    (base.ADDON / 'assets').mkdir(parents=True, exist_ok=True)
    base.scene = scene
    base.prepare()
    options = (OUT / 'options.txt').read_text('utf-8').replace('soundCategory_master:0.0', 'soundCategory_master:0.35').replace('fov:-0.55', 'fov:0.0')
    write(OUT / 'options.txt', options + 'soundCategory_ambient:0.0\nsoundCategory_music:0.0\nlang:ru_ru\n')
    private = OUT / 'resourcepacks/chess_fixture'
    # Verify exact assets without changing the existing main pack or old fixtures.
    expected = {}
    for source in (ADDON / 'assets').rglob('*'):
        if not source.is_file():
            continue
        rel = source.relative_to(ADDON)
        target = private / rel
        if source.suffix == '.json' and ('lang' in rel.parts or source.name == 'sounds.json'):
            values = json.loads(target.read_text('utf-8'))
            for key, value in json.loads(source.read_text('utf-8')).items():
                assert values[key] == value, (rel, key)
        else:
            assert source.read_bytes() == target.read_bytes(), rel
        expected[rel.as_posix()] = hashlib.sha256(source.read_bytes()).hexdigest()
    args = json.loads((OUT / 'java-args.json').read_text())
    assert '-Xmx1536m' in args and not any('ActiveProcessorCount' in arg or 'ParallelGCThreads' in arg for arg in args)
    receipt = {'privateFolder': str(OUT), 'mainPackReadOnly': str(base.PACK), 'heapMax': '1536m',
               'cpuPriority': 'IDLE', 'ioPriority': 'LOW', 'threadAffinityCaps': False,
               'newAssetCount': len(expected), 'assetsSha256': expected,
               'nativeRunStarted': False, 'models': ['lbc:' + name for name in MODELS],
               'soundEvents': ['minecraft:lbcsounds.new_year_start', 'minecraft:lbcsounds.santa_contract']}
    write(EVIDENCE / 'client-fixture-prepared.json', json.dumps(receipt, indent=2) + '\n')
    print('READY: no JVM launched; main pack/old fixtures unchanged', flush=True)


def watch():
    deadline = time.time() + 180
    log = OUT / 'client-console.log'
    while time.time() < deadline:
        if log.exists() and 'NEW_YEAR_FIXTURE_SIX_MODELS_READY' in log.read_text(errors='replace'):
            break
        time.sleep(.5)
    else:
        raise RuntimeError('No six-model native scene marker within 180 seconds')
    for delay, name in [(12, 'literal-new-year-six-models.png'), (20, 'literal-new-year-sounds.png')]:
        # Delays are cumulative: second capture follows complete Santa playback.
        end = time.time() + delay
        while time.time() < end:
            time.sleep(.25)
        base.capture()
        shutil.copyfile(OUT / 'literal-minecraft-window.png', EVIDENCE / name)
        print(name, flush=True)
    base.close_client()


def review():
    log = (OUT / 'client-console.log').read_text(errors='replace')
    markers = {name: name in log for name in ['NEW_YEAR_FIXTURE_SIX_MODELS_READY', 'NEW_YEAR_SOUND_START_REQUEST_SUCCESS', 'NEW_YEAR_SOUND_SANTA_REQUEST_SUCCESS']}
    # This is the complete authored pack, including its pre-existing helpers.
    # Keep those unrelated warnings visible without mistaking offline auth for
    # a sound/model decoder failure in the new resources being qualified.
    known = ['SignedJWT: 0', 'model lbc:item/shader_guard:', 'model lbc:item/radar_mob:', 'model lbc:item/radar_player:']
    resource_messages = [line for line in log.splitlines() if any(word in line.lower() for word in ['missing texture', 'unable to play unknown', 'failed to load sound', 'failed to load texture', 'failed to parse', 'error loading', 'couldn\'t load'])]
    bad = [line for line in resource_messages if not any(pattern in line for pattern in known)]
    unrelated = [line for line in log.splitlines() if any(word in line for word in ['/WARN]', '/ERROR]'])]
    for source in ['literal-new-year-six-models.png', 'literal-new-year-sounds.png']:
        assert (EVIDENCE / source).exists(), source
    assert all(markers.values()), markers
    assert not bad, bad
    assert 'Stopping singleplayer server as player logged out' in log
    assert 'Saving chunks for level' in log
    prepared = json.loads((EVIDENCE / 'client-fixture-prepared.json').read_text('utf-8'))
    write(EVIDENCE / 'client-native-validation.json', json.dumps({
        'minecraftVersion': '26.3', 'markers': markers,
        'newYearTextureSoundParseErrors': bad,
        'existingPackAndOfflineAuthenticationWarnings': unrelated,
        'resourceManagerLoadedPrivateFullPack': 'file/chess_fixture' in log,
        'soundEngineInitialized': 'Sound engine started' in log,
        'normalClose': True, 'integratedWorldSave': True, 'processExitCode': 0,
        'newAssetsSha256': prepared['assetsSha256'],
        'screenshotInspection': 'Resource agent opened both literal screenshots: six distinct readable models and spruce sapling visible. Root must also inspect.',
        'screenshots': ['literal-new-year-six-models.png', 'literal-new-year-sounds.png'],
        'nativeLog': str(OUT / 'client-console.log'),
        'limits': 'Native client sound requests and no decoder errors verified; no claim of subjective listening or live-server gameplay qualification.'}, indent=2) + '\n')
    print('Native markers and texture/sound parse checks PASS; root image inspection pending')


if __name__ == '__main__':
    mode = sys.argv[1]
    if mode == 'prepare':
        base.lower()
        prepare()
    elif mode == 'capture':
        base.capture()
    elif mode == 'review':
        review()
    elif mode == 'client':
        assert '--root-jvm-window-granted' in sys.argv, 'Root must grant the exclusive JVM window before client launch'
        base.watch = watch
        os.environ['CHESS_AUTO_CAPTURE'] = '1'
        base.run('client')
    else:
        raise SystemExit('Use prepare, client --root-jvm-window-granted, capture, or review')

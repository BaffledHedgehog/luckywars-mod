"""Install the qualified, versioned client after the user's own Minecraft exits; never starts it."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,time,zipfile
import psutil

PROJECT=Path(__file__).resolve().parents[1]
GAME=Path(os.environ['APPDATA'])/'FreesmLauncher/instances/26.3(1)/minecraft'


def sha(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()


def active():
    target=str(GAME).replace('\\','/').lower()
    for process in psutil.process_iter(['name','cmdline']):
        try:
            if (process.info['name'] or '').lower() not in ('java.exe','javaw.exe'):continue
            if any(target in arg.replace('\\','/').lower() for arg in process.info['cmdline'] or []):return True
        except (psutil.NoSuchProcess,psutil.AccessDenied):continue
    return False


def clients(mods):
    found=[]
    for jar in mods.glob('*.jar'):
        try:
            with zipfile.ZipFile(jar) as archive:
                if 'fabric.mod.json' not in archive.namelist():continue
                meta=json.loads(archive.read('fabric.mod.json'))
                if meta.get('id')=='skywars2_media_client':found.append((jar,meta))
        except (zipfile.BadZipFile,ValueError,KeyError):continue
    return found


def install(path):
    path=path.resolve(strict=True);path.relative_to(PROJECT/'build/verification')
    q=json.loads(path.read_text(encoding='utf-8'));assert q.get('qualified') is True and not q.get('withdrawn')
    source=(PROJECT/q['clientArtifact']).resolve(strict=True);source.relative_to(PROJECT/'build')
    assert sha(source)==q['clientSha256']
    with zipfile.ZipFile(source) as jar:metadata=json.loads(jar.read('fabric.mod.json'))
    assert metadata['id']=='skywars2_media_client' and metadata['version']==q['clientVersion']
    mods=(GAME/'mods').resolve(strict=True);mods.relative_to(GAME.resolve());target=mods/('skywars2-media-client-'+metadata['version']+'.jar')
    receipt=path.parent/'client-install.json'
    def record(status,**values):
        receipt.write_text(json.dumps({'status':status,'version':metadata['version'],'sha256':q['clientSha256'],'workerPid':os.getpid(),'restarted':False,**values},indent=2)+'\n',encoding='utf-8')
    current=clients(mods)
    if len(current)==1 and sha(current[0][0])==q['clientSha256']:record('installed',alreadyPresent=True);return
    assert len(current)==1 and sha(current[0][0])==q['clientBaselineSha256'],'Preserve a changed/duplicate media client'
    old=current[0][0];baseline=sha(old);stage=mods/('.skywars2-media-client-'+metadata['version']+'.staged')
    assert not target.exists() or target==old,'Preserve an unrelated file at the new client filename'
    if stage.exists():assert sha(stage)==q['clientSha256'],'Preserve a different staged client'
    else:shutil.copyfile(source,stage)
    assert sha(stage)==q['clientSha256']
    record('pending',waitingFor='Minecraft instance to exit normally')
    while True:
        if active():time.sleep(2);continue
        assert sha(source)==q['clientSha256'] and sha(old)==baseline,'Release or installed client changed while waiting'
        current=clients(mods);assert len(current)==1 and current[0][0]==old,'Preserve concurrent mod installation'
        backup=path.parent/('client-rollback-'+baseline[:8]+'.jar')
        if backup.exists():assert sha(backup)==baseline,'Preserve different rollback'
        try:
            if backup.exists():old.unlink()
            else:os.replace(old,backup)
        except PermissionError:time.sleep(2);continue
        try:
            os.replace(stage,target);assert sha(target)==q['clientSha256']
        except BaseException:
            if not old.exists():shutil.copyfile(backup,old)
            raise
        record('installed',path=str(target),backup=str(backup));return


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('qualification',type=Path);install(parser.parse_args().qualification)

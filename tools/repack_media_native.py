"""Reuse byte-identical native tools from a qualified local client release for offline builds."""
from pathlib import Path
import argparse,hashlib,json,zipfile

ROOT=Path(__file__).resolve().parents[1]

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--release',type=Path,required=True);ap.add_argument('--output',type=Path,required=True);a=ap.parse_args()
    a.output.resolve().relative_to((ROOT/'build/verification').resolve());a.output.parent.mkdir(parents=True,exist_ok=True)
    source_hash=hashlib.sha256(a.release.read_bytes()).hexdigest();files={}
    with zipfile.ZipFile(a.release) as source:
        metadata=json.loads(source.read('fabric.mod.json'))
        if metadata['id']!='skywars2_media_client':raise ValueError('Not a local media-client release')
        prefix='skywars2/media/native/windows-x86_64/'
        names=[name for name in source.namelist() if name.startswith(prefix) and not name.endswith('/') and not name.endswith('manifest.properties')]
        assert any(name.endswith('/ffmpeg.exe') for name in names) and any(name.endswith('/ffprobe.exe') for name in names)
        with zipfile.ZipFile(a.output,'w',compression=zipfile.ZIP_DEFLATED) as out:
            for name in names:
                data=source.read(name);target='org/bytedeco/ffmpeg/windows-x86_64/'+name.removeprefix(prefix)
                out.writestr(target,data);files[name]=hashlib.sha256(data).hexdigest()
    report={'sourceReleaseVersion':metadata['version'],'sourceReleaseSha256':source_hash,'nativeFiles':files,'nativeFilesByteIdentical':True}
    a.output.with_suffix('.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'sourceVersion':metadata['version'],'preservedNativeFiles':len(files)}))

if __name__=='__main__':main()

"""Prepare a pinned, offline Windows payload from the audited CMS release, not a development checkout."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED, ZIP_STORED
from hashlib import sha256
import shutil, sys, tarfile, json, urllib.request, subprocess

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
BUILD = REPO / 'codex/cms-exe-x64'
CACHE = BUILD / 'download'
STAGE = BUILD / 'app'
OUT = REPO / 'codex/CMS-Windows-v0.1.2'
CMS = REPO / 'codex/cms-export-20261223/VLStream-CMS-v0.1.0.zip'
PINS = {
    'redis-license.txt': ('abffee3703161c0a6a0cd7f635b2c1ebb3b81bd199e9d18ea89652d678ae4287','https://raw.githubusercontent.com/redis/redis/7.4.11/LICENSE.txt'),
    'packaging-license.txt': ('c71d239df91726fc519c6eb72d318ec65820627232b2f796219e87dcf35d0ab4','https://raw.githubusercontent.com/redis-windows/redis-windows/7.4.11/LICENSE'),
    'mysql.zip': ('28e9eda019d88eff4478d811ea2110b83f02a3966be157fe91cc55def3ab0d4d', 'https://cdn.mysql.com/Downloads/MySQL-8.0/mysql-8.0.46-winx64.zip'),
    'jre.zip': ('24c1162da5716dc261a57544a9a97ab302f5b3bd425ebea68769a39a29af3efe', 'https://github.com/adoptium/temurin8-binaries/releases/download/jdk8u514-b01/OpenJDK8U-jre_x64_windows_hotspot_8u514b01.zip'),
    'node.zip': ('97cde0e6f2bfc44422cdb37ea507ca06f257b8bd70852ee532d44684e46561fc', 'https://nodejs.org/dist/v24.24.0/node-v24.24.0-win-x64.zip'),
    'redis.zip': ('ec629971d76756dd040204297f1a92f43848e7a5f4862d39426beeafcca2a2a9', 'https://github.com/redis-windows/redis-windows/releases/download/7.4.11/Redis-7.4.11-Windows-x64-msys2.zip'),
    'electron.zip': ('995589212d0daceb6e37e828dcc565765c343aba9bf2b7acbc4f912c8b1be3b3', 'https://github.com/electron/electron/releases/download/v45.8.2/electron-v45.8.2-win32-x64.zip'),
    'rcedit.tgz': ('39e3949ea1f187005043fc13acc31eb23887119ed1e4ff8cdb2d202c4a31ed73', 'https://registry.npmjs.org/rcedit/-/rcedit-5.0.2.tgz'),
}

def digest(path):
    s = sha256()
    with path.open('rb') as f:
        for block in iter(lambda: f.read(2**20), b''):
            s.update(block)
    return s.hexdigest()

def copy_stream(stream, dest):
    dest.parent.mkdir(exist_ok=True, parents=True)
    with dest.open('wb') as f:
        shutil.copyfileobj(stream, f, 2**19)

def prepare():
    CACHE.mkdir(exist_ok=True, parents=True)
    if STAGE.exists():
        raise RuntimeError('Use an empty staging directory')
    if digest(CMS) != 'a65736a0761ef0606e73e6dadb7b7d2e5a1206c9436f7e693fcb8c720b039fce':
        raise ValueError('Unexpected CMS archive')
    for name, (expected, url) in PINS.items():
        file = CACHE / name
        if not file.exists():
            with urllib.request.urlopen(url, timeout=240) as response:
                copy_stream(response, file)
        if digest(file) != expected:
            raise ValueError('Checksum mismatch: ' + name)
    for kind in ('cms','mysql','redis','node','jre','electron'):
        with ZipFile(CMS if kind == 'cms' else CACHE / (kind + '.zip')) as archive:
            for entry in archive.infolist():
                if entry.is_dir():
                    continue
                name = entry.filename.replace('\\','/')
                if kind != 'electron':
                    name = name.split('/',1)[1]
                if kind == 'node' and name not in ('node.exe','LICENSE','README.md'):
                    continue
                if kind == 'mysql' and (name.startswith(('docs/','include/')) or 'debug' in name or
                    (name.startswith('lib/') and not name.startswith(('lib/plugin/','lib/private/'))) or
                    (name.startswith('bin/') and not (name.endswith('.dll') or name in ('bin/mysql.exe','bin/mysqld.exe','bin/mysqladmin.exe')))):
                    continue
                if kind == 'redis' and name.lower().endswith(('.bat','.conf')): continue
                if kind == 'electron' and name == 'resources/default_app.asar': continue
                if kind == 'electron' and name == 'electron.exe': name = 'VLStream CMS.exe'
                dest = (STAGE if kind == 'electron' else STAGE/kind) / name
                if not dest.resolve().is_relative_to(STAGE): raise ValueError(name)
                with archive.open(entry) as stream:
                    copy_stream(stream, dest)
    with tarfile.open(CACHE/'rcedit.tgz') as t:
        with t.extractfile('package/bin/rcedit-x64.exe') as stream:
            copy_stream(stream, CACHE/'rcedit.exe')
    # MySQL on Windows needs the same Microsoft C++ runtime distributed with Temurin.
    for dll in ['msvcp140.dll','vcruntime140.dll','vcruntime140_1.dll']:
        shutil.copyfile(STAGE/'jre/bin'/dll, STAGE/'mysql/bin'/dll)
    print('Prepared',STAGE)

def stage_cloud_ui():
    # Mirror OortCloudPopover.vue's desktop-only refresh without importing a Pro
    # build, environment variables, or credentials into the pinned CMS release.
    asset = 'frontend/assets/index-84c71e5a.js'
    with ZipFile(CMS) as archive:
        original = archive.read('VLStream-CMS-v0.1.0/' + asset)
    hook = b'window.addEventListener("modelHubAuthChanged",je)}),lt(()=>r.tenantMode,je)'
    replacement = (b'window.addEventListener("modelHubAuthChanged",je),k().accessToken&&Ze()}),'
                   b'lt(B,open=>{if(open)At()}),lt(()=>r.tenantMode,je)')
    if sha256(original).hexdigest() != 'a042d463b9ae35f66308579b3115878eab0273ab4e7d7d5a7f889a24c4d28962' or original.count(hook) != 1:
        raise ValueError('Unexpected CMS account popover')
    (STAGE / 'cms' / asset).write_bytes(original.replace(hook, replacement))

def sync():
    from device_payload import stage_devices, checked
    from desktop_backend import stage_backend
    checked(CMS, 'a65736a0761ef0606e73e6dadb7b7d2e5a1206c9436f7e693fcb8c720b039fce')
    stage_backend(REPO, CMS, BUILD)
    stage_cloud_ui()
    # All clients now have a real device backend. Restore the original workspace query.
    ws = 'frontend/assets/Workspace-da862bb4.js'
    with ZipFile(CMS) as archive:
        (STAGE/'cms'/ws).write_bytes(archive.read('VLStream-CMS-v0.1.0/' + ws))
    previous = REPO / 'codex/CMS-Windows-v0.1.1/VLStream-CMS-Desktop-0.1.1-win-x64.exe'
    if previous.exists():
        # Keep exactly the released WVP and ZLM payloads in desktop-only updates.
        checked(previous, '3e073f88c394dc5bae64eff60dc1984d933cfb5f31ad24e37581c8d06bdfb342')
        with ZipFile(previous) as archive:
            for name in ('devices/devices.jar','devices/initialize.sql','devices/LICENSE.txt',
                         'media/MediaServer.exe','media/LICENSE.txt'):
                archive.extract(name, STAGE)
    else:
        stage_devices(REPO.parent/'apaas-wvp-server', STAGE/'devices')
        stage_media(checked)
    checked(STAGE/'media/MediaServer.exe', 'adce782132f36bbfaea5a55469af35b81cfbc809ad23102f6fcd1acbceb7a1b3')
    stage_shell()

def stage_media(checked):
    # ZLMediaKit master 0629d2ad72cda3b339b16e1f82042c939b63b2bb, official Windows x64 CI.
    # Place GitHub Actions artifact 17557986712 under download/zlm.zip.
    checked(CACHE/'zlm.zip', 'f8a68411a69c301a4e9cbc0a18b5fca100d1af30ffb5339faf84f51525e577b7')
    media = STAGE/'media'
    media.mkdir(exist_ok=True)
    with ZipFile(CACHE/'zlm.zip') as archive:
        (media/'MediaServer.exe').write_bytes(archive.read('windows/Release/MediaServer.exe'))
    shutil.copyfile(REPO.parent/'ZLMediaKit/LICENSE', media/'LICENSE.txt')

def stage_shell():
    for name in ('redis-license.txt','packaging-license.txt'):
        if digest(CACHE/name)!=PINS[name][0]: raise ValueError(name)
        shutil.copyfile(CACHE/name,STAGE/'redis'/name)
    root = STAGE/'resources/app'
    root.mkdir(parents=True,exist_ok=True)
    for file in (HERE/'app').iterdir():
        if file.is_file(): shutil.copyfile(file, root/file.name)
    shutil.copyfile(BUILD/'VLStream.ico',STAGE/'VLStream.ico')
    shutil.copyfile(BUILD/'Setup.exe',STAGE/'Uninstall.exe')
    shutil.copyfile(HERE/'Desktop.md',STAGE/'Desktop.md')
    if not (BUILD/'branded-0.1.2').exists():
        subprocess.run([CACHE/'rcedit.exe', STAGE/'VLStream CMS.exe','--set-icon',STAGE/'VLStream.ico',
                        '--set-version-string','ProductName','VLStream CMS',
                        '--set-version-string','FileDescription','VLStream CMS',
                        '--set-version-string','CompanyName','OortCloud',
                        '--set-product-version','0.1.2.0'],check=True)
        (BUILD/'branded-0.1.2').touch()
    (STAGE/'desktop.id').write_text('VLStream-CMS-x64-v1',encoding='ascii')

def bundle():
    sync()
    OUT.mkdir(exist_ok=True,parents=True)
    setup = OUT/'VLStream-CMS-Desktop-0.1.2-win-x64.exe'
    files = sorted(f for f in STAGE.rglob('*') if f.is_file())
    manifest = {}
    for f in files:
        key = f.relative_to(STAGE).as_posix()
        if f.is_symlink() or f.name.lower() in ('.env','admin-password.txt','cms-config.js','20-admin.sql','desktop.ini') or f.suffix.lower() in ('.log','.pem','.pfx','.key','.dmp'):
            raise ValueError(key)
        manifest[key] = digest(f)
    shutil.copyfile(BUILD/'Setup.exe', setup)
    # Standard self-extracting ZIP with offsets measured from the PE header.
    with ZipFile(setup, 'a', compression=ZIP_DEFLATED, compresslevel=3) as z:
        for f in files:
            z.write(f,f.relative_to(STAGE).as_posix(),compress_type=ZIP_STORED if f.suffix=='.jar' else ZIP_DEFLATED)
        z.writestr('integrity.txt',''.join(v+'  '+k+'\n' for k,v in manifest.items()))
    if setup.stat().st_size > 1900*1024**2: raise ValueError('Oversize artifact')
    with ZipFile(setup) as f:
        if f.testzip() is not None: raise ValueError('Bad ZIP CRC')
    checksum = digest(setup)
    setup.with_suffix('.exe.sha256').write_text(f'{checksum}  {setup.name}\n',encoding='ascii',newline='\n')
    print(setup.name,setup.stat().st_size,len(manifest),checksum)
if __name__ == '__main__':
    {'prepare':prepare,'sync':sync,'bundle':bundle}[sys.argv[1]]()

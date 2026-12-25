"""Compile the desktop SSO transport against the exact dependencies shipped with CMS."""
from pathlib import Path
from zipfile import ZipFile
from hashlib import sha256
import os, shutil, subprocess


def stage_backend(repo, cms, build):
    jar = build / 'app/cms/backend/vls-stream.jar'
    out = build / 'desktop-java'
    classes = out / 'BOOT-INF/classes'
    libs = out / 'BOOT-INF/lib'
    out.mkdir(exist_ok=True)
    javac = Path(os.environ['JAVA_HOME']) / 'bin/javac.exe'
    version = subprocess.run([javac, '-version'], capture_output=True, check=True)
    if b'javac 1.8.' not in version.stderr + version.stdout:
        raise ValueError('CMS requires a Java 8 compiler')
    # Always start from the pinned release. No development YAML or other
    # classes from the developer's target directory belong in this archive.
    with ZipFile(cms) as base:
        with base.open('VLStream-CMS-v0.1.0/backend/vls-stream.jar') as src, jar.open('wb') as dst:
            shutil.copyfileobj(src, dst)
    client = 'com/ruoyi/web/controller/compat/tenant/PlatformTenantClient'
    target = 'BOOT-INF/classes/' + client + '.class'
    source = repo / 'VLStream-Cloud-Backend-Server/vls-stream/ruoyi-admin/src/main/java' / (client + '.java')
    model_source = Path(__file__).with_name('DesktopLlmProviderService.java')
    model_target = 'BOOT-INF/classes/com/ruoyi/web/controller/config/DesktopLlmProviderService.class'
    prefixes = ('ruoyi-common-', 'ruoyi-framework-', 'spring-context-', 'spring-core-', 'spring-beans-',
                'ruoyi-vlstream-', 'spring-tx-', 'mybatis-', 'jackson-annotations-',
                'javax.servlet-api-', 'commons-lang3-', 'hutool-core-', 'hutool-json-', 'hutool-http-')
    with ZipFile(jar) as original:
        if sha256(original.read(target)).hexdigest() != 'c4041bd8f53b2de89794be253a7beae5a7e6af0b11f52b8a1f33680409b7bdcc':
            raise ValueError('Unexpected CMS verifier version')
        for f in original.namelist():
            if (f.startswith('BOOT-INF/lib/') and Path(f).name.startswith(prefixes)) or (
                    f.startswith('BOOT-INF/classes/com/ruoyi/web/controller/compat/tenant/') and f.endswith('.class')):
                original.extract(f, out)
        subprocess.run([javac, '-proc:none', '-encoding', 'UTF-8', '-classpath',
                        str(classes) + os.pathsep + str(libs / '*'), '-d', classes, source, model_source], check=True)
        updated = (out / target).read_bytes()
        if b'vlstream.cms.desktop' not in updated:
            raise ValueError('Desktop SSO transport missing')
        with ZipFile(out / 'vls-stream.jar', 'w') as result:
            for item in original.infolist():
                result.writestr(item, updated if item.filename == target else original.read(item))
            result.write(out / model_target, model_target)
    (out / 'vls-stream.jar').replace(jar)

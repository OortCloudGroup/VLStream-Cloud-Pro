"""Prepare a standalone device service from VLStream-Cloud-Lite at 25eac5e4."""
from hashlib import sha256
from pathlib import Path
from io import BytesIO
from zipfile import ZipFile, ZIP_STORED, ZIP_DEFLATED
import re
import shutil
import sys
import yaml

SERVICE_SHA = '159fc218092a08fc28bb3913b2f209fc893c478339d0373bd80cf2bf46dfaa3f'
SQL_SHA = '04e1324f82cc91a29b9106fa49b3de775a007c91b1295a43d0c1579443bfa416'


def checked(file, expected):
    digest = sha256()
    with file.open('rb') as stream:
        for block in iter(lambda: stream.read(1 << 20), b''):
            digest.update(block)
    if digest.hexdigest() != expected:
        raise ValueError('Device payload requires review: ' + file.name)


def config(name, content):
    doc = yaml.safe_load(content)
    if name == 'application.yml':
        doc['server']['ssl'] = dict(enabled=False)
        doc['server']['address'] = '127.0.0.1'
        doc['logging']['level']['com.ruoyi'] = 'INFO'
        doc['ruoyi'].update(profile='./uploads', addressEnabled=False, publicCode='${TOKEN_SECRET}')
        doc['swagger']['enabled'] = False
        doc['spring']['flyway'].update(url='${DB_URL}', user='${DB_USERNAME}', password='${DB_PASSWORD}')
        doc['spring']['redis'].update(host='127.0.0.1', port='${REDIS_PORT}', password='${REDIS_PASSWORD}')
        doc['token'].update(secret='${TOKEN_SECRET}', verifyTokenAddress='http://127.0.0.1:1',
                            vlstreamVerifyTokenAddress='${VLSTREAM_VERIFY_TOKEN}')
        doc['sip'].update(ip='127.0.0.1', port='${SIP_PORT}', password='${SIP_PASSWORD}')
        doc['media'].update(ip='${ZLMEDIAKIT_HOST}', secret='${ZLMEDIAKIT_SECRET}')
        doc['isup'].update(IP='127.0.0.1', route='./route.json', isupKey='${SIP_PASSWORD}')
        doc['isup-linux64'].update(iSUPKey='${SIP_PASSWORD}')
        doc['just-auth']['gitee'] = {k: '' for k in doc['just-auth']['gitee']}
        doc['vlstream']['mqtt'].update(host='${VLSTREAM_MQTT_HOST:127.0.0.1}', port='${VLSTREAM_MQTT_PORT:1883}',
                                       username='${VLSTREAM_MQTT_USERNAME:}', password='${VLSTREAM_MQTT_PASSWORD:}')
        doc['vlstream']['device'].update({'tenant-binding-secret': '${VLSTREAM_DEVICE_TENANT_BINDING_SECRET}',
                                          'multi-tenant-default-tenant-id': '000000'})
        doc['vlstream']['firmware'].update({'endpoint': 'http://127.0.0.1:1', 'public-endpoint': '',
            'access-key': '', 'secret-key': '', 'platform-base-url': '${VLSTREAM_WVP_PUBLIC_URL}'})
    else:
        druid = doc['spring']['datasource']['druid']
        druid['master'] = dict(url='${DB_URL}', username='${DB_USERNAME}', password='${DB_PASSWORD}')
        druid.update(initialSize=2, minIdle=2, maxActive=25, webStatFilter=dict(enabled=False), statViewServlet=dict(enabled=False))
    text = yaml.safe_dump(doc, sort_keys=False, allow_unicode=True)
    if re.search(r'192\.168\.|10\.\d+\.\d+\.|\b[A-Za-z]:[/\\]', text):
        raise ValueError('Review network or filesystem settings: ' + name)
    return text.encode()


def module(data):
    # Exclude site provisioning secrets, test models and development utilities.
    output = BytesIO()
    with ZipFile(BytesIO(data)) as src, ZipFile(output, 'w', ZIP_DEFLATED) as dest:
        for item in src.infolist():
            # No proprietary camera SDK in this package. Skip its unconditional Windows
            # startup runner and its fixed-port native bridge. Keep the protocol/DB APIs.
            if item.filename.startswith(('model/', 'vlstream-factory.properties')) or item.filename.endswith((
                    '.jks', '.pem', '.p12', '.key', '/HaikangCommandLineRunnerImpl.class', '/ZlmService.class',
                    '/RtspTestController.class', '/CameraDetection.class', '/RtspStreamTask.class', '/OnvifTools.class')):
                continue
            content = src.read(item)
            if item.filename.endswith('/CameraDetectionTool.class') and b'rtmp://192.168.' in content:
                # Never forward demo streams to a development network. The native demo
                # detector is not part of the local CMS device service.
                def local_target(found):
                    return b'rtmp://127.0.0.1:1/'.ljust(len(found[0]), b'/')
                content = re.sub(rb'rtmp://192\.168\.\d+\.\d+(?::\d+)?/', local_target, content)
            dest.writestr(item, content)
    return output.getvalue()


def stage_devices(base, dest):
    jar = base/'ruoyi-admin/target/ruoyi-admin.jar'
    schema = base/'deploy/release/sql/init/10-ry-wvp.sql'
    checked(jar, SERVICE_SHA)
    checked(schema, SQL_SHA)
    dest.mkdir(parents=True, exist_ok=True)
    with ZipFile(jar) as src, ZipFile(dest/'devices.jar', 'w') as out:
        for item in src.infolist():
            name = item.filename
            if name.endswith(('.jks', '.pem', '.p12', '.key', '/jwk.json', '/route.json')):
                continue
            if name.startswith('BOOT-INF/lib/') and re.search(r'-(linux|macosx|android|ios|windows-x86-|windows-x86\.)', name):
                continue
            content = src.read(item)
            if name in ('BOOT-INF/classes/application.yml', 'BOOT-INF/classes/application-druid.yml'):
                content = config(Path(name).name, content)
            elif name == 'BOOT-INF/classes/logback.xml':
                content = content.replace(b'/home/ruoyi/logs', b'./logs')
            elif name.startswith('BOOT-INF/lib/ruoyi-'):
                content = module(content)
            elif name == 'BOOT-INF/classpath.idx':
                content = b'\n'.join(line for line in content.splitlines() if not re.search(rb'-(linux|macosx|android|ios|windows-x86-|windows-x86\.)', line)) + b'\n'
            out.writestr(item, content, compress_type=ZIP_STORED if name.endswith('.jar') else item.compress_type)
    sql = schema.read_text(encoding='utf-8')
    sql = '\n'.join(line for line in sql.splitlines() if not line.upper().startswith(('DROP TABLE', 'INSERT INTO ' + chr(96) + 'sys_job' + chr(96)))
                    and not any(k in line for k in ("'amap.security.key'", "'amap.key'", "'sys.user.initPassword'")))
    sql, count = re.subn(r'\$2[aby]\$\d\d\$[A-Za-z0-9./]{53}', '__WVP_DISABLED_LOGIN__', sql)
    if count != 1 or re.search(r'(?im)^\s*(?:drop|truncate|use|delete)\s', sql):
        raise ValueError('Unsafe device schema')
    (dest/'initialize.sql').write_text(sql + '\n', encoding='utf-8', newline='\n')
    shutil.copyfile(base/'LICENSE', dest/'LICENSE.txt')


if __name__ == '__main__':
    stage_devices(Path(sys.argv[1]), Path(sys.argv[2]))

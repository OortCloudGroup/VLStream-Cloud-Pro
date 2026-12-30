"""Disposable, loopback-only MQTT 3.1.1 lab. Run from the Pro checkout."""
import argparse
from datetime import datetime, timedelta, timezone
import json
import os
from pathlib import Path
import queue
import re
import secrets
import shutil
import ssl
import subprocess
import time

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.hazmat.primitives.serialization import pkcs12
from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID
import paho.mqtt.client as mqtt
from samples import SAMPLES

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
BASE = ROOT / "codex/italy-pro/mqtt"
NAME = "vls-italy-mqtt-lab"
PORT = 28883
TOPIC = "vlstream/v2.2/dev/cam-demo-01/bus"
FILTER = "vlstream/v2.2/dev/+/bus"


def certificate(name, ca=None, expired=False):
    now = datetime.now(timezone.utc)
    key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    subject = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, name)])
    issuer, signer = (ca[0].subject, ca[1]) if ca else (subject, key)
    b = (x509.CertificateBuilder().subject_name(subject).issuer_name(issuer)
         .serial_number(x509.random_serial_number()).public_key(key.public_key())
         .not_valid_before(now - timedelta(days=2))
         .not_valid_after(now + timedelta(days=-1 if expired else 2))
         .add_extension(x509.BasicConstraints(ca=not ca, path_length=None), critical=True))
    if ca:
        server = name == "server"
        usage = ExtendedKeyUsageOID.SERVER_AUTH if server else ExtendedKeyUsageOID.CLIENT_AUTH
        b = b.add_extension(x509.ExtendedKeyUsage([usage]), critical=False)
        if server:
            b = b.add_extension(x509.SubjectAlternativeName([x509.DNSName("localhost")]), False)
    cert = b.sign(signer, hashes.SHA256())
    folder = BASE / "broker" if name in ("server", "ca") else BASE
    (folder / (name + ".pem")).write_bytes(cert.public_bytes(serialization.Encoding.PEM))
    if ca:
        (folder / (name + ".key")).write_bytes(key.private_bytes(serialization.Encoding.PEM,
            serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    return cert, key


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True).strip()


def start():
    (BASE / "broker").mkdir(parents=True, exist_ok=False)
    ca = certificate("ca")
    certificate("server", ca)
    for name in ("cam-demo-01", "cam-demo-02", "wvp-lab", "unlisted"):
        certificate(name, ca)
    certificate("expired", ca, True)
    certificate("untrusted", certificate("other-ca"))
    cert, key = certificate("pro-lab", ca)
    password = secrets.token_hex(16)
    (BASE / "store.pass").write_text(password, encoding="ascii")
    (BASE / "pro.p12").write_bytes(pkcs12.serialize_key_and_certificates(
        b"pro-lab", key, cert, [ca[0]], serialization.BestAvailableEncryption(password.encode())))
    server = docker("run", "-d", "--rm", "--name", NAME, "--label", "vls.lab=italy",
                    "-p", f"127.0.0.1:{PORT}:8883", "-e", "EMQX_NODE__COOKIE",
                    "-v", f"{BASE / 'broker'}:/run/vls:ro", "-v", f"{HERE / 'broker'}:/opt/vls:ro",
                    "-v", f"{HERE / 'broker/emqx.conf'}:/opt/emqx/etc/emqx.conf:ro",
                    "emqx/emqx:5.4")
    (BASE / "container").write_text(server)
    for _ in range(50):
        if subprocess.run(["docker", "exec", server, "emqx", "ping"],
                          stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0:
            break
        time.sleep(0.5)
    else:
        raise RuntimeError("broker startup failed")
    result = docker("exec", server, "emqx", "eval",
                    '{ok,M,B}=compile:file("/opt/vls/vls_bus_guard.erl",[binary,return_errors]),'
                    '{module,M}=code:load_binary(M,"guard",B), M:start().')
    print("EMQX guard", result)
    if "ok" not in result:
        raise RuntimeError("guard not ready")


def stop():
    marker = BASE / "container"
    if marker.exists():
        cid = marker.read_text().strip()
        if not re.fullmatch("[a-f0-9]{64}", cid):
            raise RuntimeError("invalid container marker")
        if docker("ps", "-aq", "--no-trunc", "--filter", "id=" + cid, "--filter", "label=vls.lab=italy") == cid:
            docker("stop", cid)
    if BASE.is_dir() and BASE.resolve() == ROOT / "codex/italy-pro/mqtt":
        shutil.rmtree(BASE)


class Client:
    def __init__(self, name, host="localhost", ca=None, claim=None):
        self.messages = queue.Queue()
        self.subs = queue.Queue()
        self.connected = queue.Queue()
        ctx = ssl.create_default_context(cafile=str(BASE / (ca or "broker/ca.pem")))
        if name:
            ctx.load_cert_chain(BASE / (name + ".pem"), BASE / (name + ".key"))
        c = self.c = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=claim or name or "none",
                                 protocol=mqtt.MQTTv311, reconnect_on_failure=False)
        c.tls_set_context(ctx)
        if claim:
            c.username_pw_set(claim)
        c.on_connect = lambda c, u, flags, rc, p: self.connected.put(rc)
        c.on_subscribe = lambda c, u, mid, codes, p: self.subs.put(codes[0])
        c.on_message = lambda c, u, m: self.messages.put(json.loads(m.payload))
        c.connect(host, PORT, keepalive=20)
        c.loop_start()
        try:
            if self.connected.get(timeout=2).is_failure:
                raise ConnectionError("denied")
        except BaseException:
            self.close()
            raise

    def subscribe(self, topic=TOPIC):
        self.c.subscribe(topic, qos=1)
        return not self.subs.get(timeout=3).is_failure

    def send(self, obj, topic=TOPIC, retain=False, qos=1):
        msg = self.c.publish(topic, json.dumps(obj), qos=qos, retain=retain)
        msg.wait_for_publish(3)
        assert msg.is_published()

    def close(self):
        self.c.disconnect()
        self.c.loop_stop()


def check():
    for kw in (dict(name=None), dict(name="expired"), dict(name="untrusted"),
               dict(name="cam-demo-01", host="127.0.0.1"), dict(name="cam-demo-01", ca="other-ca.pem")):
        try:
            Client(**kw).close()
        except (ssl.SSLError, ConnectionError, queue.Empty):
            continue
        raise AssertionError("unexpected TLS success")
    pro, wvp = Client("pro-lab"), Client("wvp-lab")
    camera, other = Client("cam-demo-01", claim="pro-lab"), Client("cam-demo-02")
    unknown = Client("unlisted")
    try:
        assert pro.subscribe(FILTER) and wvp.subscribe(FILTER)
        assert camera.subscribe() and not camera.subscribe(FILTER)
        assert not other.subscribe() and not unknown.subscribe()
        camera.send(SAMPLES[0])
        assert pro.messages.get(timeout=2) == wvp.messages.get(timeout=2) == camera.messages.get(timeout=2) == SAMPLES[0]
        pro.send(SAMPLES[4])
        for c in (pro, wvp, camera):
            assert c.messages.get(timeout=2) == SAMPLES[4]
        # Check the service split on the actual bidirectional topic before starting Pro.
        wvp_messages = [dict(SAMPLES[4], mainBizType=main, subBizType=sub) for main, sub in
                        (("device", "state"), ("aiBiz", "modelReport"), ("device", "firmwareDeploy"))]
        smart = dict(SAMPLES[4], subBizType="smartRule", payload={"operate": "getConfig"})
        for sender, message in [(wvp, item) for item in wvp_messages] + [(pro, smart)]:
            sender.send(message)
            for c in (pro, wvp, camera):
                assert c.messages.get(timeout=2) == message
        illegal = [(camera, SAMPLES[4], {}), (wvp, SAMPLES[4], {}), (other, SAMPLES[0], {}),
                   (camera, dict(SAMPLES[0], deviceId="cam-demo-02"), {}),
                   (pro, SAMPLES[0], {}), (camera, SAMPLES[0], {"retain": True}),
                   (camera, SAMPLES[0], {"qos": 0}), (unknown, SAMPLES[0], {})]
        illegal.extend([(pro, item, {}) for item in wvp_messages])
        illegal.extend([(wvp, smart, {}), (camera, dict(SAMPLES[0], protocolVersion="3.0"), {}),
                        (camera, dict(SAMPLES[0], msgDir="unknown"), {})])
        for c, data, opts in illegal:
            c.send(data, **opts)
        time.sleep(.5)
        for c in (pro, wvp, camera):
            assert c.messages.empty(), c.messages.get_nowait()
        print(f"TLS rejects 5/5, subscription ACL 6/6, valid directions 6/6, rejected publications {len(illegal)}/{len(illegal)}")
    finally:
        for c in (pro, wvp, camera, other, unknown):
            c.close()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["start", "check", "stop"])
    os.environ["EMQX_NODE__COOKIE"] = secrets.token_hex(24)
    globals()[parser.parse_args().action]()

"""End-to-end tests for the two isolated lab identities. Never run with a field tenant."""
import copy
from datetime import datetime, timedelta, timezone
import os
import time
import unittest
from urllib.parse import urlencode
from uuid import uuid4
import requests

from samples import SAMPLES, examples
from provision import BASE, request
from simulator import Camera, CAM, SECOND, packet, levels, stamp, utc

MIC = "mic-demo-01"
AUX = "mic-demo-02"


def latest(device=MIC):
    return request("GET", "/observations/" + device + "/latest")


def history(kind, device=MIC, **params):
    query = urlencode(dict(kind=kind, **params))
    return request("GET", "/observations/" + device + "/history?" + query)


def shadow():
    return request("GET", "/devices/" + MIC + "/shadow")["reported"]


def save(device, settings):
    return request("PUT", "/observations/" + device + "/settings", settings)


def result(camera, message, expect=200):
    camera.send(message)
    deadline = time.monotonic() + (6 if expect else 1.2)
    while time.monotonic() < deadline:
        reply = camera.receive(.1)
        if not reply or reply["payload"].get("sourceMsgId") != message["messageId"]:
            continue
        assert reply["payload"]["code"] == expect, (reply["subBizType"], reply["payload"])
        assert reply["msgDir"] == "platform2dev"
        for field in ["mainBizType", "subBizType", "deviceId", "protocolVersion"]:
            assert reply[field] == message[field]
        return reply
    if expect:
        raise AssertionError("no business reply for " + message["subBizType"])


def fresh(message, **fields):
    other = copy.deepcopy(message)
    other["messageId"] = str(uuid4())
    other["payload"].update(fields)
    return other


class ReportTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if BASE != "http://127.0.0.1:28085/vls/iot" or not os.environ.get("VLS_LAB_SESSION"):
            raise RuntimeError("Only a disposable loopback lab may be used")
        cls.old = {device: latest(device)["settings"] for device in (MIC, AUX)}
        cls.primary = Camera()
        cls.secondary = Camera(SECOND)

    @classmethod
    def tearDownClass(cls):
        cls.primary.close()
        cls.secondary.close()
        for device, original in cls.old.items():
            save(device, dict(original, revision=latest(device)["settings"]["revision"]))

    def send(self, message, code=200):
        return result(self.primary if message["deviceId"] == CAM else self.secondary, message, code)

    def test_documented_reports_and_ack_replay(self):
        for item in SAMPLES[:4]:
            reply = self.send(item)
            self.assertEqual(reply["payload"]["errCode"], 0)
            if item["subBizType"] == "passengerFlowReport":
                self.assertEqual(reply["payload"], examples()["E-ack-200"]["payload"])
            self.assertEqual(self.send(item), reply)
            resent = self.send(fresh(item))
            self.assertNotEqual(resent["messageId"], reply["messageId"])
        records = history("flow", CAM, **{"from": 1797415260000, "to": 1797415260001})
        self.assertEqual([(r["enter_count"], r["leave_count"]) for r in records], [(2, 1)])

    def test_record_and_message_conflicts(self):
        a = packet(3)
        self.send(a)
        self.send(fresh(a, confidence=.11), 409)
        changed = copy.deepcopy(a)
        changed["payload"]["record_id"] = str(uuid4())
        self.send(changed, 409)
        self.assertEqual([r["record_id"] for r in history("sound")].count(a["payload"]["record_id"]), 1)

    def test_late_interval_zero_gap_and_overlap(self):
        end = datetime(2026, 12, 18, 8, 0, tzinfo=timezone.utc)
        zero = packet(0, end, record_id="test-zero", enter_count=0, leave_count=0)
        gap = packet(0, end + timedelta(minutes=1), record_id="test-gap", observed=False)
        for key in ("enter_count", "leave_count"):
            del gap["payload"][key]
        self.send(gap)
        self.send(zero)
        self.send(fresh(zero, record_id=str(uuid4())), 409)
        self.send(fresh(gap, record_id=str(uuid4()), enter_count=0), 400)
        rows = history("flow", CAM, rule="gate-01", **{"from": int(end.timestamp()*1000), "to": int(end.timestamp()*1000)+60001})
        self.assertEqual(len(rows), 2)
        self.assertFalse(rows[0]["observed"])
        self.assertNotIn("enter_count", rows[0])
        self.assertEqual((rows[1]["enter_count"], rows[1]["leave_count"]), (0, 0))
        self.assertGreaterEqual(latest(CAM)["flows"]["gate-01"]["sampledMs"], rows[0]["sampledMs"])

    def test_no_interval_on_snapshot_only_camera_or_unbound_rule(self):
        self.send(packet(0, camera=SECOND), None)
        self.send(packet(0, rule_id="other-gate"), None)

    def test_unbound_cross_camera_sensor_and_missing_identity(self):
        before = latest(AUX).get("sound")
        self.send(packet(3, sensor_id=AUX), None)
        self.send(packet(3, sensor_id="no-such-sensor"), None)
        message = packet(3)
        del message["payload"]["sensor_id"]
        self.send(message, None)  # no inline audio event on the gateway model
        self.assertEqual(latest(AUX).get("sound"), before)

    def test_illegal_fields_and_clock(self):
        for obj in [packet(3, confidence=1.1), packet(3, raw_label=""), packet(3, audio_url="forbidden"),
                    packet(1, tenantId="invalid"), packet(1, utc()+timedelta(days=1)), packet(3, confidence="0.7"),
                    packet(2, doa_angle=-1), packet(0, enter_count=-1), packet(3, raw_label="x"*16500)]:
            self.send(obj, 400)

    def test_levels_drop_invalid_channels_and_old_readings(self):
        when = utc()
        msg = levels(when)
        self.send(msg)
        a = shadow()
        self.assertEqual(a["mic7_dbfs"], 0)
        self.assertEqual(a["mic2_status"], "uncalibrated")
        self.assertEqual(a["mic5_status"], "fault")
        for key in ("mic2_dba", "mic5_dbfs", "mic5_dba"):
            self.assertNotIn(key, a)
        self.send(packet(1, when-timedelta(seconds=10)))
        self.assertEqual(shadow()["mic7_dbfs"], 0)
        short = packet(1, channels=[dict(channel=1, status="ok", rms_dbfs=-15, laeq_dba=43)])
        self.send(short)
        b = shadow()
        self.assertEqual(b["mic7_status"], "no_sample")
        self.assertNotIn("mic7_dbfs", b)
        self.assertNotIn("mic7_dba", b)
        self.assertEqual(b["mic1_dbfs"], -15)
        self.send(packet(1, channels=short["payload"]["channels"]*2), 400)

    def test_doa_time_and_invalid_clearing(self):
        s = latest()["settings"]
        save(MIC, dict(s, offset=0, clockwise=True, timeoutSeconds=3))
        old_level = latest().get("level")
        for deg in [90, 180, 270, 359, 0]:
            self.send(packet(2, doa_angle=deg))
            self.assertEqual(latest()["doa"]["relative_angle"], deg)
        rejected = self.send(examples()["F-invalid-angle"], 400)
        self.assertEqual(rejected["payload"], examples()["G-ack-400"]["payload"])
        self.assertEqual(shadow()["doa_angle"], 0)
        invalid = packet(2, doa_valid=False)
        del invalid["payload"]["doa_angle"]
        self.send(invalid)
        self.send(packet(2, utc()-timedelta(seconds=30)))
        self.assertFalse(latest()["doa"]["doa_valid"])
        self.assertNotIn("doa_angle", shadow())
        self.assertEqual(latest().get("level"), old_level)

    def test_sector_direction_mapping_and_conflict(self):
        original = latest()["settings"]
        save(MIC, dict(original, channels=[7, 2, 1, 4, 5, 6], offset=10, clockwise=False))
        with self.assertRaises((requests.HTTPError, ValueError)):
            save(MIC, original)
        self.send(packet(2, doa_angle=20))
        self.assertEqual(latest()["doa"]["relative_angle"], 350)
        sector = packet(2, sector=dict(name="A", start=355, end=25))
        del sector["payload"]["doa_angle"]
        self.send(sector)
        row = latest()["doa"]
        self.assertEqual((row["relative_start"], row["relative_end"]), (345, 15))
        self.assertEqual(row["channels"][0], 7)
        self.assertNotIn("relative_angle", row)
        self.assertNotIn("doa_angle", shadow())

    def test_threshold_cooldown_isolation_and_multiple_labels(self):
        version = str(uuid4())
        for d in (MIC, AUX):
            settings = latest(d)["settings"]
            for label in settings["labels"]:
                label.update(enabled=True, model=version, threshold=.5, cooldown=30)
            save(d, settings)
        moment = utc()
        obs = str(uuid4())
        low = packet(3, moment, model_version=version, confidence=.49)
        self.send(low)
        self.assertTrue(latest()["sound"]["low_confidence"])
        self.assertFalse(latest()["sound"]["alarm"])
        for label, code in [("Music", "music"), ("Crowd", "crowd"), ("Shout", "shouting"),
                            ("Traffic", "traffic"), ("Other", "other"), ("unmapped", "unknown")]:
            msg = packet(3, moment, raw_label=label, confidence=.50, observation_id=obs, model_version=version)
            self.assertEqual(self.send(msg), self.send(msg))
            self.send(fresh(msg))
            found = [row for row in history("sound", category=code) if row.get("observation_id") == obs]
            self.assertEqual(len(found), 1)
            self.assertEqual(found[0]["alarm"], code != "unknown")
            self.assertNotIn("direction", found[0])
            self.assertFalse({"audio", "attachment", "clip", "url", "media"} & set(found[0]))
        self.send(packet(2, moment, observation_id=obs))
        self.send(packet(2, moment, observation_id=obs), 409)
        rows = history("sound", **{"from": int(moment.timestamp()*1000), "to": int(moment.timestamp()*1000)+1})
        self.assertEqual(len([r for r in rows if r.get("direction", {}).get("observation_id") == obs]), 6)
        self.assertNotIn("direction", next(row for row in rows if row["record_id"] == low["payload"]["record_id"]))
        self.send(packet(3, model_version=version))
        self.assertTrue(latest()["sound"]["cooling"])
        self.assertFalse(latest()["sound"]["alarm"])
        self.send(packet(3, camera=SECOND, observation_id=obs, model_version=version))
        self.assertTrue(latest(AUX)["sound"]["alarm"])
        self.assertNotIn("direction", history("sound", AUX)[0])

    def test_disconnected_replay(self):
        msg = packet(3, raw_label="reconnect")
        reply = self.send(msg)
        self.primary.close()
        type(self).primary = Camera()
        self.assertEqual(self.send(msg), reply)
        self.assertEqual(len([r for r in history("sound") if r["record_id"] == msg["payload"]["record_id"]]), 1)

    def test_without_session_is_denied(self):
        for target in ("latest", "history?kind=level"):
            response = requests.get(BASE + "/observations/" + MIC + "/" + target, timeout=4)
            self.assertTrue(response.status_code in (401, 403) or response.json()["code"] in (401, 403, 4004))
            self.assertNotIn("sampledMs", response.text)


if __name__ == "__main__":
    unittest.main()

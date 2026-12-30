"""Test REST + MQTT §4.11 read, save, conflict and cumulative-counter fallback on the lab only."""
import copy
import os
from threading import Event, Thread
import unittest
import requests

from provision import BASE
from simulator import Camera, CAM, SECOND, flow_rule
from test_reports import latest, history


def smart(device, op, payload=None, expected=200):
    token = os.environ["VLS_LAB_SESSION"]
    res = requests.request("GET" if payload is None else "POST", BASE.removesuffix("/iot") + "/smart-rules/" + op,
        params={"deviceId": device} if payload is None else {}, timeout=20,
        json=None if payload is None else dict(payload, deviceId=device),
        headers={"Blade-Auth": "bearer " + token, "Authorization": "Bearer " + token, "tenantid": "000000"})
    body = res.json()
    code = body.get("code", res.status_code)
    assert code == expected, (op, code, str(body.get("msg", ""))[:100])
    data = body.get("data")
    # The existing REST serializer sends BigDecimal as strings. Mirror serializeCanonicalSmartRule.
    if code == 200 and op == "config":
        for rule in data["rules"]:
            for point in rule["parameters"]["geometry"]["points"]:
                for axis in ("x", "y"):
                    point[axis] = float(point[axis])
    return data


class SmartTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.stop = Event()
        cls.first = Camera()
        cls.second = Camera(SECOND)
        cls.extra = dict(flow_rule(), id="gate-secondary", name="保留规则", enabled=False)
        cls.first.rules.append(cls.extra)
        cls.threads = []

        def process(camera):
            while not cls.stop.is_set():
                camera.receive(.05)

        for obj in (cls.first, cls.second):
            thread = Thread(target=process, args=(obj,), daemon=True)
            thread.start()
            cls.threads.append(thread)

    @classmethod
    def tearDownClass(cls):
        cls.stop.set()
        for thread in cls.threads:
            thread.join(timeout=2)
        cls.first.close()
        cls.second.close()

    def test_capabilities_config_and_full_readback(self):
        self.assertIn("passenger_flow", smart(CAM, "capabilities")["execution_event_types"])
        before = latest(CAM).get("flows")
        data = smart(CAM, "config")
        self.assertEqual(data["rules"][0]["parameters"]["counting_mode"], "directional")
        points = data["rules"][0]["parameters"]["geometry"]["points"]
        points[0]["x"] = .325
        update = dict(revision=data["revision"], rules=data["rules"])
        saved = smart(CAM, "config", update)
        self.assertTrue(saved["saved"])
        verified = smart(CAM, "config")
        self.assertEqual(verified["rules"], data["rules"])
        self.assertEqual(verified["rules"][1], self.extra)
        self.assertEqual(verified["revision"], data["revision"]+1)
        smart(CAM, "config", update, 409)
        self.assertEqual(smart(CAM, "config")["revision"], verified["revision"])
        self.assertEqual(latest(CAM).get("flows"), before)

    def test_recording_upload_storage_email_and_reference_do_not_reach_device(self):
        data = smart(CAM, "config")
        actions = list(self.first.actions)
        for key in ("recording", "upload_center", "storage", "email_linkage"):
            rules = copy.deepcopy(data["rules"])
            rules[0]["linkage_mode"][key] = True
            if key == "recording":
                rules[0]["linkage_mode"]["upload_center"] = True
            smart(CAM, "config", dict(revision=data["revision"], rules=rules), 400)
        smart(CAM, "reference", dict(rule_id="gate-01", revision=data["revision"]), 403)
        self.assertEqual(actions, self.first.actions)

    def test_snapshot_only_differences_and_instance_boundary(self):
        data = smart(SECOND, "config")
        smart(SECOND, "config")
        flow = latest(SECOND)["flows"]["gate-01"]
        self.assertEqual(flow["source"], "runtime")
        self.assertEqual(flow["instance"], data["runtime_instance"])
        self.assertEqual((flow["enter_count"], flow["leave_count"]), (2, 1))
        self.second.instance += "-new"
        smart(SECOND, "config")
        row = history("flow", SECOND, limit=1)[0]
        self.assertFalse(row["observed"])
        self.assertEqual(row["reason"], "reset")
        self.assertNotIn("enter_count", row)


if __name__ == "__main__":
    unittest.main()

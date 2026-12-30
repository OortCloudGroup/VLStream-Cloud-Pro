"""Lab-only owner and connectivity changes. Requires wvp_fixture.py on the loopback port."""
import json
import os
import unittest
import requests
from wvp_fixture import STATE
from simulator import CAM, Camera, packet
from test_reports import BASE, latest, result, MIC


class OwnerTest(unittest.TestCase):
    def setUp(self):
        self.assertFalse(STATE.exists(), "Another test owns the fixture")
        self.addCleanup(STATE.unlink, missing_ok=True)

    def test_changed_wvp_owner_denies_reads_and_ingestion(self):
        before = latest().get("sound")
        STATE.write_text(json.dumps({CAM: {"tenantId": "different"}}))
        camera = Camera()
        try:
            result(camera, packet(3), None)
            for action in ("latest", "history?kind=sound"):
                token = os.environ["VLS_LAB_SESSION"]
                body = requests.get(BASE + "/observations/" + MIC + "/" + action,
                                    headers={"Blade-Auth": "bearer " + token, "Authorization": "Bearer " + token,
                                             "tenantid": "000000"}, timeout=5).json()
                self.assertEqual(body["code"], 403)
                self.assertNotIn("sampledMs", str(body))
        finally:
            camera.close()
        STATE.unlink()
        self.assertEqual(latest().get("sound"), before)

    def test_wvp_offline_makes_the_whole_array_offline(self):
        STATE.write_text(json.dumps({CAM: {"online": False}}))
        self.assertFalse(latest(CAM)["online"])
        self.assertFalse(latest()["online"])


if __name__ == "__main__":
    unittest.main()

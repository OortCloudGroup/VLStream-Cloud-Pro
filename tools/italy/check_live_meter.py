"""Run while simulator.py streams MIC 7 = 0 dBFS and MIC 2 is uncalibrated, for at least 90 seconds."""
import time
import unittest

from test_reports import latest, MIC, request


class LiveMeterTest(unittest.TestCase):
    def test_valid_zero_duration_cooldown_and_missing_data(self):
        current = latest()
        self.assertTrue(current["online"])
        self.assertLess(current["serverMs"] - current["level"]["sampledMs"], 3000)
        profile = request("GET", "/devices/" + MIC + "/runtime-profile")
        base = "/products/" + profile["product"]["id"]
        triggers = base + "/triggers"
        self.assertFalse(request("GET", triggers), "Only a blank disposable trigger set may be used")

        def rule(field, minimum, minutes=0):
            data = request("POST", triggers, dict(name="lab_" + field + "_" + str(minutes), identifier=field,
                           conditionOp="GTE", thresholdX=minimum, durationMinutes=minutes, cooldownSeconds=120,
                           notifyChannelsJson="[]", notifyContactsJson="[]", linkageEnabled=0, enabled=1))
            self.addCleanup(request, "DELETE", triggers + "/" + data["id"])
            return data["id"]

        absent = rule("mic2_dba", 0)
        fault = rule("mic5_dbfs", -100)
        zero = rule("mic7_dbfs", 0)
        start = time.monotonic()
        sustained = rule("mic7_dba", 60, 1)
        while True:
            logs = request("GET", base + "/alarm-logs")
            elapsed = time.monotonic() - start
            hits = [item["triggerId"] for item in logs if item["deviceId"] == MIC]
            self.assertNotIn(absent, hits)
            self.assertNotIn(fault, hits)
            if elapsed > 5:
                self.assertEqual(hits.count(zero), 1)
            if sustained in hits:
                self.assertGreaterEqual(elapsed, 60)
                self.assertEqual(hits.count(sustained), 1)
                print("One valid zero alarm and one sustained alarm, no invalid readings, elapsed %.1fs" % elapsed)
                return
            self.assertLess(elapsed, 85, "No continuous minute of valid calibrated readings")
            time.sleep(2)


if __name__ == "__main__":
    unittest.main()

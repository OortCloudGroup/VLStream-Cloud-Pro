"""Inject a single receipt failure in the disposable Italy MySQL database only."""
import os
import unittest
from uuid import uuid4

import pymysql

from simulator import Camera, packet
from test_reports import latest, MIC, result, save, shadow


class TransactionTest(unittest.TestCase):
    def setUp(self):
        # This file does not accept an arbitrary host, tenant or database name.
        db = pymysql.connect(host="127.0.0.1", port=23316, user="root", password=os.environ["VLS_LAB_DB_PASSWORD"],
                             database="italy_pro", autocommit=True, charset="utf8mb4")
        self.addCleanup(db.close)
        self.cursor = db.cursor()
        self.assertEqual("italy_pro", self.scalar("SELECT DATABASE()"))
        self.camera = Camera()
        self.addCleanup(self.camera.close)

    def scalar(self, sql, *args):
        self.cursor.execute(sql, args)
        return self.cursor.fetchone()[0]

    def run_fault(self, kind):
        msg = packet(kind)
        mid = msg["messageId"]
        rid = msg["payload"]["record_id"]
        name = "lab_receipt_fault_" + uuid4().hex

        def state():
            return (self.scalar("SELECT COUNT(*) FROM iot_camera_observation WHERE record_id=%s", rid),
                    self.scalar("SELECT COUNT(*) FROM iot_camera_receipt WHERE message_id=%s", mid),
                    self.scalar("SELECT COUNT(*) FROM iot_rule_alarm_log"),
                    self.scalar("SELECT COUNT(*) FROM iot_telemetry_record"), shadow())

        before = state()
        self.assertEqual(before[:2], (0, 0))
        self.cursor.execute("CREATE TRIGGER " + name + " BEFORE INSERT ON iot_camera_receipt FOR EACH ROW "
                            "BEGIN IF NEW.message_id=%s THEN SIGNAL SQLSTATE '45000' "
                            "SET MESSAGE_TEXT='lab receipt write fault'; END IF; END", (mid,))
        try:
            self.assertEqual(result(self.camera, msg, 503)["payload"]["errCode"], 5031)
            self.assertEqual(before, state())
        finally:
            self.cursor.execute("DROP TRIGGER " + name)
        ack = result(self.camera, msg)
        after = state()
        self.assertEqual(after[:2], (1, 1))
        self.assertEqual(after[3] - before[3], 22 if kind == 1 else 1)
        self.assertEqual(after[2] - before[2], 1 if kind == 3 else 0)
        if kind == 3:
            self.assertTrue(latest()["sound"]["alarm"])
            self.assertEqual(self.scalar("SELECT send_status FROM iot_rule_alarm_log WHERE device_id=%s "
                                         "AND identifier='sound_classification' ORDER BY triggered_at DESC LIMIT 1", MIC), "LOCAL")
        self.assertEqual(result(self.camera, msg), ack)
        self.assertEqual(after, state())

    def test_rollback_level_and_shadow(self):
        self.run_fault(1)

    def test_rollback_classification_and_alarm(self):
        saved = latest()["settings"]
        labels = [dict(item, cooldown=0, enabled=True, threshold=.5) for item in saved["labels"]]
        save(MIC, dict(saved, labels=labels))
        try:
            self.run_fault(3)
        finally:
            save(MIC, dict(saved, revision=latest()["settings"]["revision"]))


if __name__ == "__main__":
    unittest.main()

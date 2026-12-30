"""Burst recovery and concurrent Smart checks on the isolated loopback bus."""
from concurrent.futures import ThreadPoolExecutor
from datetime import timedelta
import time
import unittest

from simulator import Camera, levels, packet, utc, CAM
from test_smart import smart
from test_reports import history, latest, fresh


class Backfill(unittest.TestCase):
    def test_frame_replay_during_rule_query(self):
        camera = Camera()
        self.addCleanup(camera.close)
        baseline = latest()["level"]
        end = utc() - timedelta(days=2)
        frames = []
        for n in range(32):
            when = end - timedelta(seconds=n)
            frames.extend([levels(when, n), packet(2, when, doa_angle=n)])
        unique = {f["payload"]["record_id"] for f in frames}
        # A reconnect can replay both the original envelope and a new envelope for the same record.
        frames.extend([frames[1], frames[0], fresh(frames[2]), fresh(frames[3])])
        ids = {f["messageId"] for f in frames}
        start = time.monotonic()
        with ThreadPoolExecutor(max_workers=1) as pool:
            for msg in frames:
                camera.send(msg)
            running = pool.submit(smart, CAM, "config")
            replies = {}
            total = 0
            while time.monotonic() - start < 45:
                reply = camera.receive(.05)
                if reply and reply["payload"].get("sourceMsgId") in ids:
                    msg_id = reply["payload"]["sourceMsgId"]
                    self.assertEqual(reply["payload"]["code"], 200)
                    self.assertEqual(replies.setdefault(msg_id, reply), reply)
                    total += 1
                if total >= len(frames) and running.done():
                    break
            self.assertEqual(running.result()["revision"], camera.revision)
            self.assertEqual(replies.keys(), ids)
            self.assertEqual(total, len(frames))
        elapsed = time.monotonic() - start
        rows = []
        for kind in ("level", "doa"):
            rows.extend(history(kind, **{"from": int(end.timestamp()*1000)-32000,
                                        "to": int(end.timestamp()*1000)+1, "limit": 500}))
        recorded = [r["record_id"] for r in rows if r["record_id"] in unique]
        self.assertCountEqual(recorded, unique)
        if baseline and baseline["sampledMs"] > int(end.timestamp()*1000):
            self.assertEqual(latest()["level"], baseline)
        print(f"Business replies {total}, independent measurements {len(recorded)}, {elapsed:.2f}s")


if __name__ == "__main__":
    unittest.main()

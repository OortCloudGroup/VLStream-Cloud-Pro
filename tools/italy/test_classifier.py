"""A synthetic Identity[1,6] ONNX graph turns the first six values into controlled scores."""
import base64
from pathlib import Path
import shutil
import sys
import tempfile
import unittest

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(ROOT / "VLStream-Cloud-Backend-Server/vls-stream/ruoyi-vlstream/src/main/resources/audio-monitor"))
import audio_monitor_worker as worker

worker.np = np
IDENTITY = base64.b64decode(
    "CAg6VAoZCgVpbnB1dBIGb3V0cHV0IghJZGVudGl0eRIEdGVzdFoXCgVpbnB1dBIOCgwIARIICgIIAQoCCAZiGAoGb3V0cHV0Eg4KDAgBEggKAggBCgIIBkICEA0=")


class TestClassification(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        lab = ROOT / "codex"
        lab.mkdir(exist_ok=True)
        cls.temp = tempfile.TemporaryDirectory(dir=lab, prefix="italy-onnx-")
        folder = Path(cls.temp.name)
        (folder / "scores.onnx").write_bytes(IDENTITY)
        shutil.copyfile(HERE / "models/fixture-v1.yaml", folder / "data.yaml")
        cls.engine = worker.Classifier(folder, [], .5)

    @classmethod
    def tearDownClass(cls):
        cls.temp.cleanup()

    def predict(self, *values):
        return self.engine.infer(np.array(values, np.float32), worker.RATE)

    def test_each_positive_in_declared_order(self):
        for i, name in enumerate(["Crowd", "Shout", "Music", "Traffic", "Other"]):
            row = np.zeros(6)
            row[i] = .75
            self.assertEqual(self.predict(*row), [dict(label=name, confidence=.75, offsetMs=1000)])

    def test_mixed_output_does_not_renormalize(self):
        result = self.predict(.75, .49, .875, 0, .5, .95)
        self.assertEqual([r["label"] for r in result], ["Music", "Crowd", "Other"])
        self.assertEqual([r["confidence"] for r in result], [.875, .75, .5])

    def test_quiet_and_subthreshold_are_empty(self):
        self.assertEqual(self.predict(0, 0, 0, 0, 0, 1), [])
        self.assertEqual(self.predict(.48, .499, .49, .32, .2, .45), [])

    def test_logits_have_explicit_semantics(self):
        labels = {0: "a", 1: "b"}
        np.testing.assert_allclose(worker.classification_scores([0., 2.], "sigmoid_logits", labels), [.5, .88079708])
        np.testing.assert_allclose(worker.classification_scores([0., 2.], "softmax_logits", labels), [.11920292, .88079708])
        np.testing.assert_allclose(worker.classification_scores([.75, .25], "auto", labels), [.75, .25])

    def test_wrong_batch_output_width_and_probabilities_fail_closed(self):
        for tensor in [np.zeros((2, 6)), np.zeros((1, 1, 6)), np.zeros(5), [0, 0, 0, 0, 0, np.nan],
                       [0, 0, 0, 0, 0, 2], [0, 0, 0, 0, 0, -.1]]:
            with self.assertRaises(ValueError):
                worker.classification_scores(tensor, "probabilities", self.engine.labels)

    def test_wrong_output_name_is_not_ignored(self):
        original = self.engine.output_name
        try:
            self.engine.output_name = "wrong"
            with self.assertRaises(Exception) as raised:
                self.predict(0, 1, 0, 0, 0, 0)
            self.assertIn("output", str(raised.exception).lower())
        finally:
            self.engine.output_name = original


if __name__ == "__main__":
    unittest.main()

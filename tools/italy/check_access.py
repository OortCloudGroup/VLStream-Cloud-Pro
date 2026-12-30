"""Optional authorization regression using an isolated account with no VLS device or product permissions."""
import os
import unittest

import requests

from provision import BASE
from test_reports import MIC


class AccessTest(unittest.TestCase):
    def check_denied(self, method, path):
        token = os.environ["VLS_LAB_READER_SESSION"]
        self.assertTrue(token and token != os.environ.get("VLS_LAB_SESSION"))
        response = requests.request(method, BASE + "/observations/" + MIC + path,
            json={} if method == "PUT" else None, timeout=6, allow_redirects=False,
            headers={"Blade-Auth": "bearer " + token, "Authorization": "Bearer " + token, "tenantid": "000000"})
        self.assertEqual(response.json().get("code", response.status_code), 403)
        self.assertNotIn("sampledMs", response.text)
        self.assertNotIn("raw_label", response.text)

    def test_live(self):
        self.check_denied("GET", "/latest")

    def test_levels(self):
        self.check_denied("GET", "/history?kind=level")

    def test_classification(self):
        self.check_denied("GET", "/history?kind=sound")

    def test_configuration(self):
        self.check_denied("PUT", "/settings")


if __name__ == "__main__":
    unittest.main()

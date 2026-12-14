import unittest
from unittest.mock import patch
from benchmark import hardware
import psutil

class HardwareTests(unittest.TestCase):
    def test_disk_usage_receives_string(self):
        original = psutil.disk_usage
        def checked(path):
            self.assertIsInstance(path, str)
            return original(path)
        with patch("benchmark.psutil.disk_usage", side_effect=checked):
            report = hardware()
        self.assertGreater(report["ram_total_gib"], 0)
        self.assertGreaterEqual(report["disk_free_gib"], 0)

if __name__ == "__main__":
    unittest.main()

"""Read-only ADB screenshot transport and generic aspect-preserving image preview."""
import subprocess
import os
import re
import cv2
import numpy as np


class NativeCapture:
    def __init__(self, serial):
        if not isinstance(serial, str) or not re.fullmatch(r"[A-Za-z0-9._:-]+", serial):
            raise ValueError("Select a connected ADB device")
        self.serial = serial

    def screenshot(self):
        # A frozen GUI process must not spawn a visible console for each capture.
        flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
        result = subprocess.run(
            ["adb", "-s", self.serial, "exec-out", "screencap", "-p"],
            capture_output=True, timeout=10, check=True, creationflags=flags,
        )
        image = cv2.imdecode(np.frombuffer(result.stdout, dtype=np.uint8), cv2.IMREAD_COLOR)
        if image is None:
            raise ValueError("Invalid screenshot")
        return image


def fit_preview(image, width=419, height=633):
    """Scale without distortion; return in-memory preview and active dimensions."""
    h, w = image.shape[:2]
    if min(h, w, width, height) <= 0:
        raise ValueError("Invalid image size")
    factor = min(width / w, height / h)
    nw, nh = max(1, round(w * factor)), max(1, round(h * factor))
    resized = cv2.resize(image, (nw, nh), interpolation=cv2.INTER_AREA if factor < 1 else cv2.INTER_LINEAR)
    preview = np.zeros((height, width, 3), dtype=np.uint8)
    x, y = (width - nw) // 2, (height - nh) // 2
    preview[y:y+nh, x:x+nw] = resized
    return preview, (nw, nh)


def self_test():
    from unittest.mock import patch
    from types import SimpleNamespace
    sample = np.full((2400, 1080, 3), 127, dtype=np.uint8)
    preview, (w, h) = fit_preview(sample)
    assert preview.shape == (633, 419, 3) and (w, h) == (285, 633)
    assert np.all(preview[:, 0] == 0)
    assert np.all(sample == 127)
    ok, data = cv2.imencode(".png", sample)
    assert ok
    with patch("subprocess.run", return_value=SimpleNamespace(stdout=data.tobytes())) as mocked:
        result = NativeCapture("test123").screenshot()
        assert result.shape == sample.shape
        expected_flags = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0
        mocked.assert_called_once_with(["adb", "-s", "test123", "exec-out", "screencap", "-p"], capture_output=True, timeout=10, check=True, creationflags=expected_flags)
    print("PASS: native capture command, hidden console flag and aspect-preserving preview")


if __name__ == "__main__":
    self_test()

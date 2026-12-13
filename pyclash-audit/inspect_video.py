"""Inspect a saved video offline. No device, game, or network integration."""
import argparse
import json
import math
from pathlib import Path
import cv2
import numpy as np


def dark_bands(frame):
    """Count contiguous almost-black rows at the top and bottom."""
    rows = np.mean(np.max(frame, axis=2) <= 12, axis=1) >= .98
    h = len(rows)
    top = 0
    while top < h and rows[top]:
        top += 1
    bottom = 0
    while bottom < h - top and rows[h - 1 - bottom]:
        bottom += 1
    return {"top": top, "bottom": bottom, "all_dark": top == h}


def inspect(path, interval):
    if not math.isfinite(interval) or interval <= 0:
        raise ValueError("Interval must be positive and finite")
    if not Path(path).is_file():
        raise ValueError("Expected an existing local file")
    cap = cv2.VideoCapture(str(path))
    try:
        if not cap.isOpened():
            raise ValueError("Cannot open video")
        fps = cap.get(cv2.CAP_PROP_FPS)
        if not math.isfinite(fps) or fps <= 0:
            raise ValueError("Invalid FPS")
        n = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
        step = max(1, round(fps * interval))
        samples = []
        i = 0
        while True:
            ok, frame = cap.read()
            if not ok:
                break
            if i % step == 0:
                samples.append({"frame": i, "nominal_seconds": round(i / fps, 3),
                                "width": frame.shape[1], "height": frame.shape[0],
                                "dark_bands_px": dark_bands(frame)})
            i += 1
        if not i:
            raise ValueError("No decodable frames")
        return {"fps_nominal": fps, "frames_metadata": n, "frames_decoded": i,
                "duration_estimate_seconds": i / fps, "samples": samples,
                "warning": "Dark-band heuristic; not screen classification."}
    finally:
        cap.release()


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("video")
    p.add_argument("--interval", type=float, default=2)
    p.add_argument("--output", required=True)
    args = p.parse_args()
    if Path(args.video).resolve() == Path(args.output).resolve():
        p.error("Output must differ from input")
    result = inspect(args.video, args.interval)
    with open(args.output, "x", encoding="utf-8") as f:
        json.dump(result, f, indent=2)
    print("Decoded frames:", result["frames_decoded"])


if __name__ == "__main__":
    main()

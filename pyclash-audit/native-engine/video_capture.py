"""Experimental read-only Android H264 transport. No input or device settings."""
import logging
import os
import re
import shutil
import subprocess
import threading
import time

import numpy as np

LOG = logging.getLogger(__name__)
WIDTH, HEIGHT = 720, 1600
FRAME_BYTES = WIDTH * HEIGHT * 3
FLAGS = subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0


class StreamUnavailable(RuntimeError):
    pass


class LatestFrame:
    """Bounded mailbox: old frames are overwritten, not queued."""
    def __init__(self):
        self.cv = threading.Condition()
        self.seq = 0
        self.frame = None
        self.received = 0.
        self.closed = False
        self.published = 0

    def publish(self, frame):
        with self.cv:
            if self.closed:
                return
            self.seq += 1
            self.published += 1
            self.frame = frame
            self.received = time.monotonic()
            self.cv.notify_all()

    def close(self):
        with self.cv:
            self.closed = True
            self.cv.notify_all()

    def next(self, after, timeout, stop, not_before=0.):
        deadline = time.monotonic()+timeout
        with self.cv:
            while True:
                if self.closed or stop.is_set():
                    raise StreamUnavailable("Video stream stopped")
                now = time.monotonic()
                if (self.seq > after and self.frame is not None
                        and self.received >= not_before and now-self.received <= .35):
                    return self.seq, self.frame, self.received
                remain=deadline-now
                if remain <= 0:
                    raise StreamUnavailable("No recent decoded video frame")
                self.cv.wait(min(.10,remain))


def read_frame(pipe, size):
    data=bytearray()
    while len(data)<size:
        part=pipe.read(size-len(data))
        if not part:
            return None
        data.extend(part)
    return data


class VideoCapture:
    def __init__(self, serial, stop):
        if not isinstance(serial,str) or not re.fullmatch(r"[A-Za-z0-9._:-]+",serial):
            raise ValueError("Invalid ADB device")
        self.serial=serial
        self.stop=stop
        self.mailbox=LatestFrame()
        self.adb=None
        self.decoder=None
        self.reader=None
        self.seq=0
        self.received=0.
        self.not_before=0.

    def start(self):
        ffmpeg=shutil.which("ffmpeg")
        if not ffmpeg:
            raise StreamUnavailable("FFmpeg is not on PATH")
        try:
            self.adb=subprocess.Popen(
                ["adb","-s",self.serial,"exec-out","screenrecord",
                 "--output-format=h264","--size","720x1600","--bit-rate","2000000",
                 "--time-limit","180","-"],
                stdin=subprocess.DEVNULL,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                creationflags=FLAGS)
            self.decoder=subprocess.Popen(
                [ffmpeg,"-hide_banner","-loglevel","error","-nostdin",
                 "-probesize","32768","-analyzeduration","0","-flags","low_delay",
                 "-threads","1","-f","h264","-i","pipe:0","-an",
                 "-vf","scale=720:1600","-pix_fmt","bgr24","-fps_mode","passthrough",
                 "-f","rawvideo","pipe:1"],
                stdin=self.adb.stdout,stdout=subprocess.PIPE,stderr=subprocess.DEVNULL,
                creationflags=FLAGS)
            self.adb.stdout.close()
            self.reader=threading.Thread(target=self._read,daemon=True)
            self.reader.start()
        except Exception:
            self.close()
            raise

    def _read(self):
        try:
            while not self.stop.is_set():
                data=read_frame(self.decoder.stdout,FRAME_BYTES)
                if data is None:
                    break
                frame=np.frombuffer(data,np.uint8).reshape(HEIGHT,WIDTH,3)
                self.mailbox.publish(frame)
        except (OSError,ValueError):
            pass
        finally:
            self.mailbox.close()

    def screenshot(self,timeout=3.):
        self.seq,frame,self.received=self.mailbox.next(
            self.seq,timeout,self.stop,self.not_before)
        return frame

    def invalidate(self):
        # Require a later received frame; not a hardware capture timestamp.
        with self.mailbox.cv:
            self.seq=max(self.seq,self.mailbox.seq)
            self.not_before=time.monotonic()+.10

    def close(self):
        self.mailbox.close()
        for proc in (self.decoder,self.adb):
            if proc is None:
                continue
            try:
                if proc.poll() is None:
                    proc.terminate()
                    try:
                        proc.wait(timeout=1)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait(timeout=1)
            except (OSError,subprocess.SubprocessError):
                pass
        if self.reader is not None:
            self.reader.join(timeout=1)
        for proc in (self.decoder,self.adb):
            if proc is not None and proc.stdout is not None:
                try:
                    proc.stdout.close()
                except OSError:
                    pass


def self_test():
    from io import BytesIO
    from threading import Event
    a=np.zeros((2,2,3),np.uint8)
    box=LatestFrame()
    stop=Event()
    assert read_frame(BytesIO(b"123456"),6)==b"123456"
    assert read_frame(BytesIO(b"123"),6) is None
    box.publish(a)
    box.publish(a+1)
    seq,frame,received=box.next(0,.1,stop)
    assert seq==2 and frame[0,0,0]==1
    try:
        box.next(seq,.01,stop)
        raise AssertionError("Reused same frame")
    except StreamUnavailable:
        pass
    with box.cv:
        box.received=time.monotonic()-1
    try:
        box.next(0,.01,stop)
        raise AssertionError("Accepted stale frame")
    except StreamUnavailable:
        pass
    box.publish(a+2)
    stop.set()
    try:
        box.next(0,.01,stop)
        raise AssertionError("Ignored stop")
    except StreamUnavailable:
        pass
    stop.clear()
    box.close()
    try:
        box.next(0,.01,stop)
        raise AssertionError("Accepted closed source")
    except StreamUnavailable:
        pass
    print("PASS: framing, bounded mailbox, duplicate/stale rejection, stop and EOF")


if __name__=="__main__":
    self_test()

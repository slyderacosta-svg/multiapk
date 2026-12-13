"""Single manually entered friendly match: native physical display adapter.

The upstream fight strategy and card fingerprints are reused. No lobby
navigation, matchmaking, app restart, account jobs, or screen settings.
"""
import os
import logging
from functools import lru_cache
import subprocess
import time
import cv2
import numpy as np
from pyclashbot.native_capture_test import NativeCapture
from pyclashbot.video_capture import VideoCapture, StreamUnavailable

# Reference geometry for the 9:20 portrait layout, calibrated from local
# recordings. Source units are normalized to 360 x 800.
ARENA_X = ([0,116,209,303,418], [0,73,180,283,359])
ARENA_Y = ([0,80,130,270,390,435,500,510,632], [0,130,195,350,493,540,665,678,799])
HAND_X = ([0,65,115,169,182,236,249,303,316,370,418], [0,35,84,140,152,209,220,276,287,343,359])
HAND_Y = ([510,529,595,613,632], [678,696,769,787,799])
BAR_X = ([0,114,149,364,418], [0,83,112,329,359])
HAND_CENTERS = (112,180,248,317)
READ_CACHE_SECONDS = .35
LOG = logging.getLogger(__name__)
ELIXIR_CENTERS = (113,138,163,187,211,235,259,284,308,333)


class SessionStopped(RuntimeError):
    pass


def standardized(frame):
    h,w = frame.shape[:2]
    if abs(w/h - .45) > .015 or h < 800:
        raise SessionStopped("Unsupported portrait layout; no input sent.")
    return cv2.resize(frame, (360,800), interpolation=cv2.INTER_AREA)


def masks(image):
    b,g,r = image.astype(np.int16).transpose(2,0,1)
    blue = (b > r+40) & (b>100) & (g>45)
    magenta = (r>150) & (b>120) & (g<135) & (r-g>45) & (b-g>40)
    dark = image.max(axis=2)<90
    white = image.min(axis=2)>175
    red = (r>g+55) & (r>b+45) & (r>120)
    return blue,magenta,dark,white,red


def battle_visible(image):
    blue,_,dark,white,red = masks(image)
    timer = (slice(33,69),slice(298,359))
    return bool(blue[675:693,:].mean()>.45 and blue[690:780,68:80].mean()>.8
                and white[timer].mean()>.012
                and (dark[timer].mean()>.42 or red[timer].mean()>.30))


def available(image):
    _,m,*_ = masks(image)
    return [i for i,x in enumerate(HAND_CENTERS) if m[751:772,x-13:x+14].mean()>.11]


def elixir(image):
    _,m,*_ = masks(image)
    # Only count contiguous filled segments; ambiguous gaps stop the reading.
    count = 0
    for x in ELIXIR_CENTERS:
        if m[783:793,x-4:x+5].mean()<=.35:
            break
        count += 1
    return count


def native_point(x,y):
    if y>=600:
        xp,yp=BAR_X,HAND_Y
    elif y>=510:
        xp,yp=HAND_X,HAND_Y
    else:
        xp,yp=ARENA_X,ARENA_Y
    return float(np.interp(x,*xp)),float(np.interp(y,*yp))


_X,_Y=np.meshgrid(np.arange(419,dtype=np.float32),np.arange(633,dtype=np.float32))
_MX=np.interp(_X,*ARENA_X)
_MY=np.interp(_Y,*ARENA_Y)
_HAND=_Y>=510
_MX[_HAND]=np.interp(_X[_HAND],*HAND_X)
_MY[_HAND]=np.interp(_Y[_HAND],*HAND_Y)
_BAR=_Y>=600
_MX[_BAR]=np.interp(_X[_BAR],*BAR_X)


@lru_cache(maxsize=4)
def remap_tables(h,w):
    return (_MX*w/360).astype(np.float32),(_MY*h/800).astype(np.float32)


def canonical(frame):
    h,w=frame.shape[:2]
    mx,my=remap_tables(h,w)
    return cv2.remap(frame,mx,my,cv2.INTER_LINEAR)


def hand_signature(image,index):
    x=HAND_CENTERS[index]
    roi=image[700:746,x-19:x+19]
    return cv2.resize(roi,(16,16),interpolation=cv2.INTER_AREA).astype(np.int16)


class NativeFriendlyController:
    native_friendly=True

    def __init__(self, serial, shutdown):
        self.capture=NativeCapture(serial)
        self.stream=None
        self.source='png'
        self.device_shape=None
        self.first_video=None
        self.serial=serial
        self.shutdown=shutdown
        self.started=time.monotonic()
        self.last=None
        self.raw=None
        self.selected=False
        self.selected_index=None
        self.before_card=None
        self.pending_check=None
        self.captured_at=-1e9
        self.canonical_frame=None
        self.capture_count=0
        self.cache_hits=0
        self.capture_seconds=0.
        self.tap_count=0
        self.tap_seconds=0.
        self.card_changes=0
        self.card_unconfirmed=0

    def start_capture(self, logger):
        # Calibrate physical input dimensions independently of encoded video size.
        frame=self.capture.screenshot()
        standardized(frame)
        self.device_shape=frame.shape[:2]
        video=VideoCapture(self.serial,self.shutdown)
        try:
            video.start()
            first=video.screenshot(timeout=10.)
            standardized(first)
        except (OSError,ValueError,StreamUnavailable,SessionStopped) as err:
            video.close()
            self.ensure_running()
            logger.log("V37 video startup unavailable; using PNG: "+str(err))
            return
        self.stream=video
        self.source="h264"
        self.first_video=first
        logger.log("V37 video transport active 720x1600; receive freshness only, encoder latency not measured")

    def close(self):
        if self.stream is not None:
            self.stream.close()

    def ensure_running(self):
        if self.shutdown.is_set() or time.monotonic()-self.started>420:
            raise SessionStopped("Session stopped or time limit reached.")

    def refresh(self, *, reuse=False):
        self.ensure_running()
        now=time.monotonic()
        if reuse and self.last is not None and now-self.captured_at <= READ_CACHE_SECONDS:
            self.cache_hits+=1
            return self.last
        start=time.monotonic()
        if self.stream is not None:
            try:
                if self.first_video is not None:
                    # Do not use a startup frame that has already aged.
                    self.first_video=None
                self.raw=self.stream.screenshot()
            except StreamUnavailable as err:
                raise SessionStopped("Video feed interrupted; no further input: "+str(err)) from err
            captured=self.stream.received
        else:
            self.raw=self.capture.screenshot()
            captured=time.monotonic()
            if self.device_shape is None:
                self.device_shape=self.raw.shape[:2]
            elif self.raw.shape[:2] != self.device_shape:
                raise SessionStopped("Physical layout changed")
        if self.device_shape is None:
            raise SessionStopped("Physical dimensions not established")
        self.last=standardized(self.raw)
        self.canonical_frame=None
        self.captured_at=captured
        self.capture_count+=1
        duration=max(0.,time.monotonic()-start)
        self.capture_seconds+=duration
        self.ensure_running()
        LOG.info("V37 capture=%d source=%s frame_wait_ms=%.1f received_age_ms=%.1f",
                 self.capture_count,self.source,duration*1000,(time.monotonic()-captured)*1000)
        if self.pending_check is not None and battle_visible(self.last):
            index,before,placed_at=self.pending_check
            age=time.monotonic()-placed_at
            diff=float(np.abs(hand_signature(self.last,index)-before).mean())
            if diff>=18.:
                self.card_changes+=1
                self.pending_check=None
                LOG.info("V37 visual hand change slot=%d mean_difference=%.1f elapsed_ms=%.1f (not deployment proof)",index,diff,age*1000)
            elif age>=2.:
                self.card_unconfirmed+=1
                self.pending_check=None
                LOG.info("V37 hand change unconfirmed slot=%d mean_difference=%.1f",index,diff)
        return self.last

    def report(self):
        if self.pending_check is not None:
            self.card_unconfirmed+=1
            self.pending_check=None
        return ("V37 metrics source=%s captures=%d cache_hits=%d mean_capture_ms=%.1f taps=%d mean_tap_ms=%.1f "
                "visual_hand_changes=%d unconfirmed=%d" %
                (self.source,self.capture_count,self.cache_hits,1000*self.capture_seconds/max(1,self.capture_count),
                 self.tap_count,1000*self.tap_seconds/max(1,self.tap_count),self.card_changes,self.card_unconfirmed))

    def wait_for_battle(self,logger):
        for _ in range(30):
            if battle_visible(self.refresh()):
                if self.shutdown.wait(.35):
                    raise SessionStopped("Stopped")
                if battle_visible(self.refresh()):
                    self.started=time.monotonic()
                    return
            logger.change_status("Enter a friendly match manually. Waiting for recognized battlefield.")
            if self.shutdown.wait(.5):
                raise SessionStopped("Stopped")
        raise SessionStopped("Battle HUD not recognized; no input sent.")

    def screenshot(self):
        if not battle_visible(self.refresh(reuse=True)):
            raise SessionStopped("Battle HUD lost. Session ended; no further input.")
        if self.canonical_frame is None:
            self.canonical_frame=canonical(self.raw)
        return self.canonical_frame

    def click(self,x,y):
        # Only upstream hand selections followed by one arena placement.
        # Never tap lobby, menus, rewards, ability, or emote controls.
        from pyclashbot.bot.coords import HAND_CARDS_COORDS
        self.ensure_running()
        if (x,y) in [tuple(p) for p in HAND_CARDS_COORDS] and not self.selected:
            index=[tuple(p) for p in HAND_CARDS_COORDS].index((x,y))
            screen=self.refresh()
            if not battle_visible(screen) or index not in available(screen):
                raise SessionStopped("Card no longer confirmed available.")
            if self.pending_check is not None:
                self.card_unconfirmed+=1
                LOG.info("V37 previous hand change unconfirmed before next selection")
                self.pending_check=None
            sx,sy=HAND_CENTERS[index],730
            self.selected_index=index
            self.before_card=hand_signature(screen,index)
            self.selected=True
        elif self.selected and 55<=x<=365 and 90<=y<=490:
            screen=self.refresh()
            if not battle_visible(screen):
                raise SessionStopped("Battle screen lost before placement.")
            sx,sy=native_point(x,y)
            self.selected=False
        else:
            raise SessionStopped("Unexpected action blocked.")
        h,w=self.device_shape
        self.ensure_running()
        start=time.monotonic()
        try:
            subprocess.run(["adb","-s",self.serial,"shell","input","tap",str(round(sx*w/360)),str(round(sy*h/800))],
                           capture_output=True,check=True,timeout=5,
                           creationflags=subprocess.CREATE_NO_WINDOW if os.name=="nt" else 0)
        finally:
            # Never reuse a pre-input frame.
            self.captured_at=-1e9
            self.canonical_frame=None
            if self.stream is not None:
                self.stream.invalidate()
        elapsed=time.monotonic()-start
        self.tap_count+=1
        self.tap_seconds+=elapsed
        LOG.info("V37 tap=%d phase=%s command_ms=%.1f",self.tap_count,
                 "selection" if self.selected else "placement",elapsed*1000)
        if not self.selected and self.before_card is not None:
            self.pending_check=(self.selected_index,self.before_card,time.monotonic())
            self.before_card=None


def self_test():
    from unittest.mock import patch
    from threading import Event
    from pyclashbot.bot.coords import HAND_CARDS_COORDS
    f=np.zeros((800,360,3),np.uint8)
    f[675:780,:]=(220,100,20)
    f[33:69,298:359]=(20,20,20)
    f[40:45,300:350]=255
    for x in HAND_CENTERS[:3]:
        f[751:772,x-13:x+14]=(206,32,201)
    for x in ELIXIR_CENTERS[:3]:
        f[783:793,x-4:x+5]=(206,32,201)
    assert battle_visible(f) and not battle_visible(np.zeros_like(f))
    assert available(f)==[0,1,2] and elixir(f)==3
    assert canonical(f).shape==(633,419,3)
    assert native_point(209,270)==(180.,350.)
    stop=Event()
    c=NativeFriendlyController("test123",stop)
    c.capture.screenshot=lambda:f.copy()
    c.screenshot()
    first=c.capture_count
    c.screenshot()
    assert c.capture_count==first and c.cache_hits==1
    c.captured_at=-1e9
    c.screenshot()
    assert c.capture_count==first+1
    with patch("subprocess.run") as run:
        try:
            c.click(35,405)
            raise AssertionError("Blind click accepted")
        except SessionStopped:
            pass
        run.assert_not_called()
        before=c.capture_count
        c.click(*HAND_CARDS_COORDS[0])
        assert c.captured_at < 0 and c.capture_count==before+1
        c.click(142,330)
        assert c.capture_count==before+2 and c.captured_at < 0
        assert run.call_count==2 and c.tap_count==2
        changed=f.copy()
        changed[700:746,93:131]=255
        c.capture.screenshot=lambda:changed.copy()
        c.screenshot()
        assert c.card_changes==1 and c.pending_check is None
        c.capture.screenshot=lambda:np.zeros_like(f)
        try:
            c.click(*HAND_CARDS_COORDS[0])
            raise AssertionError("Input accepted without HUD")
        except SessionStopped:
            pass
        assert run.call_count==2
        stop.set()
        try:
            c.click(*HAND_CARDS_COORDS[0])
            raise AssertionError("Stop ignored")
        except SessionStopped:
            pass
        assert run.call_count==2
    assert "visual_hand_changes=1" in c.report()
    print("PASS: native layout, HUD gate, hand, elixir, cache expiry/invalidation, fresh input checks, telemetry, blocked blind input and stop")


if __name__=="__main__":
    self_test()

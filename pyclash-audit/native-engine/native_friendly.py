"""Single manually entered friendly match: native physical display adapter.

The upstream fight strategy and card fingerprints are reused. No lobby
navigation, matchmaking, app restart, account jobs, or screen settings.
"""
import os
import subprocess
import time
import cv2
import numpy as np
from pyclashbot.native_capture_test import NativeCapture

# Reference geometry for the 9:20 portrait layout, calibrated from local
# recordings. Source units are normalized to 360 x 800.
ARENA_X = ([0,116,209,303,418], [0,73,180,283,359])
ARENA_Y = ([0,80,130,270,390,435,500,510,632], [0,130,195,350,493,540,665,678,799])
HAND_X = ([0,65,115,169,182,236,249,303,316,370,418], [0,35,84,140,152,209,220,276,287,343,359])
HAND_Y = ([510,529,595,613,632], [678,696,769,787,799])
BAR_X = ([0,114,149,364,418], [0,83,112,329,359])
HAND_CENTERS = (112,180,248,317)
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


def canonical(frame):
    h,w=frame.shape[:2]
    return cv2.remap(frame,(_MX*w/360).astype(np.float32),(_MY*h/800).astype(np.float32),cv2.INTER_LINEAR)


class NativeFriendlyController:
    native_friendly=True

    def __init__(self, serial, shutdown):
        self.capture=NativeCapture(serial)
        self.serial=serial
        self.shutdown=shutdown
        self.started=time.monotonic()
        self.last=None
        self.raw=None
        self.selected=False

    def ensure_running(self):
        if self.shutdown.is_set() or time.monotonic()-self.started>420:
            raise SessionStopped("Session stopped or time limit reached.")

    def refresh(self):
        self.ensure_running()
        self.raw=self.capture.screenshot()
        self.last=standardized(self.raw)
        self.ensure_running()
        return self.last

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
        if not battle_visible(self.refresh()):
            raise SessionStopped("Battle HUD lost. Session ended; no further input.")
        return canonical(self.raw)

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
            sx,sy=HAND_CENTERS[index],730
            self.selected=True
        elif self.selected and 55<=x<=365 and 90<=y<=490:
            screen=self.refresh()
            if not battle_visible(screen):
                raise SessionStopped("Battle screen lost before placement.")
            sx,sy=native_point(x,y)
            self.selected=False
        else:
            raise SessionStopped("Unexpected action blocked.")
        h,w=self.raw.shape[:2]
        self.ensure_running()
        subprocess.run(["adb","-s",self.serial,"shell","input","tap",str(round(sx*w/360)),str(round(sy*h/800))],
                       capture_output=True,check=True,timeout=5,
                       creationflags=subprocess.CREATE_NO_WINDOW if os.name=="nt" else 0)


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
    with patch("subprocess.run") as run:
        try:
            c.click(35,405)
            raise AssertionError("Blind click accepted")
        except SessionStopped:
            pass
        run.assert_not_called()
        c.click(*HAND_CARDS_COORDS[0])
        c.click(142,330)
        assert run.call_count==2
        stop.set()
        try:
            c.click(*HAND_CARDS_COORDS[0])
            raise AssertionError("Stop ignored")
        except SessionStopped:
            pass
        assert run.call_count==2
    print("PASS: native layout, HUD gate, hand, elixir, mapping, blocked blind input and stop")


if __name__=="__main__":
    self_test()

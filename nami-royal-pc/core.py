"""Local, timestamped vision and history engine. No network required."""
from dataclasses import dataclass, field
import json
import math
import sqlite3
from collections import Counter
from pathlib import Path

@dataclass
class Detection:
    label: str
    box: tuple
    confidence: float = 1.0
    side: str = "unknown"

@dataclass
class Track:
    id: int
    detection: Detection
    time: float
    velocity: tuple = (0., 0.)
    missed: int = 0
    hits: int = 1

def iou(a,b):
    x=max(a[0],b[0]); y=max(a[1],b[1])
    w=max(0,min(a[2],b[2])-x); h=max(0,min(a[3],b[3])-y)
    inter=w*h
    return inter/max(1e-9,(a[2]-a[0])*(a[3]-a[1])+(b[2]-b[0])*(b[3]-b[1])-inter)

def center(b):
    return ((b[0]+b[2])/2,(b[1]+b[3])/2)

class Tracker:
    """Class-aware association with constant-velocity prediction and short occlusions."""
    def __init__(self,max_gap=0.6):
        self.tracks={}; self.next_id=1; self.max_gap=max_gap
    def update(self, detections, t):
        from scipy.optimize import linear_sum_assignment
        import numpy as np
        self.tracks={k:v for k,v in self.tracks.items() if t-v.time<=self.max_gap}
        tracks=list(self.tracks.values()); used=set()
        if tracks and detections:
            costs=np.full((len(tracks),len(detections)),1e6)
            for i,tr in enumerate(tracks):
                b=tr.detection.box; dt=max(0,t-tr.time)
                dx,dy=(v*dt for v in tr.velocity)
                p=(b[0]+dx,b[1]+dy,b[2]+dx,b[3]+dy)
                for j,d in enumerate(detections):
                    if tr.detection.label!=d.label: continue
                    if tr.detection.side!="unknown" and d.side!="unknown" and tr.detection.side!=d.side: continue
                    pc=center(p); dc=center(d.box)
                    dist=math.hypot(pc[0]-dc[0],pc[1]-dc[1])
                    scale=max(12,math.hypot(b[2]-b[0],b[3]-b[1]))
                    if dist/scale>1.5: continue
                    costs[i,j]=1-iou(p,d.box)+0.3*dist/scale
            rows,cols=linear_sum_assignment(costs)
            matched=set()
            for i,j in zip(rows,cols):
                if costs[i,j]>=1e5: continue
                tr=tracks[i]; d=detections[j]
                old=center(tr.detection.box); new=center(d.box)
                dt=max(0.001,t-tr.time)
                tr.velocity=tuple(.5*v+.5*(n-o)/dt for v,n,o in zip(tr.velocity,new,old))
                if d.side=="unknown": d.side=tr.detection.side
                tr.detection=d; tr.time=t; tr.missed=0; tr.hits+=1
                matched.add(tr.id); used.add(j)
            for tr in tracks:
                if tr.id not in matched: tr.missed+=1
        else:
            for tr in tracks: tr.missed+=1
        for j,d in enumerate(detections):
            if j not in used:
                tr=Track(self.next_id,d,t)
                self.tracks[tr.id]=tr; self.next_id+=1
        return [tr for tr in self.tracks.values() if tr.missed==0]

@dataclass
class Elixir:
    """Interval, not an assertion of hidden state. Time and costs from explicit data."""
    low: float=0.
    high: float=10.
    time: float=0.
    capacity: float=10.
    def advance(self,t,rate_low,rate_high):
        if t<self.time or not 0<=rate_low<=rate_high: raise ValueError("Invalid timeline/rate")
        dt=t-self.time
        self.low=min(self.capacity,self.low+dt*rate_low)
        self.high=min(self.capacity,self.high+dt*rate_high)
        self.time=t
    def observe(self,value,error=0.):
        if not 0<=value<=self.capacity or error<0: raise ValueError("Invalid observation")
        self.low=max(0,value-error); self.high=min(self.capacity,value+error)
    def spend(self,low,high):
        if not 0<=low<=high<=self.capacity: raise ValueError("Invalid cost")
        if self.high<low: self.low,self.high=0.,self.capacity; return False
        self.low=max(0,self.low-high); self.high=max(0,self.high-low); return True

def read_annotations(path):
    if not path: return {}
    data=json.loads(Path(path).read_text(encoding="utf-8"))
    if not isinstance(data,dict) or not data.get("source") or not data.get("version"):
        raise ValueError("Annotations require source and version")
    frames={}
    for row in data.get("frames",[]):
        idx=int(row["frame"])
        if idx<0 or idx in frames: raise ValueError("Duplicate/invalid frame")
        frames[idx]=row
    return frames

class History:
    def __init__(self,path):
        self.db=sqlite3.connect(path)
        self.db.executescript("""
        PRAGMA journal_mode=WAL;
        CREATE TABLE IF NOT EXISTS sessions(id INTEGER PRIMARY KEY, source TEXT NOT NULL,
          created TEXT DEFAULT CURRENT_TIMESTAMP, model TEXT, status TEXT DEFAULT 'running');
        CREATE TABLE IF NOT EXISTS frames(session INTEGER, frame INTEGER, time REAL, tracks TEXT,
          elixir TEXT, latency REAL, PRIMARY KEY(session,frame));
        CREATE TABLE IF NOT EXISTS events(session INTEGER, time REAL, side TEXT, label TEXT,
          origin TEXT);
        CREATE INDEX IF NOT EXISTS event_lookup ON events(session,side,time);
        """)
    def start(self,source,model):
        cur=self.db.execute("INSERT INTO sessions(source,model) VALUES (?,?)",(source,model))
        self.db.commit(); return cur.lastrowid
    def frame(self,sid,index,t,tracks,elixir,latency):
        rows=[dict(id=tr.id,label=tr.detection.label,side=tr.detection.side,
                   box=list(tr.detection.box),confidence=tr.detection.confidence) for tr in tracks]
        self.db.execute("INSERT INTO frames VALUES (?,?,?,?,?,?)",
                        (sid,index,t,json.dumps(rows),json.dumps(elixir),latency))
    def event(self,sid,t,side,label,origin):
        self.db.execute("INSERT INTO events VALUES (?,?,?,?,?)",(sid,t,side,label,origin))
    def finish(self,sid,status):
        self.db.execute("UPDATE sessions SET status=? WHERE id=?",(status,sid)); self.db.commit()
    def predict(self,before_session,side,previous,min_samples=5):
        """Historical conditional frequencies from completed earlier sessions only."""
        seq=self.db.execute("""SELECT e.session,e.label FROM events e JOIN sessions s ON s.id=e.session
           WHERE e.session<? AND e.side=? AND s.status='complete' AND e.origin='annotated'
           ORDER BY e.session,e.time,e.rowid""",(before_session,side)).fetchall()
        counts=Counter(); last=None
        for sid,label in seq:
            if last==(sid,previous): counts[label]+=1
            last=(sid,label)
        n=sum(counts.values())
        return {"samples":n,"distribution":{k:v/n for k,v in counts.most_common()} if n>=min_samples else {},
                "method":"empirical transitions; not calibrated"}
    def close(self): self.db.close()

def update_elixir(states,row,t,catalog=None):
    """No automatic spending from troop appearances; summoned units are not plays."""
    problems=[]
    for side in ("self","enemy"):
        st=states[side]
        rates=row.get("rates",{}).get(side,[0.,0.])
        if side not in row.get("rates",{}) and t>st.time:
            # Missing regeneration timeline: widen uncertainty instead of guessing.
            st.high=st.capacity; st.time=t
        else: st.advance(t,float(rates[0]),float(rates[1]))
        for event in row.get("plays",[]):
            if event["side"]==side:
                cost=event.get("cost")
                if cost is None and catalog is not None:
                    cost=catalog.cost(event["label"])
                if cost is None:
                    st.low=0.
                    problems.append(side+": unknown cost "+event["label"])
                    continue
                lo,hi=cost if isinstance(cost,list) else (cost,cost)
                if not st.spend(float(lo),float(hi)): problems.append(side+": inconsistent spend")
        for income in row.get("income",[]):
            if income["side"]==side:
                lo,hi=income["amount"] if isinstance(income["amount"],list) else (income["amount"],income["amount"])
                if not 0<=lo<=hi: raise ValueError("Invalid income")
                st.low=min(st.capacity,st.low+lo); st.high=min(st.capacity,st.high+hi)
        obs=row.get("elixir",{}).get(side)
        if obs is not None:
            if isinstance(obs,dict): st.observe(float(obs["value"]),float(obs.get("error",0)))
            else: st.observe(float(obs))
    return {side:{"low":round(st.low,2),"high":round(st.high,2),
                  "source":"observed" if side in row.get("elixir",{}) else "estimated_or_unknown"}
            for side,st in states.items()},problems

"""Clearly labeled synthetic video, not actual gameplay."""
import json
from pathlib import Path
import cv2
import numpy as np
def make_demo(directory):
    directory=Path(directory);directory.mkdir(parents=True,exist_ok=True)
    video=directory/"demo-synthetic.avi";ann=directory/"demo-synthetic.json"
    writer=cv2.VideoWriter(str(video),cv2.VideoWriter_fourcc(*"MJPG"),20,(480,640))
    if not writer.isOpened(): raise RuntimeError("Cannot create MJPG video")
    rows=[]
    try:
        for i in range(240):
            image=np.full((640,480,3),45,np.uint8)
            cv2.putText(image,"DEMO SINTETICA",(20,32),cv2.FONT_HERSHEY_SIMPLEX,.7,(255,255,255),2)
            x=60+i;y=300
            ds=[{"label":"knight","side":"enemy","box":[x,y,x+30,y+40]}] if i>=20 and not 110<=i<115 else []
            for d in ds:
                a,b,c,e=d["box"];cv2.rectangle(image,(a,b),(c,e),(30,120,240),-1)
            row={"frame":i,"detections":ds,"rates":{"self":[.3,.3],"enemy":[.3,.3]}}
            if i==0: row["elixir"]={"self":5,"enemy":5}
            if i==20: row["plays"]=[{"side":"enemy","label":"knight","cost":3}]
            rows.append(row);writer.write(image)
    finally: writer.release()
    ann.write_text(json.dumps({"source":"synthetic demo","version":"1","frames":rows}),encoding="utf-8")
    return video,ann

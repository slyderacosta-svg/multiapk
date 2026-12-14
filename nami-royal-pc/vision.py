"""CPU inference for a documented, raw YOLO ONNX detector export."""
import hashlib
import json
from pathlib import Path
import numpy as np
import cv2
import onnxruntime as ort
from core import Detection

class Detector:
    def __init__(self,manifest,threads=12):
        p=Path(manifest)
        cfg=json.loads(p.read_text(encoding="utf-8"))
        if cfg["format"]!="yolo_raw_xywh_class_scores":
            raise ValueError("Unsupported output format")
        if not cfg.get("source") or not cfg.get("license") or not cfg.get("sha256"):
            raise ValueError("Model needs source, license and SHA256")
        model=(p.parent/cfg["model"]).resolve()
        with model.open("rb") as f:
            digest=hashlib.file_digest(f,"sha256").hexdigest()
        if digest.lower()!=cfg["sha256"].lower(): raise ValueError("Model checksum mismatch")
        self.labels=cfg["labels"]; self.sides=cfg.get("sides",{})
        if not isinstance(self.labels,list) or not self.labels: raise ValueError("Missing labels")
        self.size=int(cfg.get("size",640))
        self.conf=float(cfg.get("confidence",.35)); self.nms=float(cfg.get("nms",.5))
        opts=ort.SessionOptions()
        opts.intra_op_num_threads=max(1,threads)
        opts.inter_op_num_threads=1
        opts.graph_optimization_level=ort.GraphOptimizationLevel.ORT_ENABLE_ALL
        self.session=ort.InferenceSession(str(model),sess_options=opts,providers=["CPUExecutionProvider"])
        self.input=self.session.get_inputs()[0]
        self.name=model.name
    def detect(self,frame):
        h,w=frame.shape[:2]; s=self.size; ratio=min(s/w,s/h)
        nw,nh=round(w*ratio),round(h*ratio); x=(s-nw)//2; y=(s-nh)//2
        canvas=np.full((s,s,3),114,np.uint8)
        canvas[y:y+nh,x:x+nw]=cv2.resize(frame,(nw,nh))
        tensor=np.ascontiguousarray(canvas[:,:,::-1].transpose(2,0,1)[None],dtype=np.float32)/255.
        out=np.asarray(self.session.run(None,{self.input.name:tensor})[0])
        if out.ndim!=3 or out.shape[0]!=1: raise ValueError("Expected raw YOLO [1,C,N] output")
        rows=out[0]; channels=4+len(self.labels)
        if rows.shape[0]==channels: rows=rows.T
        elif rows.shape[1]!=channels: raise ValueError("Model output does not match label count")
        cls=rows[:,4:].argmax(axis=1); score=rows[:,4:].max(axis=1)
        keep=score>=self.conf
        rows,cls,score=rows[keep],cls[keep],score[keep]
        result=[]
        for c in set(cls.tolist()):
            ids=np.where(cls==c)[0]; boxes=[]
            for i in ids:
                cx,cy,bw,bh=rows[i,:4]; boxes.append([float(cx-bw/2),float(cy-bh/2),float(bw),float(bh)])
            picked=cv2.dnn.NMSBoxes(boxes,score[ids].tolist(),self.conf,self.nms)
            for j in np.asarray(picked).reshape(-1):
                i=ids[int(j)]; bx,by,bw,bh=boxes[int(j)]
                b=(max(0.,(bx-x)/ratio),max(0.,(by-y)/ratio),
                   min(float(w),(bx+bw-x)/ratio),min(float(h),(by+bh-y)/ratio))
                if b[2]<=b[0] or b[3]<=b[1]: continue
                label=self.labels[c]
                result.append(Detection(label,b,float(score[i]),self.sides.get(label,"unknown")))
        return result

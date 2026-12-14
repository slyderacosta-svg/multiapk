"""Experimental isolated conversion of trusted original KataCR checkpoints for offline video."""
import argparse, hashlib, json, sys, subprocess
from pathlib import Path

PIN="36ceb9fcfbd117c2ce3d97eacee435c1898eb7b8"
def digest(path):
    with Path(path).open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def main():
    p=argparse.ArgumentParser()
    p.add_argument("--source",type=Path,required=True);p.add_argument("--weight",type=Path,required=True)
    p.add_argument("--size",type=int,default=896);p.add_argument("--threads",type=int,default=12)
    p.add_argument("--trust-checkpoint",action="store_true")
    args=p.parse_args()
    if not args.trust_checkpoint: p.error("A trusted checkpoint is required; pickle may execute code")
    if args.size%32 or not 320<=args.size<=1280 or not 1<=args.threads<=32: p.error("Invalid size/threads")
    source=args.source.resolve()
    rev=subprocess.check_output(["git","-C",str(source),"rev-parse","HEAD"],text=True).strip()
    if rev!=PIN: raise ValueError("Unexpected KataCR source revision")
    if subprocess.check_output(["git","-C",str(source),"status","--porcelain","--untracked-files=no"],text=True).strip():
        raise ValueError("Modified upstream source")
    import torch
    import numpy as np
    import onnx
    import onnxruntime as ort
    sys.path.insert(0,str(source))
    from katacr.yolov8.custom_model import CRDetectionModel
    torch.set_num_threads(args.threads)
    torch.set_num_interop_threads(1)
    weight=args.weight.resolve()
    if weight.name not in ("detector1_v0.7.13.pt","detector2_v0.7.13.pt"): raise ValueError("Unexpected checkpoint name")
    # Explicit user consent is required before loading Python pickle.
    checkpoint=torch.load(str(weight),map_location="cpu",weights_only=False)
    model=checkpoint.get("ema")
    if model is None: model=checkpoint.get("model")
    if not isinstance(model,CRDetectionModel): raise ValueError("Not the expected KataCR model class")
    model=model.float().eval()
    names=model.names
    names=[names[i] if i in names else names[str(i)] for i in range(len(names))] if isinstance(names,dict) else list(names)
    head=model.model[-1]
    if names[-1]!="padding_belong" or len(names)!=head.nc:
        raise ValueError("Unexpected class map: final channel must be padding_belong")
    keep=[i for i,n in enumerate(names[:-1]) if not n.startswith("padding_")]
    labels=[names[i] for i in keep]
    if not labels or len(set(labels))!=len(labels): raise ValueError("Invalid labels")
    head.export=True;head.format="onnx";head.dynamic=False
    class Wrapper(torch.nn.Module):
        def __init__(self,net):
            super().__init__();self.net=net
            self.register_buffer("indices",torch.tensor(list(range(4))+[4+i for i in keep],dtype=torch.long))
        def forward(self,x):
            y=self.net(x)
            if isinstance(y,(tuple,list)): y=y[0]
            return torch.index_select(y,1,self.indices)
    wrapper=Wrapper(model).eval()
    x=torch.zeros(1,3,args.size,args.size)
    with torch.inference_mode():
        result=wrapper(x)
        if result.ndim!=3 or result.shape[1]!=4+len(labels): raise ValueError("Unexpected model output")
        expected=result.detach().numpy().copy()
        out=weight.with_name(f"{weight.stem}-{args.size}.onnx")
        tmp=out.with_suffix(".partial.onnx")
        torch.onnx.export(wrapper,x,str(tmp),input_names=["images"],output_names=["output0"],
                          opset_version=17,do_constant_folding=True,dynamo=False)
    onnx.checker.check_model(str(tmp))
    options=ort.SessionOptions();options.intra_op_num_threads=args.threads;options.inter_op_num_threads=1
    sess=ort.InferenceSession(str(tmp),sess_options=options,providers=["CPUExecutionProvider"])
    actual=sess.run(None,{"images":x.numpy()})[0]
    if actual.shape!=expected.shape or not np.allclose(actual,expected,rtol=2e-3,atol=2e-2):
        raise ValueError("ONNX differs from PyTorch on test tensor")
    del sess
    tmp.replace(out)
    meta={"format":"yolo_raw_xywh_class_scores","source":"https://github.com/wty-yy/KataCR/tree/"+PIN,
          "license":"upstream code MIT; checkpoint rights must be confirmed separately",
          "sha256":digest(out),"original_sha256":digest(weight),"model":out.name,
          "size":args.size,"labels":labels,"confidence":0.35,"nms":0.6,"sides":{},
          "notes":"Padding and belonging channel excluded; sides unknown; parity checked on one zero tensor only."}
    manifest=out.with_suffix(".json")
    manifest.write_text(json.dumps(meta,indent=2),encoding="utf-8")
    print("Manifest:",manifest)
    print("Classes:",len(labels),"ONNX SHA256:",meta["sha256"])
if __name__=="__main__": main()

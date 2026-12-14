import argparse,json,platform,time
from pathlib import Path
from statistics import median
import psutil
import numpy as np
ROOT=Path(__file__).resolve().parent
DATA=ROOT/"data"
def hardware():
    m=psutil.virtual_memory();d=psutil.disk_usage(str(ROOT))
    return {"system":platform.platform(),"processor":platform.processor(),
            "physical_cores":psutil.cpu_count(logical=False),"logical_cores":psutil.cpu_count(),
            "ram_total_gib":round(m.total/2**30,2),"ram_available_gib":round(m.available/2**30,2),
            "disk_free_gib":round(d.free/2**30,2)}
def run(manifest,threads,frames):
    from vision import Detector
    model=Detector(manifest,threads);p=psutil.Process();image=np.zeros((640,480,3),np.uint8)
    model.detect(image);lat=[];peak=p.memory_info().rss
    for i in range(frames):
        start=time.perf_counter();model.detect(image)
        lat.append((time.perf_counter()-start)*1000);peak=max(peak,p.memory_info().rss)
    return {"model":model.name,"threads":threads,"frames":frames,"p50_ms":median(lat),
            "p95_ms":sorted(lat)[min(len(lat)-1,int(.95*len(lat)))],
            "fps":1000*len(lat)/max(sum(lat),.001),"sampled_peak_rss_mib":round(peak/2**20,2),
            "note":"synthetic input: speed only, not accuracy"}
def main():
    p=argparse.ArgumentParser();p.add_argument("--manifest");p.add_argument("--threads",type=int,default=12);p.add_argument("--frames",type=int,default=12)
    args=p.parse_args()
    if not 1<=args.threads<=32 or not 1<=args.frames<=1000: p.error("invalid range")
    report={"hardware":hardware()}
    if args.manifest: report["benchmark"]=run(args.manifest,args.threads,args.frames)
    DATA.mkdir(exist_ok=True)
    (DATA/"hardware-benchmark.json").write_text(json.dumps(report,indent=2),encoding="utf-8")
    print(json.dumps(report,indent=2))
if __name__=="__main__": main()

"""Offline report evaluation. No screenshots or private data are uploaded by this script."""
import argparse, json, math, re
from pathlib import Path
FIELDS = ("clock","elixir","enemy_left","enemy_right","ally_left","ally_right","enemy_king","ally_king","card_1","card_2","card_3","card_4","next_card")
def norm(v):
    if v is None: return None
    v=str(v).split(" (",1)[0].strip().lower().replace(" ","_")
    return None if v in ("","?","unknown","null") else v
def value(result, field):
    for name, fields in (("side_towers_hp",FIELDS[2:6]),("king_hp_enemy_ally",FIELDS[6:8]),("hand",FIELDS[8:12])):
        if field in fields:
            items=result.get(name,[])
            i=fields.index(field)
            return norm(items[i]) if i<len(items) else None
    return norm(result.get(field))
def indexed(report):
    if report.get("schema_version")!=1: raise ValueError("Unsupported schema")
    entries=report.get("samples",[])
    result={}
    for sample in entries:
        sha=sample.get("sha256")
        if not isinstance(sha,str) or not re.fullmatch("[a-f0-9]{64}",sha): continue
        if sha in result: raise ValueError("Duplicate SHA-256")
        result[sha]=sample
    return result
def evaluate(report):
    tally={"labeled":0,"correct":0,"missing":0,"wrong":0}
    for sample in indexed(report).values():
        pred=sample.get("result",{})
        for field in FIELDS:
            truth=norm(sample.get("manual_reference",{}).get(field))
            if truth is None: continue
            tally["labeled"]+=1
            obs=value(pred,field)
            tally["correct" if obs==truth else "missing" if obs is None else "wrong"]+=1
    tally["accuracy"]=tally["correct"]/tally["labeled"] if tally["labeled"] else None
    return tally
def compare(base,current):
    old,new=indexed(base),indexed(current)
    pairs=sorted(old.keys()&new.keys())
    changes=[];timings=[]
    matched=0
    for sha in pairs:
        a,b=old[sha].get("result"),new[sha].get("result")
        if not isinstance(a,dict) or not isinstance(b,dict): continue
        matched+=1
        for f in FIELDS:
            x,y=value(a,f),value(b,f)
            if x!=y:changes.append({"sha256":sha,"field":f,"before":x,"after":y,"kind":"new_reading" if x is None else "lost_reading" if y is None else "changed_reading"})
        t1,t2=a.get("processing_ms"),b.get("processing_ms")
        if all(isinstance(t,(float,int)) and math.isfinite(t) and t>=0 for t in (t1,t2)):timings.append((t1,t2))
    return {"matched_samples":matched,"settings_equal":all(base.get(k)==current.get(k) for k in ("device_model","confidence_threshold","layout_mode","detailed_mode")),"new_readings":sum(c["kind"]=="new_reading" for c in changes),"lost_readings":sum(c["kind"]=="lost_reading" for c in changes),"changed_readings":sum(c["kind"]=="changed_reading" for c in changes),"baseline_total_ms":sum(t[0] for t in timings),"current_total_ms":sum(t[1] for t in timings),"changes":changes,"evaluation":evaluate(current)}
def main():
    p=argparse.ArgumentParser();p.add_argument("current",type=Path);p.add_argument("--baseline",type=Path);p.add_argument("--output",type=Path);args=p.parse_args()
    current=json.loads(args.current.read_text(encoding="utf-8"))
    result=compare(json.loads(args.baseline.read_text(encoding="utf-8")),current) if args.baseline else evaluate(current)
    s=json.dumps(result,indent=2,ensure_ascii=False)
    if args.output:args.output.write_text(s+"\n",encoding="utf-8")
    else:print(s)
if __name__=="__main__":main()

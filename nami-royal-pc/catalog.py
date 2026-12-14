"""Local card reference with provenance."""
import argparse, hashlib, json, re, urllib.request
from datetime import datetime, timezone
from pathlib import Path
URL="https://royaleapi.github.io/cr-api-data/json/cards.json"
CACHE=Path(__file__).resolve().parent/"data"/"catalog.json"
def norm(s): return re.sub(r"[^a-z0-9]","",str(s).lower())
class Catalog:
    def __init__(self,rows,metadata):
        self.metadata=metadata; self.index={}; self.ambiguous=set(); self.rows=[]
        for card in rows:
            if not isinstance(card,dict) or not card.get("key") or "id" not in card: continue
            self.rows.append(card)
            for key in (card.get("key"),card.get("name"),card.get("sc_key"),card.get("id")):
                if key is None: continue
                n=norm(key)
                if n in self.index and self.index[n]["id"]!=card["id"]: self.ambiguous.add(n)
                else: self.index[n]=card
        if not self.rows: raise ValueError("Empty catalog")
    def cost(self,label):
        key=norm(label)
        if key in self.ambiguous: return None
        card=self.index.get(key)
        if not card or norm(card["key"])=="mirror": return None
        cost=card.get("elixir")
        return cost if isinstance(cost,(int,float)) and not isinstance(cost,bool) and 0<=cost<=10 else None
    @classmethod
    def from_cache(cls,path):
        p=Path(path)
        if not p.exists(): return None
        data=json.loads(p.read_text(encoding="utf-8"))
        return cls(data["cards"],data["metadata"])
def import_catalog(raw,source,dest=CACHE):
    data=json.loads(raw)
    if not isinstance(data,list): raise ValueError("Expected card list")
    meta={"source":source,"downloaded_at":datetime.now(timezone.utc).isoformat(),
          "sha256":hashlib.sha256(raw).hexdigest(),"status":"historical_reference_not_current_patch"}
    cat=Catalog(data,meta)
    if len(cat.rows)<50: raise ValueError("Unexpectedly incomplete catalog")
    meta["count"]=len(cat.rows)
    dest=Path(dest);dest.parent.mkdir(parents=True,exist_ok=True)
    tmp=dest.with_suffix(".tmp")
    tmp.write_text(json.dumps({"metadata":meta,"cards":cat.rows},ensure_ascii=False,indent=2),encoding="utf-8")
    tmp.replace(dest)
    return meta
def main():
    p=argparse.ArgumentParser();p.add_argument("--file",type=Path);p.add_argument("--refresh",action="store_true")
    args=p.parse_args()
    if CACHE.exists() and not args.refresh and not args.file:
        print(json.dumps(Catalog.from_cache(CACHE).metadata,indent=2));return
    if args.file: raw=args.file.read_bytes();source=str(args.file)
    else:
        with urllib.request.urlopen(URL,timeout=45) as r: raw=r.read(10*1024*1024+1)
        if len(raw)>10*1024*1024: raise ValueError("Catalog too large")
        source=URL
    print(json.dumps(import_catalog(raw,source),indent=2))
if __name__=="__main__": main()

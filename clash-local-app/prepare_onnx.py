import pathlib, urllib.request, hashlib, json
import numpy as np
import onnxruntime as ort
root=pathlib.Path(__file__).parent/'app/src/main/assets'
root.mkdir(parents=True,exist_ok=True)
revision='4a4e4ffc5ec87b94f6fff85c33b0e2cd1dce70cb'
base=f'https://huggingface.co/PBatch23888/clashroyale/resolve/{revision}/'
specs={
'units_tiles':((1,489,368,3),{'tile_probs':(1,220,64,36),'foot_offsets':(1,2,64,36)}),
'card_embedder':((1,72,56,3),{'embeddings':(1,128)}),
'tower_hp_digits':((1,32,80,3),{'probs':(1,20,11)}),
'timer_digits':((1,40,64,3),{'probs':(1,16,13)}),
'elixir_digits':((1,32,32,3),{'probs':(1,8,11)})
}
report={}
for name,(shape,outputs) in specs.items():
    f=root/(name+'.onnx')
    urllib.request.urlretrieve(base+f.name,f)
    s=ort.InferenceSession(str(f),providers=['CPUExecutionProvider'])
    assert s.get_inputs()[0].name=='images' and s.get_inputs()[0].type=='tensor(uint8)'
    actual=s.run(list(outputs),{'images':np.zeros(shape,np.uint8)})
    for v,expected in zip(actual,outputs.values()):
        assert v.shape==expected and np.isfinite(v).all(), (name,v.shape,expected)
    report[name]={'sha256':hashlib.sha256(f.read_bytes()).hexdigest(),'outputs':{k:list(v) for k,v in outputs.items()}}
f=root/'card_embeddings.npz'
urllib.request.urlretrieve(base+f.name,f)
with np.load(f,allow_pickle=False) as z:
    names,vectors=z['names'],z['vectors']
    assert len(names)==len(vectors) and vectors.shape[1]==128 and np.isfinite(vectors).all()
    assert (np.linalg.norm(vectors,axis=1)>0).all()
    (root/'card_vectors.tsv').write_text('\n'.join(str(n.decode() if isinstance(n,bytes) else n)+'\t'+'\t'.join(map(str,v)) for n,v in zip(names,vectors)),encoding='utf8')
f.unlink()
(root/'model_report.json').write_text(json.dumps(report,indent=2))
print(json.dumps(report,indent=2))

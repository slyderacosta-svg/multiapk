import unittest
import tempfile
from pathlib import Path
from core import Detection,Tracker,Elixir,History,update_elixir
class Tests(unittest.TestCase):
    def test_tracking(self):
        tr=Tracker()
        a=tr.update([Detection("knight",(0,0,20,20))],0)[0].id
        b=tr.update([Detection("knight",(2,0,22,20))],.1)[0].id
        self.assertEqual(a,b)
        self.assertEqual(tr.update([], .2),[])
        self.assertEqual(tr.update([Detection("knight",(4,0,24,20))],.3)[0].id,a)
        self.assertNotEqual(tr.update([Detection("knight",(4,0,24,20))],1.1)[0].id,a)
    def test_elixir(self):
        e=Elixir(); e.observe(5); e.advance(2,.5,.5); e.spend(3,3)
        self.assertEqual((e.low,e.high),(3,3))
        self.assertFalse(e.spend(6,6)); self.assertEqual((e.low,e.high),(0,10))
    def test_unknown(self):
        states={"self":Elixir(),"enemy":Elixir()}
        values,_=update_elixir(states,{},1)
        self.assertEqual(values["enemy"]["high"],10)
        self.assertEqual(values["enemy"]["low"],0)
    def test_history_no_leak(self):
        with tempfile.TemporaryDirectory() as d:
            h=History(Path(d)/"db")
            a=h.start("a","annotations")
            for i in range(6):
                h.event(a,2*i,"enemy","a","annotated")
                h.event(a,2*i+1,"enemy","b","annotated")
            h.finish(a,"complete")
            b=h.start("b","annotations")
            h.event(b,0,"enemy","a","annotated");h.event(b,1,"enemy","c","annotated")
            self.assertEqual(h.predict(b,"enemy","a")["distribution"],{"b":1.0})
            h.close()
if __name__=="__main__": unittest.main()

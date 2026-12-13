import unittest
from report_eval import evaluate, compare
def report(*samples): return {"schema_version":1,"samples":list(samples)}
def sample(sha,result,ref=None): return {"sha256":sha*64,"result":result,"manual_reference":ref or {}}
class EvaluationTests(unittest.TestCase):
    def test_missing_not_correct(self):
        r=report(sample("a",{"clock":"1:26","hand":["arrows (92% similitud)","?"]},{"clock":"1:26","card_1":"arrows","card_2":"tesla","elixir":"3"}))
        e=evaluate(r);self.assertEqual((e["correct"],e["missing"],e["wrong"],e["labeled"]),(2,2,0,4))
    def test_no_labels_no_accuracy(self):
        self.assertIsNone(evaluate(report(sample("a",{"clock":"1:26"})))["accuracy"])
    def test_matching_by_sha_not_order(self):
        a=report(sample("a",{"clock":"1:26","elixir":"3","processing_ms":500}),sample("b",{"clock":"1:23"}))
        b=report(sample("b",{"clock":"1:23"}),sample("a",{"clock":"1:25","elixir":None,"processing_ms":400}))
        c=compare(a,b);self.assertEqual((c["matched_samples"],c["changed_readings"],c["lost_readings"]),(2,1,1))
        self.assertEqual(c["current_total_ms"],400)
    def test_duplicate_rejected(self):
        with self.assertRaises(ValueError):evaluate(report(sample("a",{}),sample("a",{})))
if __name__=="__main__":unittest.main()

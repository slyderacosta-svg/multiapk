import unittest
from catalog import Catalog
from core import Elixir,update_elixir
class CatalogTests(unittest.TestCase):
    def setUp(self):
        self.cat=Catalog([{"id":1,"key":"knight","name":"Knight","elixir":3},
                          {"id":2,"key":"mirror","name":"Mirror","elixir":1}],{})
    def test_costs(self):
        self.assertEqual(self.cat.cost("Knight"),3)
        self.assertIsNone(self.cat.cost("mirror"))
        self.assertIsNone(self.cat.cost("unknown"))
    def test_annotation_catalog(self):
        states={"self":Elixir(),"enemy":Elixir()}
        states["enemy"].observe(5)
        out,_=update_elixir(states,{"rates":{"enemy":[0,0]},"plays":[{"side":"enemy","label":"knight"}]},0,self.cat)
        self.assertEqual(out["enemy"]["low"],2)
        self.assertEqual(out["enemy"]["high"],2)
    def test_unknown_cost(self):
        states={"self":Elixir(),"enemy":Elixir()}
        states["enemy"].observe(5)
        out,issues=update_elixir(states,{"plays":[{"side":"enemy","label":"unknown"}]},0,self.cat)
        self.assertEqual(out["enemy"]["low"],0)
        self.assertTrue(issues)
    def test_income(self):
        states={"self":Elixir(),"enemy":Elixir()}
        states["enemy"].observe(4)
        out,_=update_elixir(states,{"income":[{"side":"enemy","amount":2}]},0,self.cat)
        self.assertEqual(out["enemy"]["high"],6)

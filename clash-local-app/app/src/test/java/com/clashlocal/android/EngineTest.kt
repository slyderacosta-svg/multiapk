package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class EngineTest {
    private val engine=LocalDecisionEngine()
    private val hog=Card("hog",4,Role.WIN)
    private val archer=Card("archers",3,Role.RANGED,true)
    private val knight=Card("knight",3,Role.MELEE)
    private val s=BattleState(listOf(hog,archer,knight),8,emptyList())
    @Test fun attack(){assertEquals(hog,engine.decide(s).card)}
    @Test fun reserve(){assertNull(engine.decide(s.copy(elixir=7)).card)}
    @Test fun unknown(){assertNull(engine.decide(s.copy(elixir=null)).card)}
    @Test fun stale(){assertNull(engine.decide(s.copy(frameAgeMs=1001)).card)}
    @Test fun lowConfidence(){assertNull(engine.decide(s.copy(confidence=.74)).card)}
    @Test fun inactive(){assertNull(engine.decide(s.copy(active=false)).card)}
    @Test fun defense(){assertEquals(archer,engine.decide(s.copy(elixir=3,threats=listOf(Threat(Lane.RIGHT,.9,true)))).card)}
    @Test fun noAirCounter(){assertNull(engine.decide(s.copy(hand=listOf(knight),threats=listOf(Threat(Lane.LEFT,.9,true)))).card)}
    @Test fun elixirContiguous(){assertEquals(6,Elixir.count(List(6){.8}+List(4){.1}))}
    @Test fun elixirNoSignal(){assertNull(Elixir.count(List(10){.0}))}
    @Test fun elixirAmbiguous(){assertNull(Elixir.count(listOf(.9,.1,.9)+List(7){.0}))}
    @Test fun mirror(){assertNull(Catalog.card("mirror",1,"Spell"))}
}

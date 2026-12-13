package com.clashlocal.android

enum class Lane { LEFT, RIGHT }
enum class Role { TANK, WIN, MELEE, RANGED, SWARM, BUILDING, SPELL }
data class Card(val name:String,val cost:Int,val role:Role,val hitsAir:Boolean=false,val splash:Boolean=false)
data class Threat(val lane:Lane,val pressure:Double,val air:Boolean=false,val swarm:Boolean=false)
data class BattleState(val hand:List<Card>,val elixir:Int?,val threats:List<Threat>,val preferredLane:Lane=Lane.LEFT,val confidence:Double=1.0,val frameAgeMs:Long=0,val active:Boolean=true)
data class Decision(val card:Card?=null,val zone:String?=null,val reason:String)
class LocalDecisionEngine {
    fun decide(s:BattleState):Decision {
        if (!s.active || !s.confidence.isFinite() || s.confidence !in .75..1.0 || s.frameAgeMs !in 0..1000) return Decision(reason="Estado no confiable")
        val e=s.elixir?.takeIf{it in 0..10} ?: return Decision(reason="Elixir desconocido")
        val legal=s.hand.filter{it.name.isNotBlank() && it.cost in 1..10 && it.cost<=e}
        if(legal.isEmpty()) return Decision(reason="Sin cartas asequibles")
        val t=s.threats.filter{it.pressure.isFinite() && it.pressure>=.6}.maxByOrNull{it.pressure}
        if(t!=null){
            val side=if(t.lane==Lane.LEFT) "left" else "right"
            val c=legal.filter{(!t.air||it.hitsAir)&&(it.role!=Role.SPELL||t.swarm&&it.splash)&&it.role!=Role.WIN}.maxByOrNull{
                (when(it.role){Role.BUILDING->5.0;Role.MELEE,Role.RANGED->4.5;Role.SWARM->4.0;Role.SPELL->3.5;Role.TANK->1.0;Role.WIN->-2.0})+(if(t.swarm&&it.splash)4 else 0)+(if(t.air&&it.hitsAir)2 else 0)-it.cost*.45
            } ?: return Decision(reason="Sin defensa adecuada")
            return Decision(c,when(c.role){Role.BUILDING->"center";Role.SPELL->"my "+side;else->"bottom "+side},"Defensa "+side)
        }
        if(e<8) return Decision(reason="Reservar elixir")
        val side=if(s.preferredLane==Lane.LEFT)"left" else "right"
        val c=legal.filter{it.role in setOf(Role.WIN,Role.TANK,Role.RANGED,Role.MELEE)&&e-it.cost>=2}.maxByOrNull{
            (when(it.role){Role.WIN->9;Role.TANK->8;Role.RANGED->4;else->3})-it.cost*.3
        } ?: return Decision(reason="Sin ataque conveniente")
        return Decision(c,if(c.role==Role.WIN)side else "bottom "+side,"Ataque con reserva")
    }
}
object Catalog {
    private val win=setOf("hog-rider","balloon","battle-ram","ram-rider","royal-giant","royal-hogs","wall-breakers","skeleton-barrel")
    private val tank=setOf("giant","golem","electro-giant","goblin-giant","giant-skeleton","lava-hound","elixir-golem","mega-knight","pekka")
    private val ranged=setOf("archers","musketeer","wizard","witch","baby-dragon","firecracker","dart-goblin","princess","hunter","ice-wizard","electro-wizard","electro-dragon","inferno-dragon","mega-minion","flying-machine","magic-archer","minions","minion-horde","bats","spear-goblins","skeleton-dragons","executioner","mother-witch","zappies","three-musketeers")
    private val swarm=setOf("skeletons","skeleton-army","goblins","goblin-gang","guards","barbarians","royal-recruits")
    private val splash=setOf("wizard","witch","baby-dragon","valkyrie","bowler","executioner","firecracker","arrows","fireball","zap","giant-snowball","poison","dark-prince")
    private val unsupported=setOf("mirror","clone","rage","heal-spirit","freeze","elixir-collector","miner","graveyard","goblin-barrel","rocket","tornado","earthquake","lightning","royal-delivery","the-log","barbarian-barrel","poison","arrows","fireball","zap","giant-snowball","x-bow","mortar")
    fun card(key:String,cost:Int,type:String):Card? {
        if(cost !in 1..10||key in unsupported)return null
        val role=when {key in win->Role.WIN;key in tank->Role.TANK;type.equals("Building",true)->Role.BUILDING;type.equals("Spell",true)->Role.SPELL;key in ranged->Role.RANGED;key in swarm->Role.SWARM;type.equals("Troop",true)->Role.MELEE;else->return null}
        return Card(key,cost,role,key in ranged||key in setOf("tesla","inferno-tower"),key in splash)
    }
}
object Elixir {
    // Conservative: unknown unless contiguous magenta fill covers the expected cells.
    fun count(cells:List<Double>):Int? {
        if(cells.size!=10||cells.any{!it.isFinite()||it<0||it>1})return null
        val n=cells.takeWhile{it>=.55}.size
        if(n==0||cells.drop(n).any{it>=.30})return null
        return n
    }
}

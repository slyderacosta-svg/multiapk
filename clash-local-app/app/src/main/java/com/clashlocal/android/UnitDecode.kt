package com.clashlocal.android
import kotlin.math.*
data class UnitMark(val name:String,val enemy:Boolean,val row:Float,val col:Float,val confidence:Float)
object UnitDecode {
    fun decode(probs:Array<Array<FloatArray>>,offset:Array<Array<FloatArray>>,labels:List<String>,threshold:Float):List<UnitMark>{
        require(probs.size==labels.size*2 && probs.all{it.size==64&&it.all{r->r.size==36}})
        require(offset.size==2&&offset.all{it.size==64&&it.all{r->r.size==36}})
        require(threshold in .1f..1f)
        val candidates=ArrayList<UnitMark>()
        for(c in probs.indices) for(r in 0 until 64) for(x in 0 until 36){
            val q=probs[c][r][x];if(!q.isFinite()||q<threshold||q>1f)continue
            val y=(r+offset[0][r][x])/2f;val xx=(x+offset[1][r][x])/2f
            if(!y.isFinite()||!xx.isFinite()||y !in 0f..32f||xx !in 0f..18f)continue
            candidates.add(UnitMark(labels[c/2],c%2==1,y,xx,q))
        }
        val kept=ArrayList<UnitMark>()
        for(m in candidates.sortedByDescending{it.confidence}){
            if(kept.any{it.enemy==m.enemy&&it.name==m.name&&hypot((it.row-m.row).toDouble(),(it.col-m.col).toDouble())<.6})continue
            kept.add(m);if(kept.size>=200)break
        }
        return kept
    }
    // A repeated large troop must not count twice when neighboring cells point to it.
    private val large=setOf("rune_giant","giant","electro_giant","royal_giant","golem","mega_knight","pekka","giant_skeleton","balloon","goblin_giant","cannon_cart","bowler","baby_dragon","inferno_dragon","electro_dragon")
    private fun distance(a:UnitMark,b:UnitMark)=hypot((a.row-b.row).toDouble(),(a.col-b.col).toDouble())
    private fun radius(a:UnitMark)=if(a.name in large)1.35 else .65
    private fun inside(m:UnitMark)=m.row in .35f..31.65f&&m.col in .35f..17.65f
    fun combine(original:List<UnitMark>,alternate:List<UnitMark>,threshold:Float):List<UnitMark>{
        val a=original.filter(::inside);val b=alternate.filter(::inside)
        val candidates=(a+b).filter{m->
            val support=(if(m in a)b else a).any{it.enemy==m.enemy&&it.name==m.name&&distance(it,m)<=1.0}
            support||m.confidence>=maxOf(threshold,.65f)
        }.sortedByDescending{it.confidence}
        val kept=mutableListOf<UnitMark>()
        for(m in candidates){
            if(kept.any{it.enemy==m.enemy&&it.name==m.name&&distance(it,m)<=radius(m)})continue
            kept.add(m)
        }
        return kept
    }
    fun selectReading(readings:List<Pair<String,Float>>,tower:Boolean):String?{
        val valid=readings.filter{it.second.isFinite()&&it.second>=.65f}
        val grouped=valid.groupBy{it.first}
        if(grouped.isEmpty())return null
        // A shorter prefix may be a clipped tower digit. Do not prefer it over a strong complete reading.
        val candidates=grouped.filter{(s,v)->!tower||!grouped.any{(other,w)->other.length>s.length&&other.startsWith(s)&&w.maxOf{it.second}>=.80f}}
        val sorted=candidates.entries.sortedWith(compareByDescending<Map.Entry<String,List<Pair<String,Float>>>>{it.value.count{v->v.second>=.8f}}.thenByDescending{it.value.maxOf{v->v.second}})
        val best=sorted.firstOrNull()?:return null
        val score=best.value.maxOf{it.second}
        val rival=sorted.drop(1).maxOfOrNull{it.value.maxOf{v->v.second}}?:0f
        val agrees=best.value.size>=2&&score>=.80f
        return if((agrees&&rival<score-.04f)||(score>=.90f&&rival<score-.08f)||(tower&&score>=.80f&&rival<.65f))best.key else null
    }
    fun normalizeClock(text:String):String?{
        if(!Regex("[+]?[0-9]{3}").matches(text))return null
        val s=text.dropLast(2)+":"+text.takeLast(2)
        return s.takeIf{Regex("[+]?\\d:[0-5]\\d").matches(it)}
    }
    fun ctc(rows:Array<FloatArray>,chars:String,minimum:Float=.8f):Pair<String,Float>?{
        var prev=0;var best=0f;var confidence=1f;val result=StringBuilder()
        for(row in rows){
            if(row.size!=chars.length+1||row.any{!it.isFinite()})return null
            val k=row.indices.maxByOrNull{row[it]}?:return null
            if(k!=prev){if(prev!=0)confidence=min(confidence,best);best=0f;if(k!=0)result.append(chars[k-1])}
            if(k!=0)best=max(best,row[k]);prev=k
        }
        if(prev!=0)confidence=min(confidence,best)
        return if(result.isNotEmpty()&&confidence>=minimum)result.toString() to confidence else null
    }
}

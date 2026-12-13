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

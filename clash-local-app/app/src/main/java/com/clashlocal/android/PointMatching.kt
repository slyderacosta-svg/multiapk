package com.clashlocal.android
import kotlin.math.*
data class ReviewPoint(val name:String,val side:String,val x:Double,val y:Double)
object PointMatching{
    // Maximum one-to-one matching within normalized screenshot-distance tolerance.
    // Class and side must match; coordinates are display estimates, not pixel truth.
    fun count(labels:List<ReviewPoint>,predictions:List<ReviewPoint>,tolerance:Double=.045):Int{
        require(tolerance>0&&tolerance<=1)
        val owner=IntArray(predictions.size){-1}
        val neighbors=labels.map{a->predictions.indices.filter{i->
            val b=predictions[i];a.name==b.name&&a.side==b.side&&hypot(a.x-b.x,a.y-b.y)<=tolerance
        }.sortedBy{i->hypot(a.x-predictions[i].x,a.y-predictions[i].y)}}
        fun visit(i:Int,seen:BooleanArray):Boolean{
            for(j in neighbors[i]){
                if(seen[j])continue
                seen[j]=true
                if(owner[j]<0||visit(owner[j],seen)){owner[j]=i;return true}
            }
            return false
        }
        var n=0
        for(i in labels.indices)if(visit(i,BooleanArray(predictions.size)))n++
        return n
    }
}

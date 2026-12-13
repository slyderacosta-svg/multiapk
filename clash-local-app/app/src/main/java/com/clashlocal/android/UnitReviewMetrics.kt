package com.clashlocal.android
import org.json.JSONObject
object UnitReviewMetrics{
    fun review(reference:JSONObject,prediction:JSONObject):JSONObject{
        val arr=reference.optJSONArray("unit_points")
        val complete=reference.optBoolean("units_complete")
        if(arr==null)return JSONObject().put("labeled",false).put("complete",false)
        val labels=(0 until minOf(arr.length(),200)).mapNotNull{i->
            val o=arr.optJSONObject(i)?:return@mapNotNull null
            val x=o.optDouble("x");val y=o.optDouble("y")
            val name=o.optString("class");val side=o.optString("side")
            if(x !in 0.0..1.0||y !in 0.0..1.0||name.isBlank()||side !in listOf("ally","enemy"))null else ReviewPoint(name,side,x,y)
        }
        val units=prediction.optJSONArray("units_combined")
        val shift=if(prediction.optString("profile")=="Repetición")76.0 else 0.0
        val preds=if(units==null)emptyList()else (0 until minOf(units.length(),200)).mapNotNull{i->
            val u=units.optJSONObject(i)?:return@mapNotNull null
            val x=u.optDouble("col")/18.0
            val y=(88.0+shift+u.optDouble("row")/32.0*388.0)/652.0
            if(x !in 0.0..1.0||y !in 0.0..1.0)null else ReviewPoint(u.optString("class"),u.optString("side"),x,y)
        }
        val matched=PointMatching.count(labels,preds)
        val validComplete=complete&&labels.size==arr.length()&&units!=null
        return JSONObject().put("labeled",labels.isNotEmpty()||validComplete).put("complete",validComplete)
            .put("matching_method","approximate_display_points_v1").put("tolerance",.045).put("labels",labels.size)
            .put("predictions",preds.size).put("matched",matched).put("unmatched_labels",labels.size-matched)
            .put("unmatched_predictions",if(validComplete)preds.size-matched else JSONObject.NULL)
    }
}

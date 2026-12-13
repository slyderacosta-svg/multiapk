package com.clashlocal.android
import org.json.JSONArray
import org.json.JSONObject
object LabEvaluation{
    private val keys=listOf("clock","elixir","enemy_left","enemy_right","ally_left","ally_right","enemy_king","ally_king","card_1","card_2","card_3","card_4","next_card")
    private fun normalize(value:String?):String?=value?.substringBefore(" (")?.trim()?.lowercase(java.util.Locale.ROOT)?.replace(' ','_')?.takeIf{it.isNotEmpty()&&it!="?"&&it!="unknown"&&it!="null"}
    private fun value(o:JSONObject,k:String):String?{
        val side=listOf("enemy_left","enemy_right","ally_left","ally_right").indexOf(k)
        val king=listOf("enemy_king","ally_king").indexOf(k)
        val card=listOf("card_1","card_2","card_3","card_4").indexOf(k)
        val raw=when{
            side>=0->o.optJSONArray("side_towers_hp")?.optString(side)
            king>=0->o.optJSONArray("king_hp_enemy_ally")?.optString(king)
            card>=0->o.optJSONArray("hand")?.optString(card)
            else->o.optString(k)
        }
        return normalize(raw)
    }
    private fun samples(o:JSONObject):List<JSONObject>{
        val a=o.optJSONArray("samples")?:return emptyList()
        return (0 until a.length()).mapNotNull{a.optJSONObject(it)}
    }
    fun audit(fast:JSONObject,full:JSONObject):JSONObject{
        val diffs=JSONArray()
        for(k in keys.take(8))if(value(fast,k)!=value(full,k))diffs.put(JSONObject().put("field",k).put("adaptive",value(fast,k)?:JSONObject.NULL).put("exhaustive",value(full,k)?:JSONObject.NULL))
        return JSONObject().put("adaptive_ms",fast.optLong("processing_ms")).put("exhaustive_ms",full.optLong("processing_ms"))
            .put("hud_equal",diffs.length()==0).put("differences",diffs)
    }
    fun evaluate(report:JSONObject):JSONObject{
        var expected=0;var correct=0;var missing=0;var wrong=0
        var auditCount=0;var auditDiff=0;var adaptiveMs=0L;var exhaustiveMs=0L
        var completeUnits=0;var partialUnits=0;var tp=0;var fp=0;var fn=0
        val perField=JSONObject()
        for(k in keys)perField.put(k,JSONObject().put("labeled",0).put("correct",0).put("missing",0).put("wrong",0))
        for(s in samples(report)){
            val u=s.optJSONObject("unit_review")
            if(u!=null&&u.optBoolean("labeled")){
                if(u.optBoolean("complete")){completeUnits++;tp+=u.optInt("matched");fp+=u.optInt("unmatched_predictions");fn+=u.optInt("unmatched_labels")}else partialUnits++
            }
            val a=s.optJSONObject("hud_audit")
            if(a!=null){auditCount++;if(!a.optBoolean("hud_equal"))auditDiff++;adaptiveMs+=a.optLong("adaptive_ms");exhaustiveMs+=a.optLong("exhaustive_ms")}
            val ref=s.optJSONObject("manual_reference")?:continue
            val pred=s.optJSONObject("result")?:JSONObject()
            for(k in keys){
                val truth=normalize(ref.optString(k))?:continue
                val f=perField.getJSONObject(k)
                expected++;f.put("labeled",f.getInt("labeled")+1)
                val observed=value(pred,k)
                val bucket=when{observed==truth->{correct++;"correct"};observed==null->{missing++;"missing"};else->{wrong++;"wrong"}}
                f.put(bucket,f.getInt(bucket)+1)
            }
        }
        return JSONObject().put("manual_labeled_fields",expected).put("correct",correct).put("missing",missing).put("wrong",wrong)
            .put("accuracy",if(expected==0)JSONObject.NULL else correct.toDouble()/expected)
            .put("per_field",perField).put("audit_samples",auditCount).put("audit_differing_samples",auditDiff)
            .put("adaptive_total_ms",adaptiveMs).put("exhaustive_total_ms",exhaustiveMs)
            .put("unit_annotation_review",JSONObject().put("complete_samples",completeUnits).put("partial_samples",partialUnits)
                .put("matched",tp).put("unmatched_predictions",fp).put("unmatched_labels",fn)
                .put("approx_precision",if(completeUnits>0&&tp+fp>0)tp.toDouble()/(tp+fp) else JSONObject.NULL)
                .put("approx_recall",if(completeUnits>0&&tp+fn>0)tp.toDouble()/(tp+fn) else JSONObject.NULL))
    }
    fun compare(base:JSONObject,current:JSONObject):JSONObject{
        val before=samples(base).filter{it.optString("sha256").matches(Regex("[a-f0-9]{64}"))}.associateBy{it.optString("sha256")}
        var matched=0;var gained=0;var lost=0;var changed=0;var msBefore=0L;var msAfter=0L;var timingPairs=0
        val changes=JSONArray()
        for(s in samples(current)){
            val old=before[s.optString("sha256")]?.optJSONObject("result")?:continue
            val now=s.optJSONObject("result")?:continue
            matched++
            if(old.has("processing_ms")&&now.has("processing_ms")){msBefore+=old.optLong("processing_ms");msAfter+=now.optLong("processing_ms");timingPairs++}
            for(k in keys){
                val x=value(old,k);val y=value(now,k)
                if(x==y)continue
                val kind=when{x==null->{gained++;"new_reading"};y==null->{lost++;"lost_reading"};else->{changed++;"changed_reading"}}
                changes.put(JSONObject().put("sha256",s.optString("sha256")).put("field",k).put("before",x?:JSONObject.NULL).put("after",y?:JSONObject.NULL).put("kind",kind))
            }
        }
        val settingsEqual=base.optString("device_model")==current.optString("device_model")&&kotlin.math.abs(base.optDouble("confidence_threshold")-current.optDouble("confidence_threshold"))<.0001&&base.optString("layout_mode")==current.optString("layout_mode")&&base.optBoolean("detailed_mode")==current.optBoolean("detailed_mode")
        return JSONObject().put("baseline_version",base.optString("app_version")).put("matched_samples",matched)
            .put("new_readings",gained).put("lost_readings",lost).put("changed_readings",changed)
            .put("settings_equal",settingsEqual).put("timing_pairs",timingPairs).put("baseline_total_ms",msBefore).put("current_total_ms",msAfter).put("changes",changes)
    }
    fun summary(report:JSONObject):String{
        val e=report.getJSONObject("evaluation")
        val ref=if(e.optInt("manual_labeled_fields")==0)"Sin etiquetas verificadas: precisión no medida." else "Referencias: ${e.optInt("correct")}/${e.optInt("manual_labeled_fields")} correctas; ${e.optInt("wrong")} incorrectas, ${e.optInt("missing")} sin lectura."
        val audit=if(e.optInt("audit_samples")==0)"" else "\nAuditoría HUD: ${e.optInt("audit_samples")-e.optInt("audit_differing_samples")}/${e.optInt("audit_samples")} coinciden; ${e.optLong("adaptive_total_ms")} / ${e.optLong("exhaustive_total_ms")} ms (motor completo)."
        val b=report.optJSONObject("baseline_comparison")
        return ref+audit+(b?.let{"\nComparación ${it.optString("baseline_version")}: ${it.optInt("matched_samples")} pares; ${it.optInt("new_readings")} nuevas, ${it.optInt("lost_readings")} perdidas, ${it.optInt("changed_readings")} cambiadas. Coincidencia no equivale a exactitud."}?:"")
    }
}

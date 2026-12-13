package com.clashlocal.android
import org.json.JSONArray
import org.json.JSONObject
object BatchReport {
    private fun strings(items:List<String?>):JSONArray=JSONArray().apply{items.forEach{put(it?:JSONObject.NULL)}}
    private fun units(items:List<UnitMark>):JSONArray=JSONArray().apply{
        items.forEach{u->put(JSONObject().put("class",u.name).put("side",if(u.enemy)"enemy" else "ally")
            .put("row",u.row.toDouble()).put("col",u.col.toDouble()).put("confidence",u.confidence.toDouble()))}
    }
    fun result(r:Readout):JSONObject=JSONObject()
        .put("profile",r.profile).put("processing_ms",r.ms)
        .put("elixir",r.elixir?:JSONObject.NULL).put("clock",r.timer?:JSONObject.NULL)
        .put("side_towers_hp",strings(r.hp)).put("side_towers_order",JSONArray(listOf("enemy_left","enemy_right","ally_left","ally_right")))
        .put("side_tower_states",strings(r.towerStates))
        .put("king_hp_enemy_ally",strings(r.kings))
        .put("hand",strings(r.cards)).put("next_card",r.nextCard)
        .put("enemy_hand",strings(r.enemyCards)).put("enemy_elixir",r.enemyElixir?:JSONObject.NULL)
        .put("units_combined",units(r.units)).put("units_original",units(r.original))
        .put("units_contrast",units(r.alternate)).put("units_zoom_independent",units(r.zoom))
        .put("detailed_mode",r.detailed)
        .put("visual_marker_candidates",JSONArray().apply{r.unknownMarkers.forEach{m->put(JSONObject().put("side_color_hint",m.side).put("box_xywh_normalized_368x652",JSONArray(listOf(m.x,m.y,m.w,m.h))))}})
        .put("phase_ms",JSONObject(r.timings)).put("hud_adaptive",r.hudAdaptive)
        .put("diagnostics",strings(r.diagnostics))
        .put("regions",JSONArray().apply{r.regions.forEach{region->put(JSONObject().put("label",region.label)
            .put("box_xywh_normalized_368x652",JSONArray(region.box.toList())).put("color_argb",region.color))}})
}

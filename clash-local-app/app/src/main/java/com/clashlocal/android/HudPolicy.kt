package com.clashlocal.android
object HudPolicy {
    // A fast exit needs two high-confidence *complete* identical readings.
    // A competing high-confidence reading forces exhaustive evaluation.
    fun earlyAgreement(values:List<Pair<String,Float>>,tower:Boolean):String?{
        val strong=values.filter{it.second.isFinite()&&it.second>=.90f&&(!tower||it.first.length==4)}
        val winner=strong.groupBy{it.first}.entries.firstOrNull{it.value.size>=2}?.key?:return null
        if(values.any{it.first!=winner&&it.second.isFinite()&&it.second>=.80f&&(!tower||!(it.first.length<winner.length&&winner.startsWith(it.first)))})return null
        return winner.takeIf{UnitDecode.selectReading(values,tower)==it}
    }
}

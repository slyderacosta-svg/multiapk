package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class ClockRegressionTest {
    @Test fun missingSeparator(){
        assertEquals("2:31",UnitDecode.normalizeClock("231"))
        assertEquals("1:10",UnitDecode.normalizeClock("110"))
        assertNull(UnitDecode.normalizeClock("199"))
        assertNull(UnitDecode.normalizeClock("23"))
    }
    @Test fun originalHudReference(){
        assertEquals("2:46",UnitDecode.selectReading(listOf("2:46" to .71f,"2:46" to .98f),false))
        assertEquals("3668",UnitDecode.selectReading(listOf("366" to .99f,"3668" to .95f),true))
        assertEquals("2522",UnitDecode.selectReading(listOf("2522" to .90f,"22" to .54f,"2522" to .90f),true))
    }
}

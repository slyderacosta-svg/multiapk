package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class ReplayCalibrationTest {
    @Test fun mergesLargeAndRejectsEdge(){
        val a=UnitMark("rune_giant",true,23f,1.5f,.7f)
        val b=a.copy(col=2.5f,confidence=.68f)
        val edge=UnitMark("valkyrie",true,0f,0f,.95f)
        val r=UnitDecode.combine(listOf(a,edge),listOf(b),.4f)
        assertEquals(1,r.size)
    }
    @Test fun preservesSeparateSmallUnits(){
        val a=UnitMark("skeleton",false,20f,5f,.9f)
        val b=a.copy(col=6f)
        assertEquals(2,UnitDecode.combine(listOf(a,b),emptyList(),.4f).size)
    }
    @Test fun rejectsUnsupportedWeak(){
        assertTrue(UnitDecode.combine(listOf(UnitMark("archer",true,10f,10f,.41f)),emptyList(),.4f).isEmpty())
    }
    @Test fun choosesCompleteTowerAndConsistentTimer(){
        assertEquals("3668",UnitDecode.selectReading(listOf("366" to .99f,"3668" to .82f),true))
        assertEquals("2:46",UnitDecode.selectReading(listOf("2:46" to .71f,"2:46" to .98f),false))
        assertNull(UnitDecode.selectReading(listOf("3346" to .90f,"3546" to .89f),true))
    }
}

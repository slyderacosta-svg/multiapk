package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class UnitDecodeTest {
    @Test fun sidesAndOffsets(){
        val p=Array(2){Array(64){FloatArray(36)}}
        val o=Array(2){Array(64){FloatArray(36)}}
        p[0][10][10]=.9f;p[0][10][11]=.8f;p[1][20][20]=.85f;o[1][10][11]=-1f
        val r=UnitDecode.decode(p,o,listOf("archer"),.4f)
        assertEquals(2,r.size);assertTrue(r.any{it.enemy});assertTrue(r.any{!it.enemy})
    }
    @Test fun ctc(){
        val rows=arrayOf(floatArrayOf(.01f,.99f,.0f),floatArrayOf(.01f,.99f,.0f),floatArrayOf(.99f,.0f,.0f),floatArrayOf(.01f,.0f,.99f))
        assertEquals("01",UnitDecode.ctc(rows,"01")?.first)
    }
}

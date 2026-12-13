package com.clashlocal.android
import org.junit.Test
import org.junit.Assert.*
class MarkerScanTest{
    @Test fun fixedTowerStripsExcluded(){
        val p=IntArray(368*652){0xff202020.toInt()}
        fun strip(x:Int,y:Int){for(yy in y..y+1)for(xx in x..x+11)p[yy*368+xx]=0xffff2525.toInt()}
        strip(87,116);strip(306,399);strip(190,270)
        val r=MarkerScan.scanPixels(p,368,652,false,true)
        assertEquals(1,r.size);assertEquals(190,r[0].x)
    }
    @Test fun saturatedDecorationWithoutDarkEdgeRejected(){
        val p=IntArray(368*652){0xffcccccc.toInt()}
        for(y in 250..251)for(x in 100..113)p[y*368+x]=0xffff2525.toInt()
        assertTrue(MarkerScan.scanPixels(p,368,652,false,true).isEmpty())
    }
}

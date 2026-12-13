package com.clashlocal.android
import android.graphics.Bitmap
import android.graphics.Color
data class VisualMarker(val x:Int,val y:Int,val w:Int,val h:Int,val side:String)
object MarkerScan{
    // Experimental colored horizontal strips, not classified troop detections.
    fun scan(b:Bitmap,replay:Boolean):List<VisualMarker>{
        val w=b.width;val h=b.height;val pixels=IntArray(w*h)
        b.getPixels(pixels,0,w,0,0,w,h)
        val dy=if(replay)76 else 0
        val top=90+dy;val bottom=minOf(h-1,480+dy)
        fun side(c:Int):Int{
            val r=Color.red(c);val g=Color.green(c);val bl=Color.blue(c)
            return if(r>160&&r>g+65&&r>bl+45)1 else if(bl>165&&bl>r+60&&g>95&&bl>g+15)2 else 0
        }
        val out=mutableListOf<VisualMarker>()
        for(y in top until bottom){
            var x=25
            while(x<w-25){
                val s=side(pixels[y*w+x]);if(s==0){x++;continue}
                val left=x
                while(x<w-25&&side(pixels[y*w+x])==s)x++
                val len=x-left
                if(len !in 5..19)continue
                var same=0
                for(xx in left until x)if(side(pixels[(y+1)*w+xx])==s)same++
                if(same<len*.6)continue
                val label=if(s==1)"red" else "blue"
                if(out.any{it.side==label&&kotlin.math.abs(it.x-left)<10&&kotlin.math.abs(it.y-y)<8})continue
                out.add(VisualMarker(left,y,len,3,label))
                if(out.size>=100)return out
            }
        }
        return out
    }
}

package com.clashlocal.android
import android.graphics.Bitmap
data class VisualMarker(val x:Int,val y:Int,val w:Int,val h:Int,val side:String)
object MarkerScan{
    fun scan(b:Bitmap,replay:Boolean,tall:Boolean):List<VisualMarker>{
        val pixels=IntArray(b.width*b.height)
        b.getPixels(pixels,0,b.width,0,0,b.width,b.height)
        return scanPixels(pixels,b.width,b.height,replay,tall)
    }
    // Pure pixel heuristic for offline review. Not a confirmed unit or team classification.
    fun scanPixels(pixels:IntArray,w:Int,h:Int,replay:Boolean,tall:Boolean):List<VisualMarker>{
        require(w==368&&h==652&&pixels.size==w*h)
        val dy=if(replay)76 else 0
        val top=90+dy;val bottom=minOf(h-4,480+dy)
        fun side(c:Int):Int{
            val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val bl=c and 255
            return if(r>160&&r>g+65&&r>bl+45)1 else if(bl>165&&bl>r+60&&g>95&&bl>g+15)2 else 0
        }
        fun dark(c:Int):Boolean{
            val r=(c ushr 16) and 255;val g=(c ushr 8) and 255;val b=c and 255
            return maxOf(r,g,b)<115
        }
        fun fixed(x:Int,y:Int):Boolean{
            val yy=y-dy
            val right=if(tall||replay)277 else 245
            val left=if(tall||replay)60 else 65
            val bottomY=if(tall||replay)398 else 406
            return (yy in 90..155&&(x in (left-16)..(left+58)||x in (right-16)..(right+58)||x in 145..220&&yy<105))||
                   (yy in (bottomY-31)..(bottomY+21)&&(x in (left-16)..(left+58)||x in (right-16)..(right+58)))||
                   (yy in 415..480&&x in 135..230)
        }
        val out=mutableListOf<VisualMarker>()
        for(y in top until bottom){
            var x=12
            while(x<w-12){
                val s=side(pixels[y*w+x]);if(s==0){x++;continue}
                val left=x
                while(x<w-12&&side(pixels[y*w+x])==s)x++
                val len=x-left
                if(len !in 7..20||fixed(left+len/2,y))continue
                var same=0;var edge=0
                for(xx in left until x){
                    if(side(pixels[(y+1)*w+xx])==s)same++
                    if(dark(pixels[(y-1)*w+xx])||dark(pixels[(y+2)*w+xx]))edge++
                }
                if(same<len*.75||edge<len*.5)continue
                val label=if(s==1)"red" else "blue"
                if(out.any{it.side==label&&kotlin.math.abs(it.x+it.w/2-left-len/2)<10&&kotlin.math.abs(it.y-y)<9})continue
                out.add(VisualMarker(left,y,len,3,label))
                if(out.size>=60)return out
            }
        }
        return out
    }
}

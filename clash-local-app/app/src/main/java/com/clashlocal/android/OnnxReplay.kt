package com.clashlocal.android
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import ai.onnxruntime.*
import java.nio.ByteBuffer
import kotlin.math.sqrt

data class Readout(val units:List<UnitMark>,val cards:List<String>,val elixir:String?,val timer:String?,val hp:List<String?>,val ms:Long)
class OnnxReplay(private val context:Context):AutoCloseable{
    private val env=OrtEnvironment.getEnvironment()
    private val sessions=mutableMapOf<String,OrtSession>()
    private val labels=context.assets.open("unit_labels.txt").bufferedReader().readLines()
    private val refs=context.assets.open("card_vectors.tsv").bufferedReader().readLines().map{
        val v=it.split('\t');v[0] to v.drop(1).map(String::toFloat).toFloatArray()
    }
    private fun session(name:String):OrtSession=sessions.getOrPut(name){
        val bytes=context.assets.open(name+".onnx").use{it.readBytes()}
        OrtSession.SessionOptions().use{opt->opt.setIntraOpNumThreads(2);env.createSession(bytes,opt)}
    }
    private fun rgb(b:Bitmap,x:Int,y:Int,w:Int,h:Int,ow:Int,oh:Int,pad:Boolean=false):ByteArray{
        val crop=Bitmap.createBitmap(b,x,y,w,h)
        val bitmap=if(pad)crop else Bitmap.createScaledBitmap(crop,ow,oh,true)
        try{
            require(bitmap.width<=ow&&bitmap.height<=oh)
            val px=IntArray(bitmap.width*bitmap.height)
            bitmap.getPixels(px,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            val out=ByteArray(ow*oh*3)
            for(r in 0 until bitmap.height)for(c in 0 until bitmap.width){
                val a=px[r*bitmap.width+c];val i=(r*ow+c)*3
                out[i]=Color.red(a).toByte();out[i+1]=Color.green(a).toByte();out[i+2]=Color.blue(a).toByte()
            }
            return out
        }finally{if(bitmap!==b&&bitmap!==crop)bitmap.recycle();if(crop!==b)crop.recycle()}
    }
    private fun run(name:String,bytes:ByteArray,h:Int,w:Int,output:String,second:String?=null):Pair<Any,Any?>{
        val s=session(name)
        val buf=ByteBuffer.allocateDirect(bytes.size);buf.put(bytes);buf.rewind()
        OnnxTensor.createTensor(env,buf,longArrayOf(1,h.toLong(),w.toLong(),3),OnnxJavaType.UINT8).use{tensor->
            s.run(mapOf("images" to tensor)).use{r->
                return r.get(output).get().value to second?.let{r.get(it).get().value}
            }
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun digits(b:Bitmap,name:String,box:IntArray,ow:Int,oh:Int,chars:String):String?{
        val a=run(name,rgb(b,box[0],box[1],box[2],box[3],ow,oh,true),oh,ow,"probs").first as Array<Array<FloatArray>>
        return UnitDecode.ctc(a[0],chars)?.first
    }
    @Suppress("UNCHECKED_CAST")
    private fun card(b:Bitmap,box:IntArray):String{
        val a=(run("card_embedder",rgb(b,box[0],box[1],box[2],box[3],56,72),72,56,"embeddings").first as Array<FloatArray>)[0]
        fun norm(v:FloatArray)=sqrt(v.sumOf{(it*it).toDouble()})
        val na=norm(a);if(na<=0)return "?"
        val scored=refs.map{(n,v)->n to (a.indices.sumOf{(a[it]*v[it]).toDouble()}/(na*norm(v)))}
        val best=scored.maxByOrNull{it.second}?:return "?"
        return if(best.second.isFinite()&&best.second>=.75) "${best.first} (${(best.second*100).toInt()}% similitud)" else "?"
    }
    @Suppress("UNCHECKED_CAST")
    fun analyze(original:Bitmap,threshold:Float,tall:Boolean):Readout{
        val start=android.os.SystemClock.elapsedRealtime()
        val b=Bitmap.createScaledBitmap(original,368,652,true)
        try{
            // Legacy ONNX model card specifies the 5–80% arena strip.
            val u=run("units_tiles",rgb(b,0,32,368,489,368,489),489,368,"tile_probs","foot_offsets")
            val units=UnitDecode.decode((u.first as Array<Array<Array<FloatArray>>>)[0],(u.second as Array<Array<Array<FloatArray>>>)[0],labels,threshold)
            // Tall layout calibrated approximately from the supplied phone screenshot.
            val hand=(0..3).map{i->
                val box=if(tall)intArrayOf(84+i*69,565,62,63)else intArrayOf(87+i*66,546,61,76)
                card(b,box)
            }
            val e=digits(b,"elixir_digits",if(tall)intArrayOf(99,624,32,28)else intArrayOf(100,618,32,28),32,32,"0123456789")?.takeIf{(it.toIntOrNull() ?: -1) in 0..10}
            val t=digits(b,"timer_digits",if(tall)intArrayOf(304,24,64,37)else intArrayOf(304,31,64,37),64,40,"0123456789:+")?.takeIf{Regex("\\+?\\d:[0-5]\\d").matches(it)}
            val boxes=if(tall)listOf(intArrayOf(58,108,64,32),intArrayOf(274,108,64,32),intArrayOf(58,394,64,32),intArrayOf(274,394,64,32)) else listOf(intArrayOf(65,104,64,32),intArrayOf(245,104,64,32),intArrayOf(65,400,64,32),intArrayOf(245,400,64,32))
            val hp=boxes.map{digits(b,"tower_hp_digits",it,80,32,"0123456789")}
            return Readout(units,hand,e,t,hp,android.os.SystemClock.elapsedRealtime()-start)
        }finally{if(b!==original)b.recycle()}
    }
    override fun close(){sessions.values.forEach{it.close()};sessions.clear()}
}

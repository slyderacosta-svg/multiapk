package com.clashlocal.android
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import ai.onnxruntime.*
import java.nio.ByteBuffer
import kotlin.math.sqrt

data class Readout(val units:List<UnitMark>,val cards:List<String>,val elixir:String?,val timer:String?,val hp:List<String?>,val ms:Long,val alternate:List<UnitMark>,val regions:List<Region>,val diagnostics:List<String>)
data class Region(val label:String,val box:IntArray,val color:Int)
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
    private data class Candidate(val box:IntArray,val scaledW:Int=0,val scaledH:Int=0)
    private data class Reading(val text:String,val score:Float,val candidate:Candidate)
    private fun digitInput(b:Bitmap,c:Candidate,ow:Int,oh:Int):ByteArray{
        val z=c.box
        if(c.scaledW==0)return rgb(b,z[0],z[1],z[2],z[3],ow,oh,true)
        require(c.scaledW<=ow&&c.scaledH<=oh)
        val crop=Bitmap.createBitmap(b,z[0],z[1],z[2],z[3])
        val scaled=Bitmap.createScaledBitmap(crop,c.scaledW,c.scaledH,true)
        val canvas=Bitmap.createBitmap(ow,oh,Bitmap.Config.ARGB_8888)
        canvas.eraseColor(Color.BLACK)
        try{
            Canvas(canvas).drawBitmap(scaled,0f,0f,null)
            return rgb(canvas,0,0,ow,oh,ow,oh,true)
        }finally{
            canvas.recycle()
            if(scaled!==crop&&scaled!==b)scaled.recycle()
            if(crop!==b)crop.recycle()
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun readVariants(b:Bitmap,name:String,candidates:List<Candidate>,ow:Int,oh:Int,chars:String,valid:(String)->Boolean,tag:String,regions:MutableList<Region>,diagnostics:MutableList<String>):String?{
        val readings=candidates.mapNotNull{c->
            val a=run(name,digitInput(b,c,ow,oh),oh,ow,"probs").first as Array<Array<FloatArray>>
            UnitDecode.ctc(a[0],chars,.0f)?.let{Reading(it.first,it.second,c)}
        }
        diagnostics.add(tag+": "+(if(readings.isEmpty())"sin texto" else readings.joinToString(" | "){"${it.text} ${(it.score*100).toInt()}%"}))
        val good=readings.filter{it.score>=.8f&&valid(it.text)}
        val groups=good.groupBy{it.text}
        val best=groups.values.maxWithOrNull(compareBy<List<Reading>>{it.size}.thenBy{it.maxOf{r->r.score}})
        val winner=best?.maxByOrNull{it.score}
        // Do not promote conflicting confident guesses. Require agreement from distinct crops.
        val accepted=winner!=null&&best!=null&&best.size>=2&&groups.size==1
        regions.add(Region(tag,winner?.candidate?.box?:candidates[0].box,if(accepted)Color.GREEN else Color.YELLOW))
        return if(accepted)winner?.text else null
    }
    @Suppress("UNCHECKED_CAST")
    private fun units(b:Bitmap,threshold:Float):List<UnitMark>{
        val u=run("units_tiles",rgb(b,0,32,368,489,368,489),489,368,"tile_probs","foot_offsets")
        return UnitDecode.decode((u.first as Array<Array<Array<FloatArray>>>)[0],(u.second as Array<Array<Array<FloatArray>>>)[0],labels,threshold)
    }
    private fun canonicalArena(b:Bitmap):Bitmap{
        // Experimental geometry: match visible checkerboard and river to the reference 368x652 layout.
        // The alternative result is shown separately, not silently merged with the original.
        val out=Bitmap.createBitmap(368,652,Bitmap.Config.ARGB_8888)
        val c=Canvas(out);c.drawColor(Color.BLACK)
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(b,Rect(0,32,368,500),RectF(20f,32f,348f,530f),paint)
        return out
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
            val regions=mutableListOf<Region>()
            val diagnostics=mutableListOf<String>()
            val detected=units(b,threshold)
            val alternate=if(tall){val adjusted=canonicalArena(b);try{units(adjusted,threshold)}finally{adjusted.recycle()}}else emptyList()
            regions.add(Region("Arena",intArrayOf(0,32,368,489),Color.CYAN))
            val hand=(0..3).map{i->
                val box=if(tall)intArrayOf(84+i*69,565,62,63)else intArrayOf(87+i*66,546,61,76)
                regions.add(Region("C${i+1}",box,Color.CYAN));card(b,box)
            }
            val elixirBox=if(tall)intArrayOf(99,624,32,28)else intArrayOf(100,618,32,28)
            val e=digits(b,"elixir_digits",elixirBox,32,32,"0123456789")?.takeIf{(it.toIntOrNull() ?: -1) in 0..10}
            regions.add(Region("Elixir",elixirBox,if(e==null)Color.YELLOW else Color.GREEN))
            val timer=if(tall)listOf(Candidate(intArrayOf(304,24,64,37)),Candidate(intArrayOf(310,35,55,22),60,26),Candidate(intArrayOf(313,37,50,19),60,23),Candidate(intArrayOf(304,28,64,32)))else listOf(Candidate(intArrayOf(304,31,64,37)),Candidate(intArrayOf(309,40,59,25),64,29),Candidate(intArrayOf(311,43,55,20),60,23))
            val t=readVariants(b,"timer_digits",timer,64,40,"0123456789:+",{Regex("\\+?\\d:[0-5]\\d").matches(it)},"Reloj",regions,diagnostics)
            val coords=if(tall)listOf(60 to 110,277 to 110,60 to 398,277 to 398)else listOf(65 to 110,245 to 110,65 to 406,245 to 406)
            val hp=coords.mapIndexed{i,(x,y)->
                val candidates=listOf(
                    Candidate(intArrayOf(x-8,y-7,56,29)),
                    Candidate(intArrayOf(x-3,y-4,44,17),62,24),
                    Candidate(intArrayOf(x-5,y-5,49,20),68,27),
                    Candidate(intArrayOf(x-10,y-10,62,32)))
                readVariants(b,"tower_hp_digits",candidates,80,32,"0123456789",{it.length in 1..4&&(it.toIntOrNull()?:-1) in 0..9999},"T${i+1}",regions,diagnostics)
            }
            return Readout(detected,hand,e,t,hp,android.os.SystemClock.elapsedRealtime()-start,alternate,regions,diagnostics)
        }finally{if(b!==original)b.recycle()}
    }
    override fun close(){sessions.values.forEach{it.close()};sessions.clear()}
}

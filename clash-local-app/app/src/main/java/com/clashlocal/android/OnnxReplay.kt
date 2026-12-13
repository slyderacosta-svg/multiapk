package com.clashlocal.android
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.ColorMatrixColorFilter
import ai.onnxruntime.*
import java.nio.ByteBuffer
import kotlin.math.sqrt

data class Readout(val units:List<UnitMark>,val cards:List<String>,val elixir:String?,val timer:String?,val hp:List<String?>,val ms:Long,val alternate:List<UnitMark>,val regions:List<Region>,val diagnostics:List<String>,val profile:String,val enemyCards:List<String>,val enemyElixir:String?,val original:List<UnitMark>,val kings:List<String?>,val nextCard:String,val towerStates:List<String>,val zoom:List<UnitMark>,val unknownMarkers:List<VisualMarker> = emptyList(),val detailed:Boolean=false,val timings:Map<String,Long> = emptyMap(),val hudAdaptive:Boolean=true)
data class Region(val label:String,val box:IntArray,val color:Int)
class OnnxReplay(private val context:Context):AutoCloseable{
    private val env=OrtEnvironment.getEnvironment()
    private val sessions=mutableMapOf<String,OrtSession>()
    private val labels=context.assets.open("unit_labels.txt").bufferedReader().readLines()
    private fun norm(v:FloatArray)=sqrt(v.sumOf{(it*it).toDouble()})
    private val refs=context.assets.open("card_vectors.tsv").bufferedReader().use{it.readLines()}.map{
        val v=it.split('\t');val vector=v.drop(1).map(String::toFloat).toFloatArray();Triple(v[0],vector,norm(vector))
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
    private fun digitInput(b:Bitmap,c:Candidate,ow:Int,oh:Int,source:Bitmap?=null):ByteArray{
        val z=c.box
        if(c.scaledW==0)return rgb(b,z[0],z[1],z[2],z[3],ow,oh,true)
        require(c.scaledW<=ow&&c.scaledH<=oh)
        val src=source?:b
        val x=(z[0]*src.width.toLong()/368).toInt().coerceIn(0,src.width-1)
        val y=(z[1]*src.height.toLong()/652).toInt().coerceIn(0,src.height-1)
        val right=((z[0]+z[2])*src.width.toLong()/368).toInt().coerceIn(x+1,src.width)
        val bottom=((z[1]+z[3])*src.height.toLong()/652).toInt().coerceIn(y+1,src.height)
        val crop=Bitmap.createBitmap(src,x,y,right-x,bottom-y)
        val scaled=Bitmap.createScaledBitmap(crop,c.scaledW,c.scaledH,true)
        val canvas=Bitmap.createBitmap(ow,oh,Bitmap.Config.ARGB_8888)
        canvas.eraseColor(Color.BLACK)
        try{
            Canvas(canvas).drawBitmap(scaled,0f,0f,null)
            return rgb(canvas,0,0,ow,oh,ow,oh,true)
        }finally{
            canvas.recycle()
            if(scaled!==crop&&scaled!==src)scaled.recycle()
            if(crop!==src)crop.recycle()
        }
    }
    @Suppress("UNCHECKED_CAST")
    private fun readVariants(b:Bitmap,name:String,candidates:List<Candidate>,ow:Int,oh:Int,chars:String,valid:(String)->Boolean,tag:String,regions:MutableList<Region>,diagnostics:MutableList<String>,source:Bitmap?=null,adaptive:Boolean=false):String?{
        val readings=mutableListOf<Reading>()
        var checked=0
        for(c in candidates){
            checked++
            val a=run(name,digitInput(b,c,ow,oh,source),oh,ow,"probs").first as Array<Array<FloatArray>>
            UnitDecode.ctc(a[0],chars,.0f)?.let{readings.add(Reading(it.first,it.second,c))}
            if(adaptive&&HudPolicy.earlyAgreement(readings.filter{valid(it.text)}.map{it.text to it.score},name=="tower_hp_digits")!=null)break
        }
        if(adaptive&&checked<candidates.size)diagnostics.add(tag+" · recortes ejecutados: $checked/${candidates.size}")
        diagnostics.add(tag+": "+(if(readings.isEmpty())"sin texto" else readings.joinToString(" | "){"${it.text} ${(it.score*100).toInt()}%"}))
        val usable=readings.mapNotNull{r->
            if(valid(r.text))r.text to r.score
            else if(name=="timer_digits")UnitDecode.normalizeClock(r.text)?.takeIf(valid)?.let{it to r.score*.97f}
            else null
        }
        val choice=UnitDecode.selectReading(usable,name=="tower_hp_digits") ?: if(name=="timer_digits"){
            val best=usable.maxByOrNull{it.second}
            val conflict=usable.any{it.first!=best?.first&&it.second>=.75f}
            if(best!=null&&best.second>=.87f&&!conflict)best.first else null
        }else null
        val winner=readings.filter{choice!=null&&(it.text==choice||(name=="timer_digits"&&UnitDecode.normalizeClock(it.text)==choice))}.maxByOrNull{it.score}
        val accepted=winner!=null
        regions.add(Region(tag,winner?.candidate?.box?:candidates[0].box,if(accepted)Color.GREEN else Color.YELLOW))
        return choice
    }
    @Suppress("UNCHECKED_CAST")
    private fun units(b:Bitmap,threshold:Float):List<UnitMark>{
        val u=run("units_tiles",rgb(b,0,32,368,489,368,489),489,368,"tile_probs","foot_offsets")
        return UnitDecode.decode((u.first as Array<Array<Array<FloatArray>>>)[0],(u.second as Array<Array<Array<FloatArray>>>)[0],labels,threshold)
    }
    private fun pinkBar(b:Bitmap,y0:Int,y1:Int):Boolean{
        var count=0
        for(y in y0 until y1)for(x in 24..180){
            val c=b.getPixel(x,y)
            if(Color.red(c)>135&&Color.blue(c)>125&&Color.green(c)<145&&Color.red(c)-Color.green(c)>50)count++
        }
        return count>45
    }
    private fun replayLayout(b:Bitmap):Boolean{
        // Replay HUD has an elixir bar along the top as well as the bottom.
        // Require the top red header as independent evidence; manual override is available.
        var red=0
        for(y in 4..19)for(x in 30..335 step 3){
            val c=b.getPixel(x,y)
            if(Color.red(c)>Color.green(c)+35&&Color.red(c)>Color.blue(c)+25)red++
        }
        return red>300&&pinkBar(b,19,49)
    }
    private fun canonicalArena(b:Bitmap,replay:Boolean,contrast:Boolean):Bitmap{
        val out=Bitmap.createBitmap(368,652,Bitmap.Config.ARGB_8888)
        val c=Canvas(out);c.drawColor(Color.BLACK)
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        if(contrast)paint.colorFilter=ColorMatrixColorFilter(floatArrayOf(
            1.08f,0f,0f,0f,-8f,0f,1.08f,0f,0f,-8f,0f,0f,1.08f,0f,-8f,0f,0f,0f,1f,0f))
        // Replay samples place the river about 76 normalized pixels lower.
        // Align the same battlefield before both inferences; no map-space shift between passes.
        val shift=if(replay)76 else 0
        c.drawBitmap(b,Rect(0,32+shift,368,521+shift),Rect(0,32,368,521),paint)
        return out
    }
    private fun tightDigits(x:Int,y:Int,w:Int,h:Int,ow:Int,oh:Int):List<Candidate>{
        fun box(l:Int,t:Int,r:Int,bt:Int):IntArray{
            val xx=l.coerceIn(0,367);val yy=t.coerceIn(0,651)
            return intArrayOf(xx,yy,r.coerceIn(xx+1,368)-xx,bt.coerceIn(yy+1,652)-yy)
        }
        return listOf(Candidate(box(x,y,x+w,y+h),ow-4,oh-6),
            Candidate(box(x-3,y-2,x+w+3,y+h+2),ow-2,oh-3),
            Candidate(box(x-5,y-4,x+w+5,y+h+4),ow-4,oh-2))
    }
    private fun replayElixir(b:Bitmap,y:Int,tag:String,regions:MutableList<Region>,diagnostics:MutableList<String>):String?{
        return readVariants(b,"elixir_digits",tightDigits(7,y,22,21,32,32),32,32,"0123456789",{(it.toIntOrNull()?:-1) in 0..10},tag,regions,diagnostics)
    }
    // A tower with no readable health is not necessarily destroyed.
    private fun barPresent(b:Bitmap,box:IntArray,enemy:Boolean):Boolean{
        val (x,y,w,h)=box
        var longest=0
        for(yy in y until y+h){
            var run=0
            for(xx in x until x+w){
                val c=b.getPixel(xx,yy);val r=Color.red(c);val g=Color.green(c);val bl=Color.blue(c)
                val ok=if(enemy)r>150&&r>g+45&&r>bl+35 else bl>155&&bl>r+45&&g>85
                run=if(ok)run+1 else 0;longest=maxOf(longest,run)
            }
        }
        return longest>=9
    }
    private fun rubbleLike(b:Bitmap,x:Int,y:Int):Boolean{
        // Conservative visual candidate: a broad pale/neutral patch without a saturated tower bar.
        val l=(x-25).coerceAtLeast(0);val r=(x+25).coerceAtMost(367)
        val t=(y+14).coerceAtLeast(0);val bt=(y+55).coerceAtMost(651)
        var pale=0;var warm=0;var n=0
        for(yy in t..bt)for(xx in l..r){
            val c=b.getPixel(xx,yy);val rr=Color.red(c);val g=Color.green(c);val bl=Color.blue(c)
            val high=maxOf(rr,g,bl);val low=minOf(rr,g,bl)
            if(low>=115&&high-low<42)pale++
            if(rr>g+16&&g>bl+12&&rr>125)warm++
            n++
        }
        return pale>n*.36&&warm>n*.06
    }
    private fun zoomArena(b:Bitmap,replay:Boolean):Bitmap{
        val out=Bitmap.createBitmap(368,652,Bitmap.Config.ARGB_8888)
        val c=Canvas(out);c.drawColor(Color.BLACK)
        val dy=if(replay)76 else 0
        c.drawBitmap(b,Rect(0,66+dy,368,486+dy),Rect(0,32,368,521),Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }
    @Suppress("UNCHECKED_CAST")
    private fun card(b:Bitmap,box:IntArray,diagnostics:MutableList<String>?=null,tag:String="Carta"):String{
        fun rank(bytes:ByteArray):List<Pair<String,Double>>{
            val a=(run("card_embedder",bytes,72,56,"embeddings").first as Array<FloatArray>)[0]
            val na=norm(a);if(na<=0)return emptyList()
            return refs.map{(n,v,nv)->n to (a.indices.sumOf{(a[it]*v[it]).toDouble()}/(na*nv))}.filter{it.second.isFinite()}.sortedByDescending{it.second}
        }
        val direct=rgb(b,box[0],box[1],box[2],box[3],56,72)
        val scored=rank(direct)
        val best=scored.firstOrNull()?:return "?"
        // Existing confident readings retain their original path.
        if(best.second>=.82)return "${best.first} (${(best.second*100).toInt()}% similitud)"
        val enhanced=direct.copyOf()
        for(i in enhanced.indices){
            val v=enhanced[i].toInt() and 255
            enhanced[i]=((v-128)*1.22+128).toInt().coerceIn(0,255).toByte()
        }
        val second=rank(enhanced).firstOrNull()
        if(second!=null&&second.first==best.first&&maxOf(best.second,second.second)>=.75)
            return "${best.first} (${(maxOf(best.second,second.second)*100).toInt()}% similitud)"
        if(best.second>=.75)return "${best.first} (${(best.second*100).toInt()}% similitud)"
        val inset=intArrayOf(box[0]+3,box[1]+4,box[2]-6,box[3]-8)
        val third=rank(rgb(b,inset[0],inset[1],inset[2],inset[3],56,72)).firstOrNull()
        diagnostics?.add(tag+" · candidatos: "+scored.take(3).joinToString(" | "){"${it.first} ${(it.second*100).toInt()}%"}+" · recorte: "+(third?.let{"${it.first} ${(it.second*100).toInt()}%"}?:"?"))
        if(third!=null&&third.second>=.80&&third.first==best.first)return "${third.first} (${(third.second*100).toInt()}% similitud)"
        return "?"
    }
    @Suppress("UNCHECKED_CAST")
    fun analyze(original:Bitmap,threshold:Float,tall:Boolean,mode:Int=0,detailed:Boolean=false,adaptiveHud:Boolean=true):Readout{
        val start=android.os.SystemClock.elapsedRealtime()
        val b=Bitmap.createScaledBitmap(original,368,652,true)
        try{
            val regions=mutableListOf<Region>()
            val diagnostics=mutableListOf<String>()
            val replay=when(mode){1->false;2->true;else->replayLayout(b)}
            val normal=canonicalArena(b,replay,false)
            val raw=try{units(normal,threshold)}finally{normal.recycle()}
            val alternate=if(detailed){val adjusted=canonicalArena(b,replay,true);try{units(adjusted,threshold)}finally{adjusted.recycle()}}else emptyList()
            val detected=if(detailed)UnitDecode.combine(raw,alternate,threshold)else raw
            val zoom=if(detailed){val zoomed=zoomArena(b,replay);try{units(zoomed,threshold)}finally{zoomed.recycle()}}else emptyList()
            val unitsEnd=android.os.SystemClock.elapsedRealtime()
            val markers=MarkerScan.scan(b,replay,tall)
            val markersEnd=android.os.SystemClock.elapsedRealtime()
            regions.add(Region("Arena",intArrayOf(0,if(replay)108 else 32,368,489),Color.CYAN))
            val hand=(0..3).map{i->
                val box=if(replay)intArrayOf(49+i*49,585,45,48)else if(tall)intArrayOf(84+i*69,565,62,63)else intArrayOf(87+i*66,546,61,76)
                regions.add(Region("C${i+1}",box,Color.CYAN));card(b,box,diagnostics,"C${i+1}")
            }
            val nextBox=if(replay)intArrayOf(7,607,36,35)else if(tall)intArrayOf(19,617,30,32)else intArrayOf(27,610,28,35)
            regions.add(Region("Sig.",nextBox,Color.CYAN))
            val next=card(b,nextBox,diagnostics,"Siguiente")
            val cardsEnd=android.os.SystemClock.elapsedRealtime()
            val enemyCards=if(replay)(0..3).map{i->
                val box=intArrayOf(49+i*49,43,45,48)
                regions.add(Region("E${i+1}",box,Color.MAGENTA));card(b,box)
            }else emptyList()
            val elixirBox=if(tall)intArrayOf(99,624,32,28)else intArrayOf(100,618,32,28)
            val e=if(replay)replayElixir(b,628,"Elixir propio",regions,diagnostics)else digits(b,"elixir_digits",elixirBox,32,32,"0123456789")?.takeIf{(it.toIntOrNull() ?: -1) in 0..10}
            if(!replay)regions.add(Region("Elixir",elixirBox,if(e==null)Color.YELLOW else Color.GREEN))
            val enemyElixir=if(replay)replayElixir(b,25,"Elixir rival",regions,diagnostics)else null
            val timer=if(replay)tightDigits(307,101,58,22,64,40)else if(tall)listOf(Candidate(intArrayOf(304,24,64,37)),Candidate(intArrayOf(310,35,55,22),60,26),Candidate(intArrayOf(313,37,50,19),60,23),Candidate(intArrayOf(304,28,64,32)))else listOf(Candidate(intArrayOf(304,31,64,37)),Candidate(intArrayOf(309,40,59,25),64,29),Candidate(intArrayOf(311,43,55,20),60,23))
            val t=readVariants(b,"timer_digits",timer,64,40,"0123456789:+",{Regex("\\+?\\d:[0-5]\\d").matches(it)},"Reloj",regions,diagnostics,adaptive=adaptiveHud&&!detailed)
            val coords=if(replay)listOf(60 to 184,277 to 184,60 to 474,277 to 474)else if(tall)listOf(60 to 110,277 to 110,60 to 398,277 to 398)else listOf(65 to 110,245 to 110,65 to 406,245 to 406)
            val towerStates=mutableListOf<String>()
            val hp=coords.mapIndexed{i,(x,y)->
                val candidates=listOf(Candidate(intArrayOf(x-8,y-7,56,29)),Candidate(intArrayOf(x-3,y-4,44,17),62,24),Candidate(intArrayOf(x-5,y-5,49,20),68,27),Candidate(intArrayOf(x-10,y-10,62,32)))
                val ordered=if(adaptiveHud&&!detailed)listOf(candidates[3],candidates[1],candidates[0],candidates[2])else candidates
                var value=readVariants(b,"tower_hp_digits",ordered+ tightDigits(x-1,y-3,46,15,80,32),80,32,"0123456789",{it.length in 1..4&&(it.toIntOrNull()?:-1) in 1..9999},"T${i+1}",regions,diagnostics,adaptive=adaptiveHud&&!detailed)
                val bar=barPresent(b,intArrayOf(x-10,y-10,62,32),i<2)
                if(value==null&&bar){
                    val highRes=tightDigits(x,y-2,42,14,80,32)+tightDigits(x-2,y-6,48,20,80,32)
                    val recovered=readVariants(b,"tower_hp_digits",highRes,80,32,"0123456789",{it.length in 1..4&&(it.toIntOrNull()?:-1) in 1..9999},"T${i+1} original",regions,diagnostics,original)
                    if(recovered!=null)value=recovered
                }
                val state=when{value!=null->"En pie";bar->"En pie · vida ?";rubbleLike(b,x+16,y)->"Posible destruida";else->"Desconocida"}
                towerStates.add(state)
                value
            }
            val kings=listOf(if(replay) 142 to 143 else 160 to 43,if(replay) 160 to 535 else 160 to 474).mapIndexed{i,(x,y)->
                val boxes=tightDigits(x-10,y-5,54,20,80,32)+tightDigits(x-14,y-12,65,22,80,32)+tightDigits(x-8,y+4,50,19,80,32)
                val bar=boxes.any{barPresent(b,it.box,i==0)}
                if(!bar){regions.add(Region(if(i==0)"Rey rival" else "Rey propio",boxes[2].box,Color.YELLOW));null}
                else readVariants(b,"tower_hp_digits",boxes,80,32,"0123456789",{it.length in 3..4&&(it.toIntOrNull()?:-1) in 1..9999},if(i==0)"Rey rival" else "Rey propio",regions,diagnostics)
            }
            val end=android.os.SystemClock.elapsedRealtime()
            val timings=linkedMapOf("arena" to unitsEnd-start,"marker_scan" to markersEnd-unitsEnd,"own_cards" to cardsEnd-markersEnd,"remaining_hud" to end-cardsEnd)
            return Readout(detected,hand,e,t,hp,end-start,alternate,regions,diagnostics,if(replay)"Repetición" else "Partida normal",enemyCards,enemyElixir,raw,kings,next,towerStates,zoom,markers,detailed,timings,adaptiveHud&&!detailed)
        }finally{if(b!==original)b.recycle()}
    }
    override fun close(){sessions.values.forEach{it.close()};sessions.clear()}
}

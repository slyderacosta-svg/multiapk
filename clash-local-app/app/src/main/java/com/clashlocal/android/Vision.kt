package com.clashlocal.android
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import org.pytorch.IValue
import org.pytorch.LiteModuleLoader
import org.pytorch.Module
import org.pytorch.Tensor

data class Seen(val slot:Int,val card:Card,val confidence:Double)
class Vision(private val context:Context) {
    private var model:Module?=null
    private val keys=mutableMapOf<Int,String>()
    private val cards=mutableMapOf<String,Card>()
    var loaded=false;private set
    fun load(){
        val cls=JSONObject(context.assets.open("card_classes.json").bufferedReader().use{it.readText()})
        val iter=cls.keys();while(iter.hasNext()){val k=iter.next();keys[k.toInt()]=cls.getString(k)}
        val raw=JSONArray(context.assets.open("card-data.json").bufferedReader().use{it.readText()})
        for(i in 0 until raw.length()){val o=raw.getJSONObject(i);val k=o.optString("key");if(!o.optBoolean("is_evolved"))Catalog.card(k,o.optInt("elixir"),o.optString("type"))?.let{cards[k]=it}}
        // Copy model to private local file; no Internet or remote inference.
        val f=java.io.File(context.filesDir,"card_classifier.ptl")
        context.assets.open("card_classifier.ptl").use{input->f.outputStream().use{input.copyTo(it)}}
        model=LiteModuleLoader.load(f.absolutePath)
        loaded=true
    }
    fun close(){model?.destroy();model=null;loaded=false}
    fun hand(b:Bitmap):List<Seen>{
        val m=model?:return emptyList()
        val result=mutableListOf<Seen>()
        for((slot,x) in listOf(248,452,654,858).withIndex()){
            val left=(x*b.width/1080.0).toInt();val top=(2025*b.height/2340.0).toInt()
            val w=(177*b.width/1080.0).toInt();val h=(215*b.height/2340.0).toInt()
            if(left+w>b.width||top+h>b.height||w<1||h<1)continue
            val crop=Bitmap.createBitmap(b,left,top,w,h)
            val scaled=Bitmap.createScaledBitmap(crop,224,224,true);if(scaled!==crop)crop.recycle()
            val n=224*224;val px=IntArray(n);scaled.getPixels(px,0,224,0,0,224,224);scaled.recycle()
            val a=FloatArray(n*3);var sum=0f
            for(i in px.indices){val p=px[i];a[i]=Color.red(p)/255f;a[i+n]=Color.green(p)/255f;a[i+2*n]=Color.blue(p)/255f;sum+=a[i]+a[i+n]+a[i+2*n]}
            val mean=sum/(3*n);if(mean<.18f)continue
            val scale=.45f/mean;for(i in a.indices)a[i]=(a[i]*scale).coerceIn(0f,1f)
            val probs=m.forward(IValue.from(Tensor.fromBlob(a,longArrayOf(1,3,224,224)))).toTensor().dataAsFloatArray
            val order=probs.indices.sortedByDescending{probs[it]};if(order.size<2)continue
            val best=order[0];val p=probs[best].toDouble()
            if(p<.75||p-probs[order[1]]<.20)continue
            val card=cards[keys[best]]?:continue
            result.add(Seen(slot,card,p))
        }
        return result
    }
    fun elixir(b:Bitmap,x0:Float,x1:Float,y:Float):Int?{
        if(x0<0||x1>1||x0>=x1||y<.85f||y>.99f)return null
        val cells=(0..9).map{i->
            var hit=0;var total=0
            for(dx in -3..3)for(dy in -2..2){
                val x=((x0+(x1-x0)*(i+.5f)/10)*b.width+dx*b.width*.002f).toInt().coerceIn(0,b.width-1)
                val yy=(y*b.height+dy*b.height*.0015f).toInt().coerceIn(0,b.height-1)
                val p=b.getPixel(x,yy);val r=Color.red(p);val g=Color.green(p);val bl=Color.blue(p)
                if(r>130&&bl>100&&r>g*1.28&&bl>g*1.15)hit++
                total++
            };hit.toDouble()/total
        }
        return Elixir.count(cells)
    }
}

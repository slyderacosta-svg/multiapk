package com.clashlocal.android
import java.io.*
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONObject
object SuiteArchive{
    const val MAX_IMAGE=25L*1024*1024
    private const val MAX_TOTAL=256L*1024*1024
    private const val MAX_METADATA=4L*1024*1024
    data class Capture(val file:File,val sha:String,val reference:JSONObject)
    data class Restored(val captures:List<Capture>,val baseline:ByteArray?)
    fun copyLimited(input:InputStream,out:OutputStream,limit:Long):Long{
        val buf=ByteArray(65536);var nTotal=0L
        while(true){val n=input.read(buf);if(n<0)break;if(n==0)continue;nTotal+=n;require(nTotal<=limit){"Archivo excede el límite permitido"};out.write(buf,0,n)}
        return nTotal
    }
    fun readLimited(input:InputStream,limit:Long):ByteArray=ByteArrayOutputStream().use{out->copyLimited(input,out,limit);out.toByteArray()}
    private fun digest(f:File):String{
        val md=MessageDigest.getInstance("SHA-256")
        f.inputStream().use{input->val buf=ByteArray(65536);while(true){val n=input.read(buf);if(n<0)break;if(n>0)md.update(buf,0,n)}}
        return md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    fun restore(input:InputStream,stage:File):Restored{
        var manifest:JSONObject?=null;var baseline:ByteArray?=null;var total=0L
        val files=linkedMapOf<String,File>();val seen=mutableSetOf<String>()
        ZipInputStream(input).use{zip->
            while(true){
                val entry=zip.nextEntry?:break;val name=entry.name
                require(!entry.isDirectory&&seen.add(name)&&seen.size<=62){"Entrada duplicada o inválida"}
                when{
                    name=="manifest.json"->{val bytes=readLimited(zip,MAX_METADATA);total+=bytes.size;manifest=JSONObject(String(bytes,Charsets.UTF_8))}
                    name=="baseline.json"->{val bytes=readLimited(zip,MAX_METADATA);total+=bytes.size;val obj=JSONObject(String(bytes,Charsets.UTF_8));require(obj.optInt("schema_version")==1&&obj.has("samples"));baseline=bytes}
                    Regex("capture_[1-9][0-9]?\\.img").matches(name)->{
                        val file=File(stage,name);val limit=minOf(MAX_IMAGE,MAX_TOTAL-total)
                        require(limit>0)
                        total+=file.outputStream().use{copyLimited(zip,it,limit)}
                        files[name]=file
                    }
                    else->error("Entrada no autorizada: $name")
                }
                require(total<=MAX_TOTAL);zip.closeEntry()
            }
        }
        val m=requireNotNull(manifest){"Falta manifiesto"};require(m.optInt("format")==1)
        val arr=m.getJSONArray("captures");require(arr.length() in 1..60&&arr.length()==files.size)
        val used=mutableSetOf<String>()
        val captures=(0 until arr.length()).map{i->
            val obj=arr.getJSONObject(i);val name=obj.getString("name");require(used.add(name))
            val file=requireNotNull(files[name]);val sha=obj.getString("sha256")
            require(sha.matches(Regex("[a-f0-9]{64}"))&&digest(file)==sha){"Huella SHA-256 incorrecta"}
            Capture(file,sha,obj.optJSONObject("reference")?:JSONObject())
        }
        return Restored(captures,baseline)
    }
}

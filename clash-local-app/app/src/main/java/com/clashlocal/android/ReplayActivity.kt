package com.clashlocal.android
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.graphics.*
import android.widget.*
import android.view.View
import android.view.ViewGroup
import java.util.concurrent.Executors
import org.json.JSONObject
import org.json.JSONArray
import java.security.MessageDigest
import android.util.AtomicFile
import java.io.File

class ReplayActivity:Activity(){
    private val worker=Executors.newSingleThreadExecutor()
    private var model:OnnxReplay?=null
    private var current:Bitmap?=null
    private var busy=false
    private lateinit var status:TextView
    private lateinit var preview:ImageView
    private lateinit var diagnostics:TextView
    private lateinit var alternateToggle:CheckBox
    private var last:Readout?=null
    private lateinit var arena:Grid
    private lateinit var threshold:SeekBar
    private lateinit var tall:CheckBox
    private lateinit var layoutMode:Spinner
    private lateinit var batchInfo:TextView
    private var queue:List<android.net.Uri> = emptyList()
    private var queueIndex=0
    private var currentHash:String?=null
    private val annotations by lazy{getSharedPreferences("manual_references",MODE_PRIVATE)}
    private lateinit var detailedMode:CheckBox
    private lateinit var auditMode:CheckBox
    private val baselineFile by lazy{AtomicFile(File(filesDir,"comparison_baseline.json"))}
    private val historyDir by lazy{File(filesDir,"report_history").apply{mkdirs()}}
    @Volatile private var closing=false
    private val reportFile by lazy{AtomicFile(File(filesDir,"last_batch.json"))}
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(true)
        window.statusBarColor=0xff111a2b.toInt()
        window.navigationBarColor=0xff111a2b.toInt()
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,30,24,30);setBackgroundColor(0xff111a2b.toInt())}
        val sc=ScrollView(this);sc.addView(root);setContentView(sc)
        sc.setOnApplyWindowInsetsListener{v,insets->val i=insets.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(i.left,i.top,i.right,i.bottom);insets}
        sc.requestApplyInsets()
        fun text(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.WHITE);setPadding(0,10,0,10);root.addView(this)}
        fun button(s:String,act:()->Unit){root.addView(Button(this).apply{text=s;setOnClickListener{act()}})}
        text("CLASH LOCAL 0.5.0",28f);text("Laboratorio visual · 100 % local")
        text("Importa una captura original de una partida o repetición. Esta versión no controla el juego.")
        tall=CheckBox(this).apply{text="Pantalla alta (detección por formato; editable)";isChecked=true;setTextColor(Color.WHITE);root.addView(this)}
        text("Tipo de captura")
        layoutMode=Spinner(this).apply{
            adapter=ArrayAdapter(this@ReplayActivity,android.R.layout.simple_spinner_dropdown_item,listOf("Automático","Partida normal","Repetición"))
            root.addView(this)
        }
        detailedMode=CheckBox(this).apply{text="Diagnóstico extendido (contraste y zoom)";setTextColor(Color.WHITE);isChecked=false;root.addView(this)}
        auditMode=CheckBox(this).apply{text="Auditoría A/B: comparar HUD adaptativo con exhaustivo";setTextColor(Color.WHITE);isChecked=true;root.addView(this)}
        val caption=text("Confianza mínima: 40%")
        threshold=SeekBar(this).apply{max=80;progress=30;root.addView(this);setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
            override fun onProgressChanged(s:SeekBar?,p:Int,from:Boolean){caption.text="Confianza mínima: ${p+10}%"}
            override fun onStartTrackingTouch(s:SeekBar?){}
            override fun onStopTrackingTouch(s:SeekBar?){}
        })}
        button("Seleccionar capturas"){if(!busy)startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),101)}
        button("Analizar / volver a analizar"){current?.let{analyze(it)}?:run{status.text="Selecciona una imagen primero"}}
        batchInfo=text("Conjunto de prueba vacío")
        val nav=LinearLayout(this)
        fun navButton(label:String,delta:Int){nav.addView(Button(this).apply{text=label;setOnClickListener{if(!busy&&queue.isNotEmpty()){queueIndex=(queueIndex+delta).coerceIn(0,queue.lastIndex);loadSelected()}}},LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f))}
        navButton("Anterior",-1);navButton("Siguiente",1);root.addView(nav)
        button("Reabrir conjunto guardado"){if(!busy){queue=emptyList();restoreQueue();queueIndex=0;if(queue.isNotEmpty())loadSelected() else batchInfo.text="No hay conjunto guardado"}}
        button("Anotar referencia de esta captura"){annotateCurrent()}
        button("Revisar cartas con recortes"){reviewCards()}
        button("Etiquetar tropas sobre captura"){reviewUnits()}
        button("Analizar conjunto completo"){startBatch()}
        button("Importar informe anterior para comparar"){if(!busy)startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json").addCategory(Intent.CATEGORY_OPENABLE),103)}
        button("Exportar respaldo de pruebas ZIP"){if(!busy)requestBackup()}
        button("Importar respaldo de pruebas ZIP"){if(!busy)startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE),105)}
        button("Exportar resultados JSON"){if(!busy)exportBatch()}
        button("Copiar resultados"){if(!busy)copyBatch()}
        status=text("Sin análisis todavía")
        preview=ImageView(this).apply{adjustViewBounds=true;maxHeight=620;scaleType=ImageView.ScaleType.FIT_CENTER;root.addView(this)}
        diagnostics=text("Marcadores de tropas aproximados. Recortes: verde = lectura aceptada; amarillo = no confirmada; cian = región de modelo.")
        alternateToggle=CheckBox(this).apply{text="Ver mapa de variante sin combinar";setTextColor(Color.WHITE);root.addView(this);setOnCheckedChangeListener{_,_->showMap()}}
        text("Mapa de detecciones (18 × 32 casillas) · azul aliado / rojo enemigo")
        arena=Grid(this);root.addView(arena,LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,720))
        restoreQueue();if(queue.isNotEmpty())batchInfo.text="Conjunto guardado: ${queue.size} capturas. Pulsa Reabrir."
    }
    @Deprecated("Activity result")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode in 103..105){
            if(resultCode==RESULT_OK&&!busy)data?.data?.let{uri->when(requestCode){103->importBaseline(uri);104->exportBackup(uri);105->importBackup(uri);else->Unit}}
            return
        }
        if(requestCode==102){
            if(resultCode==RESULT_OK){
                val dest=data?.data?:return
                try{
                    val bytes=reportFile.readFully()
                    contentResolver.openOutputStream(dest,"wt")?.use{it.write(bytes)}
                        ?:throw java.io.IOException("No se pudo abrir el archivo")
                    batchInfo.text="Informe JSON exportado"
                }catch(e:Exception){batchInfo.text="Error al exportar: ${e.message}"}
            }
            return
        }
        if(requestCode!=101||resultCode!=RESULT_OK||busy)return
        val items=data?.clipData
        queue=if(items!=null)(0 until items.itemCount).map{items.getItemAt(it).uri}.distinct().take(60)else listOfNotNull(data?.data)
        if(queue.isEmpty())return
        queueIndex=0
        saveSuite(queue)
    }
    private fun saveSuite(uris:List<android.net.Uri>){
        busy=true;batchInfo.text="Guardando copias privadas de las capturas…"
        worker.execute{
            val stage=File(filesDir,"suite_"+System.currentTimeMillis())
            val kept=mutableListOf<android.net.Uri>()
            try{
                require(stage.mkdirs())
                for((i,uri) in uris.withIndex()){
                    val dest=File(stage,"capture_${i+1}.img")
                    contentResolver.openInputStream(uri)?.use{input->
                        dest.outputStream().use{out->
                            val buf=ByteArray(65536);var total=0L
                            while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=25L*1024*1024){"Captura demasiado grande"};out.write(buf,0,n)}
                        }
                    }?:throw java.io.IOException("No se pudo abrir captura ${i+1}")
                    kept.add(android.net.Uri.fromFile(dest))
                }
                val prefs=getPreferences(0)
                val old=prefs.getString("suite_folder",null)
                check(prefs.edit().putString("suite",kept.joinToString("\n")).putString("suite_folder",stage.name).commit())
                if(old!=null&&old.startsWith("suite_")&&old!=stage.name)File(filesDir,old).deleteRecursively()
                runOnUiThread{if(!isDestroyed){queue=kept;queueIndex=0;busy=false;loadSelected()}}
            }catch(e:Exception){
                stage.deleteRecursively()
                runOnUiThread{if(!isDestroyed){busy=false;queue=emptyList();restoreQueue();batchInfo.text="No se guardó el nuevo conjunto: ${e.message}"}}
            }
        }
    }
    private fun loadSelected(){
        val uri=queue.getOrNull(queueIndex)?:return
        batchInfo.text="Captura ${queueIndex+1} / ${queue.size}"
        try{
            val b=ImageDecoder.decodeBitmap(if(uri.scheme=="file")ImageDecoder.createSource(File(requireNotNull(uri.path)))else ImageDecoder.createSource(contentResolver,uri)){decoder,info,_->
                decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                val max=maxOf(info.size.width,info.size.height)
                if(max>2400){val f=2400.0/max;decoder.setTargetSize((info.size.width*f).toInt().coerceAtLeast(1),(info.size.height*f).toInt().coerceAtLeast(1))}
            }
            if(b.height<=b.width){b.recycle();status.text="Selecciona una captura vertical";return}
            preview.setImageDrawable(null);current?.recycle();current=b;last=null;currentHash=null;tall.isChecked=b.height.toFloat()/b.width>=1.95f;preview.setImageBitmap(b);arena.marks=emptyList();arena.invalidate();analyze(b)
        }catch(e:Exception){status.text="No se pudo abrir la imagen: ${e.message}"}
    }
    private fun analyze(b:Bitmap){
        if(busy)return;busy=true;status.text="Analizando modelos locales…"
        val cut=(threshold.progress+10)/100f;val isTall=tall.isChecked;val mode=layoutMode.selectedItemPosition;val detailed=detailedMode.isChecked
        val uri=queue.getOrNull(queueIndex)
        worker.execute{
            try{
                val hash=uri?.let{digest(it)}
                val m=model?:OnnxReplay(this).also{model=it}
                val r=m.analyze(b,cut,isTall,mode,detailed)
                runOnUiThread{if(!isDestroyed){
                    busy=false;last=r;currentHash=hash;showMap();showRegions(b,r)
                    diagnostics.text="Lecturas candidatas (no confirmadas automáticamente):\n"+r.diagnostics.joinToString("\n")+"\nArena original: "+r.original.size+" | Variante: "+r.alternate.size+" | Combinada: "+r.units.size+" | Zoom independiente: "+r.zoom.size+"\n"+r.zoom.joinToString("\n"){u->"ZOOM · ${if(u.enemy) "ENEMIGO" else "ALIADO"} · ${u.name} · ${(u.confidence*100).toInt()}%"}+"\n"+r.alternate.joinToString("\n"){u->"${if(u.enemy) "ENEMIGO" else "ALIADO"} · ${u.name} · ${(u.confidence*100).toInt()}% (${u.col.toInt()},${u.row.toInt()})"}
                    status.text=buildString{
                        append("Perfil: ${r.profile} · ${if(r.detailed)"Extendido" else "Rápido"}\nMarcadores visuales candidatos: ${r.unknownMarkers.size}\n")
                        append("Tiempo: ${r.ms} ms · Aliados: ${r.units.count{!it.enemy}} · Enemigos: ${r.units.count{it.enemy}}\n")
                        append("Elixir: ${r.elixir?:"?"} · Reloj: ${r.timer?:"?"}\n")
                        append("Torres (enemigas / propias): ${r.hp.joinToString(" / "){it?:"?"}}\n")
                        append("Mano: ${r.cards.joinToString(" | ")}\nSiguiente: ${r.nextCard}\n")
                        append("Reyes (rival / propio): ${r.kings.joinToString(" / "){it?:"?"}}\n")
                        append("Estado laterales: ${r.towerStates.joinToString(" / ")}\n")
                        if(r.enemyCards.isNotEmpty())append("Elixir rival: ${r.enemyElixir?:"?"}\nMano rival: ${r.enemyCards.joinToString(" | ")}\n")
                        for(u in r.units)append("${if(u.enemy)"ENEMIGO" else "ALIADO"} · ${u.name} · ${(u.confidence*100).toInt()}% · (${u.col.toInt()},${u.row.toInt()})\n")
                        if(r.units.isEmpty())append("Sin unidades por encima del umbral; no significa arena vacía.")
                    }
                }}
            }catch(t:Throwable){runOnUiThread{if(!isDestroyed){busy=false;status.text="Error de modelo: ${t.message}";arena.marks=emptyList();arena.invalidate()}}}
        }
    }
    private fun reference(hash:String):JSONObject=try{JSONObject(annotations.getString(hash,"{}")?:"{}")}catch(_:Exception){JSONObject()}
    private fun annotateCurrent(){
        val hash=currentHash
        val r=last
        if(busy||hash==null||r==null){status.text="Primero analiza la captura individual";return}
        val saved=reference(hash)
        val labels=listOf("Carta 1","Carta 2","Carta 3","Carta 4","Siguiente carta","Reloj (m:ss)","Elixir","Torre rival izquierda","Torre rival derecha","Torre propia izquierda","Torre propia derecha","Rey rival","Rey propio","Notas: tropas o errores")
        val keys=listOf("card_1","card_2","card_3","card_4","next_card","clock","elixir","enemy_left","enemy_right","ally_left","ally_right","enemy_king","ally_king","notes")
        val hints=r.cards+listOf(r.nextCard,r.timer?:"?",r.elixir?:"?")+r.hp.map{it?:"?"}+r.kings.map{it?:"?"}+listOf("Anota solo lo que puedas verificar. Usa 0 para torre destruida confirmada.")
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,8,24,8)}
        val fields=labels.mapIndexed{i,label->
            body.addView(TextView(this).apply{text=label})
            EditText(this).apply{
                hint=hints[i]
                setText(saved.optString(keys[i],""));maxLines=if(i==keys.lastIndex)4 else 1
                filters=arrayOf(android.text.InputFilter.LengthFilter(if(i==keys.lastIndex)1000 else 80))
                body.addView(this)
            }
        }
        val scroll=ScrollView(this).apply{addView(body)}
        android.app.AlertDialog.Builder(this).setTitle("Referencia manual · no modifica predicción")
            .setView(scroll).setNegativeButton("Cancelar",null)
            .setPositiveButton("Guardar"){_,_->
                val obj=reference(hash)
                fields.forEachIndexed{i,f->val value=f.text.toString().trim();if(value.isNotEmpty())obj.put(keys[i],value) else obj.remove(keys[i])}
                annotations.edit().putString(hash,obj.toString()).apply()
                batchInfo.text="Referencia guardada. Se incluirá al analizar el conjunto de nuevo."
            }.show()
    }
    private fun reviewCards(){
        val hash=currentHash;val r=last;val bitmap=current
        if(busy||hash==null||r==null||bitmap==null){status.text="Primero analiza una captura";return}
        val saved=reference(hash)
        val keys=listOf("card_1","card_2","card_3","card_4","next_card")
        val labels=listOf("C1","C2","C3","C4","Sig.")
        val body=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(20,8,20,8)}
        val crops=mutableListOf<Bitmap>()
        val fields=keys.mapIndexed{i,key->
            val region=r.regions.firstOrNull{it.label==labels[i]}
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=android.view.Gravity.CENTER_VERTICAL}
            if(region!=null){
                val z=region.box
                val x=(z[0]*bitmap.width.toLong()/368).toInt().coerceIn(0,bitmap.width-1)
                val y=(z[1]*bitmap.height.toLong()/652).toInt().coerceIn(0,bitmap.height-1)
                val right=((z[0]+z[2])*bitmap.width.toLong()/368).toInt().coerceIn(x+1,bitmap.width)
                val bottom=((z[1]+z[3])*bitmap.height.toLong()/652).toInt().coerceIn(y+1,bitmap.height)
                val crop=Bitmap.createBitmap(bitmap,x,y,right-x,bottom-y)
                crops.add(crop)
                row.addView(ImageView(this).apply{setImageBitmap(crop);scaleType=ImageView.ScaleType.FIT_CENTER;contentDescription="Recorte "+labels[i]},LinearLayout.LayoutParams(150,180))
            }
            val col=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
            col.addView(TextView(this).apply{text=labels[i]+" · "+if(i<4)r.cards[i] else r.nextCard})
            val field=EditText(this).apply{hint="Nombre verificado (dejar vacío si no sabes)";setText(saved.optString(key));maxLines=1;filters=arrayOf(android.text.InputFilter.LengthFilter(80))}
            col.addView(field);row.addView(col,LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));body.addView(row);field
        }
        val scroll=ScrollView(this).apply{addView(body)}
        val dialog=android.app.AlertDialog.Builder(this).setTitle("Referencias de cartas · solo evaluación").setView(scroll)
            .setNegativeButton("Cancelar",null).setPositiveButton("Guardar"){_,_->
                val obj=reference(hash)
                fields.forEachIndexed{i,f->val v=f.text.toString().trim();if(v.isNotEmpty())obj.put(keys[i],v)else obj.remove(keys[i])}
                annotations.edit().putString(hash,obj.toString()).apply()
                batchInfo.text="Referencias visuales guardadas; incluidas en el próximo informe y respaldo."
            }.create()
        dialog.setOnDismissListener{crops.forEach{if(it!==bitmap)it.recycle()}}
        dialog.show()
    }
    private fun reviewUnits(){
        val hash=currentHash;val bitmap=current;val r=last
        if(busy||hash==null||bitmap==null||r==null){status.text="Primero analiza una captura";return}
        val saved=reference(hash)
        UnitReviewDialog.show(this,bitmap,saved){points,complete->
            val obj=reference(hash)
            obj.put("unit_points",points).put("units_complete",complete)
            annotations.edit().putString(hash,obj.toString()).apply()
            batchInfo.text="Etiquetas de tropas guardadas: ${points.length()} · ${if(complete)"revisión completa" else "parcial"}"
        }
    }
    private fun importBaseline(uri:android.net.Uri){
        busy=true
        worker.execute{
            try{
                val bytes=contentResolver.openInputStream(uri)?.use{SuiteArchive.readLimited(it,4L*1024*1024)}?:error("No se pudo abrir informe")
                val obj=JSONObject(String(bytes,Charsets.UTF_8));require(obj.optInt("schema_version")==1&&obj.has("samples"))
                require(obj.getJSONArray("samples").length() in 1..60)
                val out=baselineFile.startWrite()
                try{out.write(bytes);baselineFile.finishWrite(out)}catch(t:Throwable){baselineFile.failWrite(out);throw t}
                runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="Informe base importado: ${obj.optString("app_version")}"}}
            }catch(e:Exception){runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="No se importó: ${e.message}"}}}
        }
    }
    private fun requestBackup(){
        restoreQueue()
        if(queue.isEmpty()){batchInfo.text="No hay capturas para respaldar";return}
        startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"Clash-Local-Conjunto.zip"),104)
    }
    private fun exportBackup(uri:android.net.Uri){
        restoreQueue();val selected=queue.toList()
        if(selected.isEmpty())return
        busy=true;batchInfo.text="Creando respaldo local…"
        worker.execute{
            try{
                val metadata=JSONArray()
                var bytesTotal=0L
                contentResolver.openOutputStream(uri,"wt")?.use{out->
                    java.util.zip.ZipOutputStream(out).use{zip->
                        for((i,src) in selected.withIndex()){
                            val hash=digest(src);val name="capture_${i+1}.img"
                            zip.putNextEntry(java.util.zip.ZipEntry(name))
                            bytesTotal+=contentResolver.openInputStream(src)?.use{SuiteArchive.copyLimited(it,zip,minOf(SuiteArchive.MAX_IMAGE,SuiteArchive.MAX_TOTAL-bytesTotal))}?:error("Captura no disponible")
                            zip.closeEntry()
                            metadata.put(JSONObject().put("name",name).put("sha256",hash).put("reference",reference(hash)))
                        }
                        val manifest=JSONObject().put("format",1).put("captures",metadata)
                        val manifestBytes=manifest.toString().toByteArray(Charsets.UTF_8)
                        require(bytesTotal+manifestBytes.size<=SuiteArchive.MAX_TOTAL)
                        zip.putNextEntry(java.util.zip.ZipEntry("manifest.json"));zip.write(manifestBytes);zip.closeEntry()
                        bytesTotal+=manifestBytes.size
                        if(reportFile.baseFile.exists()){
                            val reportBytes=reportFile.readFully()
                            require(reportBytes.size<=SuiteArchive.MAX_METADATA&&bytesTotal+reportBytes.size<=SuiteArchive.MAX_TOTAL){"Informe demasiado grande para respaldo"}
                            zip.putNextEntry(java.util.zip.ZipEntry("baseline.json"));zip.write(reportBytes);zip.closeEntry()
                        }
                    }
                }?:error("No se pudo escribir respaldo")
                runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="Respaldo exportado: ${selected.size} capturas y referencias. Guárdalo en privado."}}
            }catch(e:Exception){runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="Error al exportar respaldo: ${e.message}"}}}
        }
    }
    private fun importBackup(uri:android.net.Uri){
        busy=true;batchInfo.text="Validando respaldo…"
        worker.execute{
            val stage=File(filesDir,"suite_"+System.currentTimeMillis())
            var committed=false
            try{
                check(stage.mkdirs())
                val restored=contentResolver.openInputStream(uri)?.use{SuiteArchive.restore(it,stage)}?:error("No se pudo abrir respaldo")
                val kept=restored.captures.map{android.net.Uri.fromFile(it.file)}
                // Decode header before changing the saved queue.
                for(u in kept){
                    val image=readBatchBitmap(u)
                    try{require(image.height>image.width){"Captura no vertical"}}finally{image.recycle()}
                }
                val prefs=getPreferences(0);val old=prefs.getString("suite_folder",null)
                val edit=annotations.edit()
                restored.captures.forEach{edit.putString(it.sha,it.reference.toString())}
                check(edit.commit())
                restored.baseline?.let{bytes->
                    val out=baselineFile.startWrite()
                    try{out.write(bytes);baselineFile.finishWrite(out)}catch(t:Throwable){baselineFile.failWrite(out);throw t}
                }
                check(prefs.edit().putString("suite",kept.joinToString("\n")).putString("suite_folder",stage.name).commit())
                committed=true
                if(old!=null&&old.startsWith("suite_")&&old!=stage.name)File(filesDir,old).deleteRecursively()
                runOnUiThread{if(!isDestroyed){queue=kept;queueIndex=0;busy=false;batchInfo.text="Respaldo recuperado: ${kept.size} capturas";loadSelected()}}
            }catch(e:Exception){
                if(!committed)stage.deleteRecursively()
                runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="No se restauró el respaldo: ${e.message}"}}
            }
        }
    }
    private fun restoreQueue(){
        if(queue.isEmpty())queue=getPreferences(0).getString("suite","").orEmpty().lines().filter{it.isNotBlank()}.map{android.net.Uri.parse(it)}
    }
    private fun exportBatch(){
        if(!reportFile.baseFile.exists()){batchInfo.text="Primero analiza el conjunto completo";return}
        val intent=Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,"Clash-Local-v0.5.0-Resultados.json")
        startActivityForResult(intent,102)
    }
    private fun copyBatch(){
        try{
            val report=String(reportFile.readFully(),Charsets.UTF_8)
            val clipboard=getSystemService(android.content.ClipboardManager::class.java)
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Clash Local resultados",report))
            batchInfo.text="Informe copiado. Puedes pegarlo en ChatGPT."
        }catch(e:Exception){batchInfo.text="No hay informe disponible: ${e.message}"}
    }
    private fun digest(uri:android.net.Uri):String{
        val md=MessageDigest.getInstance("SHA-256")
        contentResolver.openInputStream(uri)?.use{input->
            val buffer=ByteArray(65536)
            while(true){val n=input.read(buffer);if(n<0)break;if(n>0)md.update(buffer,0,n)}
        }?:throw java.io.IOException("No se pudo leer la captura")
        return md.digest().joinToString(""){ "%02x".format(it.toInt() and 255) }
    }
    private fun readBatchBitmap(uri:android.net.Uri):Bitmap=
        ImageDecoder.decodeBitmap(if(uri.scheme=="file")ImageDecoder.createSource(File(requireNotNull(uri.path)))else ImageDecoder.createSource(contentResolver,uri)){decoder,info,_->
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val max=maxOf(info.size.width,info.size.height)
            if(max>2400){val f=2400.0/max;decoder.setTargetSize((info.size.width*f).toInt().coerceAtLeast(1),(info.size.height*f).toInt().coerceAtLeast(1))}
        }
    private fun startBatch(){
        if(busy)return
        restoreQueue()
        if(queue.isEmpty()){batchInfo.text="Selecciona las capturas originales primero";return}
        val selected=queue.toList();val cut=(threshold.progress+10)/100f
        val mode=layoutMode.selectedItemPosition;val detailed=detailedMode.isChecked;val audit=auditMode.isChecked&&!detailed
        busy=true;batchInfo.text="Analizando 0 / ${selected.size}"
        status.text="Prueba por lotes local. Las imágenes no se envían a internet."
        worker.execute{
            val samples=JSONArray()
            var errors=0
            try{
                val models=model?:OnnxReplay(this).also{model=it}
                for((index,uri) in selected.withIndex()){
                    if(closing)break
                    val item=JSONObject().put("index",index+1)
                    try{
                        val hash=digest(uri)
                        item.put("sha256",hash)
                        val manual=reference(hash)
                        if(manual.length()>0)item.put("manual_reference",manual)
                        val image=readBatchBitmap(uri)
                        try{
                            require(image.height>image.width){"La captura debe ser vertical"}
                            val profile=image.height.toFloat()/image.width>=1.95f
                            item.put("width",image.width).put("height",image.height).put("tall",profile)
                            val result=models.analyze(image,cut,profile,mode,detailed)
                            val prediction=BatchReport.result(result)
                            item.put("result",prediction)
                            item.put("unit_review",UnitReviewMetrics.review(manual,prediction))
                            if(audit){
                                val full=models.analyze(image,cut,profile,mode,detailed,adaptiveHud=false)
                                item.put("hud_audit",LabEvaluation.audit(prediction,BatchReport.result(full)))
                            }
                        }finally{image.recycle()}
                    }catch(e:Exception){errors++;item.put("error",e.javaClass.simpleName+": "+(e.message?: "").take(300))}
                    samples.put(item)
                    runOnUiThread{if(!isDestroyed)batchInfo.text="Analizando ${index+1} / ${selected.size} · errores: $errors"}
                }
                val report=JSONObject().put("schema_version",1).put("app_version","0.5.0")
                    .put("created_at_epoch_ms",System.currentTimeMillis())
                    .put("android_sdk",android.os.Build.VERSION.SDK_INT)
                    .put("device_model",android.os.Build.MODEL)
                    .put("confidence_threshold",cut.toDouble()).put("detailed_mode",detailed).put("hud_ab_audit",audit)
                    .put("layout_mode",listOf("auto","normal","replay")[mode])
                    .put("requested",selected.size).put("processed",samples.length())
                    .put("errors",errors).put("complete",samples.length()==selected.size)
                    .put("samples",samples)
                report.put("evaluation",LabEvaluation.evaluate(report))
                val baseline=try{JSONObject(String(baselineFile.readFully(),Charsets.UTF_8))}catch(_:Exception){try{JSONObject(String(reportFile.readFully(),Charsets.UTF_8))}catch(_:Exception){null}}
                if(baseline!=null)report.put("baseline_comparison",LabEvaluation.compare(baseline,report))
                if(reportFile.baseFile.exists()){
                    try{
                        val previous=reportFile.readFully()
                        val time=JSONObject(String(previous,Charsets.UTF_8)).optLong("created_at_epoch_ms",System.currentTimeMillis())
                        File(historyDir,"report_$time.json").writeBytes(previous)
                        historyDir.listFiles()?.sortedByDescending{it.lastModified()}?.drop(15)?.forEach{it.delete()}
                    }catch(_:Exception){}
                }
                val stream=reportFile.startWrite()
                try{stream.write(report.toString().toByteArray(Charsets.UTF_8));reportFile.finishWrite(stream)}
                catch(t:Throwable){reportFile.failWrite(stream);throw t}
                runOnUiThread{if(!isDestroyed){
                    busy=false
                    batchInfo.text="Informe listo: ${samples.length()} / ${selected.size} · errores: $errors"
                    status.text=LabEvaluation.summary(report)+"\nPulsa Exportar resultados JSON. Se conservó el informe localmente."
                }}
            }catch(t:Throwable){runOnUiThread{if(!isDestroyed){busy=false;batchInfo.text="Error en lote: ${t.message}";status.text="No se reemplazó el informe anterior si no terminó la escritura."}}}
        }
    }
    private var overlay:Bitmap?=null
    private fun showMap(){val r=last?:return;arena.marks=if(alternateToggle.isChecked)r.alternate else r.units;arena.invalidate()}
    private fun showRegions(b:Bitmap,result:Readout){
        val scaled=Bitmap.createScaledBitmap(b,736,1304,true)
        val marked=scaled.copy(Bitmap.Config.ARGB_8888,true)
        if(scaled!==b)scaled.recycle()
        val c=Canvas(marked);val p=Paint(Paint.ANTI_ALIAS_FLAG)
        for(r in result.regions){
            val z=r.box;val x=z[0]*2f;val y=z[1]*2f
            p.color=r.color;p.style=Paint.Style.STROKE;p.strokeWidth=3f
            c.drawRect(x,y,x+z[2]*2f,y+z[3]*2f,p)
            p.style=Paint.Style.FILL;p.textSize=20f
            c.drawText(r.label,x+2f,(y-3f).coerceAtLeast(20f),p)
        }
        // Approximate foot mapping, deliberately labelled as such; the model predicts tiles, not pixel boxes.
        val shift=if(result.profile=="Repetición")76f else 0f
        for(u in result.units){
            val x=(u.col/18f*368f)*2f
            val y=(88f+shift+u.row/32f*388f)*2f
            p.color=if(u.enemy)Color.RED else Color.CYAN;p.style=Paint.Style.STROKE;p.strokeWidth=3f
            c.drawCircle(x,y,10f,p);p.style=Paint.Style.FILL;p.textSize=16f
            c.drawText(u.name.take(18),x.coerceIn(0f,580f),(y-12f).coerceAtLeast(18f),p)
        }
        for(m in result.unknownMarkers){
            p.color=Color.YELLOW;p.style=Paint.Style.STROKE;p.strokeWidth=2f
            c.drawRect(m.x*2f,m.y*2f,(m.x+m.w)*2f,(m.y+m.h)*2f,p)
        }
        preview.setImageBitmap(marked);overlay?.recycle();overlay=marked
    }
    override fun onDestroy(){closing=true;preview.setImageDrawable(null);overlay?.recycle();worker.execute{model?.close();current?.recycle()};worker.shutdown();super.onDestroy()}
    private class Grid(c:android.content.Context):View(c){
        var marks:List<UnitMark> = emptyList();private val p=Paint(3)
        override fun onDraw(c:Canvas){
            super.onDraw(c);val w=width/18f;val h=height/32f
            c.drawColor(0xff203c31.toInt());p.color=0xff496851.toInt();p.strokeWidth=1f
            for(x in 0..18)c.drawLine(x*w,0f,x*w,height.toFloat(),p)
            for(y in 0..32)c.drawLine(0f,y*h,width.toFloat(),y*h,p)
            p.color=0xff287aa2.toInt();c.drawRect(0f,15*h,width.toFloat(),17*h,p)
            p.color=0xffb58b54.toInt();for(x in listOf(2,13))c.drawRect(x*w,15*h,(x+3)*w,17*h,p)
            for(row in listOf(6,25)){p.color=if(row<16)0xff8c4444.toInt() else 0xff406eae.toInt();for(x in listOf(2,13))c.drawRect(x*w,(row-1)*h,(x+3)*w,(row+2)*h,p)}
            for(row in listOf(2,28)){p.color=if(row<16)0xff8c4444.toInt() else 0xff406eae.toInt();c.drawRect(7*w,row*h,11*w,(row+3)*h,p)}
            for(m in marks){val x=m.col*w;val y=m.row*h;p.color=if(m.enemy)0xffff5454.toInt() else 0xff65baff.toInt();c.drawCircle(x,y,9f,p);p.textSize=20f;p.color=Color.WHITE;c.drawText(m.name.take(18),x.coerceAtMost((width-110).coerceAtLeast(0).toFloat()),(y-12).coerceAtLeast(20f),p)}
        }
    }
}

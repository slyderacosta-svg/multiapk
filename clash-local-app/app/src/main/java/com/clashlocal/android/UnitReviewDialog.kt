package com.clashlocal.android
import android.app.Activity
import android.app.AlertDialog
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

object UnitReviewDialog{
    fun show(activity:Activity,bitmap:Bitmap,reference:JSONObject,onSave:(JSONArray,Boolean)->Unit){
        val points=mutableListOf<ReviewPoint>()
        val saved=reference.optJSONArray("unit_points")
        if(saved!=null)for(i in 0 until saved.length()){
            val o=saved.optJSONObject(i)?:continue
            val x=o.optDouble("x");val y=o.optDouble("y")
            val name=o.optString("class");val side=o.optString("side")
            if(x in 0.0..1.0&&y in 0.0..1.0&&name.isNotBlank()&&side in listOf("ally","enemy"))points.add(ReviewPoint(name,side,x,y))
        }
        val body=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(12,12,12,12)}
        body.addView(TextView(activity).apply{text="Toca los pies de una tropa visible. Elige nombre y lado. Solo marca revisión completa si verificaste TODAS las tropas visibles."})
        val count=TextView(activity)
        val image=object:View(activity){
            private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            private val dest=RectF()
            override fun onDraw(canvas:Canvas){
                val scale=minOf(width.toFloat()/bitmap.width,height.toFloat()/bitmap.height)
                val w=bitmap.width*scale;val h=bitmap.height*scale
                dest.set((width-w)/2,(height-h)/2,(width+w)/2,(height+h)/2)
                canvas.drawBitmap(bitmap,null,dest,paint)
                for(m in points){
                    val x=dest.left+m.x.toFloat()*dest.width();val y=dest.top+m.y.toFloat()*dest.height()
                    paint.color=if(m.side=="enemy")Color.RED else Color.CYAN
                    paint.style=Paint.Style.STROKE;paint.strokeWidth=3f;canvas.drawCircle(x,y,10f,paint)
                    paint.style=Paint.Style.FILL;paint.textSize=18f;canvas.drawText(m.name.take(20),x.coerceIn(0f,(width-100).coerceAtLeast(0).toFloat()),(y-10).coerceAtLeast(18f),paint)
                }
            }
            override fun onTouchEvent(event:MotionEvent):Boolean{
                if(event.action!=MotionEvent.ACTION_UP)return true
                if(!dest.contains(event.x,event.y)||points.size>=200)return true
                val x=((event.x-dest.left)/dest.width()).toDouble();val y=((event.y-dest.top)/dest.height()).toDouble()
                val form=LinearLayout(activity).apply{orientation=LinearLayout.VERTICAL;setPadding(20,12,20,12)}
                val label=EditText(activity).apply{hint="Nombre de tropa (ej. firecracker)";maxLines=1;filters=arrayOf(android.text.InputFilter.LengthFilter(80))}
                val side=Spinner(activity).apply{adapter=ArrayAdapter(activity,android.R.layout.simple_spinner_dropdown_item,listOf("Aliada","Enemiga"))}
                form.addView(label);form.addView(side)
                val d=AlertDialog.Builder(activity).setTitle("Etiqueta visual").setView(form).setNegativeButton("Cancelar",null).setPositiveButton("Añadir",null).create()
                d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                    val name=label.text.toString().trim().lowercase(java.util.Locale.ROOT).replace(' ','_')
                    if(name.isBlank()||name=="?"){label.error="Nombre requerido";return@setOnClickListener}
                    points.add(ReviewPoint(name,if(side.selectedItemPosition==0)"ally" else "enemy",x,y))
                    count.text="Etiquetas: ${points.size}";invalidate();d.dismiss()
                }}
                d.show()
                return true
            }
        }
        body.addView(image,LinearLayout.LayoutParams(ViewGroupCompat.MATCH_PARENT,(activity.resources.displayMetrics.heightPixels*.53f).toInt()))
        count.text="Etiquetas: ${points.size}";body.addView(count)
        body.addView(Button(activity).apply{text="Deshacer última etiqueta";setOnClickListener{if(points.isNotEmpty())points.removeAt(points.lastIndex);count.text="Etiquetas: ${points.size}";image.invalidate()}})
        val complete=CheckBox(activity).apply{text="Todas las tropas visibles revisadas (incluye arena vacía)";isChecked=reference.optBoolean("units_complete")}
        body.addView(complete)
        AlertDialog.Builder(activity).setTitle("Anotación de tropas · captura guardada").setView(body).setNegativeButton("Cancelar",null).setPositiveButton("Guardar"){_,_->
            val arr=JSONArray()
            points.forEach{arr.put(JSONObject().put("class",it.name).put("side",it.side).put("x",it.x).put("y",it.y))}
            onSave(arr,complete.isChecked)
        }.show()
    }
    private object ViewGroupCompat{const val MATCH_PARENT=-1}
}

package com.clashlocal.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class LocalService:AccessibilityService(){
    companion object{const val GAME="com.supercell.clashroyale";@Volatile var instance:LocalService?=null;private set}
    private val main=Handler(Looper.getMainLooper())
    private val worker=Executors.newSingleThreadExecutor()
    private val engine=LocalDecisionEngine()
    private lateinit var vision:Vision
    private var overlay:LinearLayout?=null
    private var status:TextView?=null
    private var armed=false;private var running=false;private var auto=false;private var busy=false
    private var epoch=0;private var started=0L;private var lastAction=0L
    private var previous="";private var lastElixir:Int?=null
    private var lane=Lane.LEFT
    private var lastPlayedSignature=""
    private var observedFrames=0
    private val tick=object:Runnable{override fun run(){scan();if(running)main.postDelayed(this,850)}}
    override fun onServiceConnected(){super.onServiceConnected();instance=this;vision=Vision(this);worker.execute{runCatching{vision.load()}}}
    fun arm(){stop();armed=true;main.postDelayed({if(armed&&!running&&gameActive())show()},1200)}
    private fun gameActive():Boolean{
        val power=getSystemService(POWER_SERVICE) as PowerManager
        if(!power.isInteractive)return false
        return try{windows.any{it.isActive&&it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION&&it.root?.packageName?.toString()==GAME} || rootInActiveWindow?.packageName?.toString()==GAME}catch(e:Exception){false}
    }
    override fun onAccessibilityEvent(event:AccessibilityEvent?){
        if(!armed)return
        if(gameActive()){if(overlay==null)show()}
        else if(running){stop()}
    }
    private fun show(){
        if(overlay!=null||!armed||!gameActive())return
        val wm=getSystemService(WINDOW_SERVICE) as WindowManager
        val row=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(0xD91A2335.toInt());setPadding(4,2,4,2)}
        status=TextView(this).apply{text="Clash Local · detenido";setTextColor(Color.WHITE);textSize=12f;row.addView(this)}
        val controls=LinearLayout(this)
        fun b(s:String,f:()->Unit){controls.addView(Button(this).apply{text=s;textSize=11f;minHeight=0;minimumHeight=0;setOnClickListener{f()}})}
        b("OBSERVAR"){start(false)}
        b("AUTO"){if(running&&observedFrames>=3&&gameActive()){auto=true;status?.text="AUTO autorizado"}else status?.text="Primero observa 3 lecturas válidas"}
        b("PARAR"){stop()}
        row.addView(controls)
        val lp=WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;y=12}
        try{wm.addView(row,lp);overlay=row}catch(e:Exception){status=null}
    }
    private fun start(a:Boolean){if(!gameActive())return;epoch++;running=true;auto=a;busy=false;started=SystemClock.elapsedRealtime();lastAction=0;previous="";lastElixir=null;observedFrames=0;lastPlayedSignature="";main.removeCallbacks(tick);main.post(tick)}
    fun stop(){epoch++;running=false;auto=false;armed=false;busy=false;main.removeCallbacks(tick);overlay?.let{runCatching{(getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it)}};overlay=null;status=null}
    private fun scan(){
        if(!running)return
        if(!gameActive()||SystemClock.elapsedRealtime()-started>240000){stop();return}
        if(busy)return
        val id=epoch;busy=true
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY,worker,object:TakeScreenshotCallback{
            override fun onFailure(errorCode:Int){main.post{if(id==epoch){busy=false;status?.text="Captura no disponible ($errorCode)";auto=false}}}
            override fun onSuccess(result:ScreenshotResult){
                val begin=SystemClock.elapsedRealtime()
                val hardware=result.hardwareBuffer
                var frame:Bitmap?=null
                try{
                    frame=Bitmap.wrapHardwareBuffer(hardware,result.colorSpace)?.copy(Bitmap.Config.ARGB_8888,false)
                    val bitmap=frame?:throw IllegalStateException("Sin imagen")
                    if(bitmap.height<=bitmap.width)throw IllegalStateException("Solo vertical")
                    val prefs=getSharedPreferences("local",MODE_PRIVATE)
                    val hand=vision.hand(bitmap)
                    val e=vision.elixir(bitmap,prefs.getFloat("x0",.24f),prefs.getFloat("x1",.96f),prefs.getFloat("y",.968f))
                    val w=bitmap.width;val h=bitmap.height
                    main.post{if(id==epoch){busy=false;evaluate(hand,e,w,h,begin)}}
                }catch(t:Throwable){main.post{if(id==epoch){busy=false;auto=false;status?.text="Visión no disponible: "+(t.message?:"error").take(50)}}}
                finally{frame?.recycle();hardware.close()}
            }
        })
    }
    private fun evaluate(hand:List<Seen>,e:Int?,w:Int,h:Int,begin:Long){
        if(!running||!gameActive())return
        val signature=hand.sortedBy{it.slot}.joinToString("|"){it.slot.toString()+":"+it.card.name}
        val stable=hand.size>=3&&hand.map{it.card.name}.distinct().size==hand.size&&signature==previous&&e!=null&&lastElixir!=null&&kotlin.math.abs(e-lastElixir!!)<=1
        previous=signature;lastElixir=e
        if(stable)observedFrames++ else observedFrames=0
        val confidence=if(stable)hand.minOf{it.confidence} else 0.0
        // Enemy detection is not included in this build. Never invent threat readings.
        val decision=engine.decide(BattleState(hand.map{it.card},e,emptyList(),lane,confidence,SystemClock.elapsedRealtime()-begin,stable))
        status?.text=(if(auto)"AUTO" else "OBS")+" · Elixir "+(e?.toString()?:"?")+" · "+hand.joinToString(","){it.card.name}+"\n"+(decision.card?.name?:decision.reason)
        val now=SystemClock.elapsedRealtime()
        if(!auto||!stable||now-lastAction<2400||lastPlayedSignature==signature)return
        val chosen=hand.find{it.card==decision.card}?:return
        // Only known troop placements; no spells, buildings or opposing-side taps.
        if(chosen.card.role !in setOf(Role.WIN,Role.TANK,Role.MELEE,Role.RANGED))return
        val slotX=listOf(336,540,742,946)[chosen.slot]/1080f*w
        val slotY=2130f/2340*h
        val left=lane==Lane.LEFT
        val targetX=(if(left).25f else .75f)*w
        val targetY=(if(chosen.card.role==Role.WIN).52f else .68f)*h
        if(!gameActive())return
        val path=Path().apply{moveTo(slotX,slotY);lineTo(targetX,targetY)}
        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,350)).build()
        if(dispatchGesture(gesture,object:GestureResultCallback(){override fun onCancelled(g:GestureDescription?){auto=false;status?.text="Gesto cancelado; AUTO pausado"}},main)){
            lastAction=now;lastPlayedSignature=signature;lane=if(left)Lane.RIGHT else Lane.LEFT
        }
    }
    override fun onInterrupt(){stop()}
    override fun onDestroy(){stop();instance=null;worker.execute{if(::vision.isInitialized)vision.close()};worker.shutdown();super.onDestroy()}
}

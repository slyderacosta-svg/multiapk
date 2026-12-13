package com.clashlocal.android

import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import android.graphics.Color
import android.widget.*
import android.view.ViewGroup

class MainActivity:Activity(){
    private lateinit var status:TextView
    private val engine=LocalDecisionEngine()
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(28,40,28,32);setBackgroundColor(Color.rgb(15,22,38))}
        val sc=ScrollView(this);sc.addView(root);setContentView(sc)
        fun text(s:String,size:Float=16f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.WHITE);setPadding(0,10,0,10);root.addView(this)}
        fun button(s:String,action:()->Unit){root.addView(Button(this).apply{text=s;setOnClickListener{action()}})}
        text("CLASH LOCAL",30f);text("Decisiones locales · Sin API · Android 11+")
        status=text("Estado: detenido")
        text("Primero prueba el simulador. El reconocimiento en el juego depende de la resolución y las cartas que admita el modelo. Supercell puede sancionar la automatización; usa solo entornos autorizados.")
        button("Simular ataque y defensa"){
            val h=listOf(Card("Caballero",3,Role.MELEE),Card("Arqueras",3,Role.RANGED,true),Card("Montapuercos",4,Role.WIN))
            val a=engine.decide(BattleState(h,9,emptyList()))
            val d=engine.decide(BattleState(h,3,listOf(Threat(Lane.RIGHT,.95,true))))
            status.text="Simulador: ${a.card?.name} / ${a.reason}\n${d.card?.name} / ${d.reason}"
        }
        text("Permisos: la accesibilidad se usa para capturas y controles autorizados; no se envían datos.")
        button("1. Abrir ajustes de accesibilidad"){startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))}
        val prefs=getSharedPreferences("local",MODE_PRIVATE)
        text("Calibración del elixir (proporciones 0–1)")
        fun field(label:String,key:String,def:Float):EditText{
            text(label);return EditText(this).apply{setText(prefs.getFloat(key,def).toString());inputType=8194;setTextColor(Color.WHITE);root.addView(this)}
        }
        val x0=field("Inicio horizontal","x0",.24f);val x1=field("Fin horizontal","x1",.96f);val y=field("Altura vertical","y",.968f)
        button("2. Guardar calibración"){
            val a=x0.text.toString().toFloatOrNull();val b=x1.text.toString().toFloatOrNull();val c=y.text.toString().toFloatOrNull()
            if(a==null||b==null||c==null||a !in 0f..1f||b !in 0f..1f||a>=b||c !in 0.85f..0.99f){status.text="Coordenadas inválidas";return@button}
            prefs.edit().putFloat("x0",a).putFloat("x1",b).putFloat("y",c).apply();status.text="Calibración guardada"
        }
        button("3. Abrir juego — modo observación"){
            val s=LocalService.instance
            if(s==null){status.text="Activa primero el servicio de accesibilidad";return@button}
            val launch=packageManager.getLaunchIntentForPackage(LocalService.GAME)
            if(launch==null){status.text="Juego no instalado";return@button}
            s.arm();startActivity(launch)
        }
        button("Detener sesión"){LocalService.instance?.stop();status.text="Detenido"}
        text("En la partida, pulsa OBSERVAR. Comprueba las cartas y el elixir. Solo después activa AUTO en una sesión autorizada. El modo se detiene al salir del juego o al finalizar el límite de sesión.")
    }
    override fun onResume(){super.onResume();if(::status.isInitialized)status.text=if(LocalService.instance==null)"Accesibilidad desactivada" else "Accesibilidad disponible"}
}

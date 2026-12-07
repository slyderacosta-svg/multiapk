package com.multiapk.local

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var label: EditText
    private lateinit var slot: EditText
    private lateinit var root: LinearLayout
    private val worker = Executors.newSingleThreadExecutor()
    private var source: File? = null
    private var installedPackage: String? = null
    private var busy = false
    private var selectedExport: File? = null
    private val importCode = 101
    private val exportCode = 102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24,24,24,24) }
        setContentView(ScrollView(this).apply { addView(root) })
        root.addView(TextView(this).apply { text = "MultiAPK 0.2 · Alfa"; textSize = 26f })
        root.addView(TextView(this).apply { text = "Solo aplicaciones propias o autorizadas. Sin publicidad ni conexión del clonador a internet. APK individuales y divisiones de configuración." })
        button("Importar APK") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"; addCategory(Intent.CATEGORY_OPENABLE)
            }, importCode)
        }
        button("Seleccionar aplicación instalada") { chooseInstalled() }
        status = TextView(this).apply { text = "Selecciona una APK original."; textSize = 16f }
        root.addView(status)
        label = EditText(this).apply { hint = "Nombre visible de la copia"; setSingleLine() }
        root.addView(label)
        slot = EditText(this).apply { hint = "Número de copia"; inputType = 2; setText("1") }
        root.addView(slot)
        button("Crear APK independiente") { createClone() }
        button("Mis APK: instalar o exportar") { showClones() }
    }

    private fun button(title: String, action: () -> Unit) {
        root.addView(Button(this).apply { text = title; setOnClickListener { if (!busy) action() } })
    }
    private fun work(message: String, operation: () -> String) {
        if (busy) return
        busy = true; status.text = message
        worker.execute {
            val result = try { operation() } catch (e: Exception) { "Error: ${e.message ?: e.javaClass.simpleName}" }
                catch (e: LinkageError) { "Biblioteca incompatible: ${e.message}" }
            runOnUiThread { busy = false; if (!isDestroyed) status.text = result }
        }
    }
    @Suppress("DEPRECATION")
    private fun chooseInstalled() {
        val pm = packageManager
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }
            .filter { it.packageName != packageName && it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
        if (apps.isEmpty()) { status.text = "No hay aplicaciones visibles."; return }
        AlertDialog.Builder(this).setTitle("Aplicación original").setItems(apps.map { "${it.loadLabel(pm)} · ${it.packageName}" }.toTypedArray()) { _, i ->
            val app = apps[i]
            source = null
            installedPackage = null
            val files = app.splitSourceDirs.orEmpty().map(::File)
            if (files.any { !it.name.startsWith("split_config.") }) {
                status.text = "Módulos dinámicos todavía no admitidos."
                return@setItems
            }
            source = File(app.sourceDir)
            installedPackage = app.packageName
            label.setText("${app.loadLabel(pm)} · Copia")
            status.text = "Seleccionada: ${app.packageName} · ${files.size + 1} archivos APK"
        }.show()
    }
    @Deprecated("Activity result API used to keep V1 minimal")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == importCode) {
            source = null
            installedPackage = null
            work("Importando APK…") {
                val file = File.createTempFile("source-", ".apk", cacheDir)
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { out ->
                            val buffer = ByteArray(65536); var total = 0L
                            while (true) {
                                val n = input.read(buffer); if (n < 0) break
                                total += n; require(total <= 1024L*1024*1024) { "Archivo superior a 1 GB." }
                                out.write(buffer,0,n)
                            }
                        }
                    } ?: error("No se pudo leer el archivo.")
                    val info = packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: error("Archivo no es una APK válida.")
                    cacheDir.listFiles()?.filter { it.name.startsWith("source-") && it != file }?.forEach { it.delete() }
                    source = file
                    runOnUiThread { label.setText("${info.packageName} · Copia") }
                    "Importada: ${info.packageName}"
                } catch (e: Exception) { file.delete(); throw e }
            }
        } else if (requestCode == exportCode) {
            val file = selectedExport ?: return
            work("Exportando…") {
                contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                    ?: error("No se pudo exportar.")
                "Archivo exportado: ${file.name}"
            }
        }
    }
    private fun createClone() {
        val file = source ?: run { status.text = "Selecciona la APK original primero."; return }
        val number = slot.text.toString().toIntOrNull()
        val title = label.text.toString().trim()
        val selectedPackage = installedPackage
        if (number == null || number <= 0 || title.isBlank()) { status.text = "Indica nombre y número válido."; return }
        AlertDialog.Builder(this).setTitle("Crear copia")
            .setMessage("Confirma que tienes autorización para modificar esta APK. Se firmará con una clave local distinta; algunos servicios pueden no funcionar.")
            .setNegativeButton("Cancelar", null).setPositiveButton("Crear") { _, _ ->
                work("Preparando archivos, reescribiendo y firmando…") {
                    val result = CloneEngine(this).clone(file, number, title, selectedPackage)
                    "APK creada y firma verificada: ${result.packageName}. Abre Mis APK para instalar."
                }
            }.show()
    }
    private fun showClones() {
        val files = File(filesDir,"clones").listFiles()?.filter { it.name.endsWith(".apk") && !it.name.startsWith("signed-") }?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) { status.text = "Todavía no hay copias."; return }
        AlertDialog.Builder(this).setTitle("Mis APK").setItems(files.map { it.name }.toTypedArray()) { _, i ->
            val file = files[i]
            AlertDialog.Builder(this).setTitle(file.name).setItems(arrayOf("Instalar","Exportar")) { _, action ->
                if (action == 0) install(file) else {
                    selectedExport = file
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        type = "application/vnd.android.package-archive"; addCategory(Intent.CATEGORY_OPENABLE); putExtra(Intent.EXTRA_TITLE,file.name)
                    },exportCode)
                }
            }.show()
        }.show()
    }
    private fun install(file: File) {
        if (!packageManager.canRequestPackageInstalls()) {
            status.text = "Autoriza instalar aplicaciones desconocidas para MultiAPK y vuelve a pulsar Instalar."
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this,"$packageName.files",file)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { status.text = "No se pudo abrir el instalador: ${e.message}" }
    }
    override fun onDestroy() { worker.shutdown(); super.onDestroy() }
}

package com.multiapk.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import com.reandroid.apk.ApkModule
import com.reandroid.apk.ApkBundle
import com.reandroid.arsc.value.ValueType
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

class CloneEngine(private val context: Context) {
    private val alias = "multiapk-local-v1"
    private val androidUri = "http://schemas.android.com/apk/res/android"
    data class Result(val file: File, val packageName: String)
    private fun signer(): ApkSigner.SignerConfig {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!ks.containsAlias(alias)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
            generator.initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .build())
            generator.generateKeyPair()
        }
        val key = ks.getKey(alias, null) as PrivateKey
        val cert = ks.getCertificate(alias) as X509Certificate
        return ApkSigner.SignerConfig.Builder("MULTIAPK", key, listOf(cert)).build()
    }

    @Suppress("DEPRECATION")
    fun clone(source: File, slot: Int, label: String, installedPackage: String? = null): Result {
        require(label.isNotBlank() && label.length <= 80) { "Nombre de copia inválido." }
        val pm = context.packageManager
        val info = if (installedPackage != null) pm.getPackageInfo(installedPackage, 0)
            else pm.getPackageArchiveInfo(source.absolutePath, 0) ?: error("APK no reconocida.")
        val app = info.applicationInfo ?: error("Información de aplicación no disponible.")
        val splits = if (installedPackage == null) emptyList() else {
            require(File(app.sourceDir) == source) { "La aplicación cambió. Selecciónala de nuevo." }
            app.splitSourceDirs.orEmpty().map(::File)
        }
        require(splits.all { it.name.startsWith("split_config.") && it.isFile && it.canRead() }) {
            "La aplicación tiene módulos dinámicos o archivos no accesibles; todavía no se admiten."
        }
        val original = info.packageName
        require(original != context.packageName && !original.contains(".multiapk.c")) { "Selecciona la aplicación original, no MultiAPK ni una copia." }
        require(info.applicationInfo != null && info.applicationInfo!!.targetSdkVersion >= 24) { "APK antigua no admitida en V1." }
        val target = CloneNames.packageFor(original, slot)
        val outputDir = File(context.filesDir, "clones").apply { mkdirs() }
        val scratch = File.createTempFile("rewrite-", ".apk", context.cacheDir)
        val signed = File.createTempFile("signed-", ".apk", outputDir)
        val output = File(outputDir, "$target.apk")
        try {
            ZipFile(source).use { zip ->
                require(zip.getEntry("classes.dex") != null) { "No es una APK base completa." }
            }
            ApkBundle().use { bundle ->
                val module = if (splits.isEmpty()) ApkModule.loadApkFile(source) else {
                    bundle.addModule(ApkModule.loadApkFile(source, "base"))
                    splits.forEachIndexed { index, split ->
                        val part = ApkModule.loadApkFile(split, "config_$index")
                        bundle.addModule(part)
                        require(part.getAndroidManifest().isSplit) { "Archivo de configuración inválido." }
                    }
                    require(bundle.countModules() == splits.size + 1 && bundle.getBaseModule() != null) {
                        "Conjunto de APK incompleto."
                    }
                    bundle.mergeModules(false)
                }
                module.use { module ->
                val manifest = module.getAndroidManifest()
                require(!manifest.isSplit) { "APK dividida: no admitida en V1." }
                val attrs = manifest.recursiveAttributes()
                while (attrs.hasNext()) {
                    val attr = attrs.next()
                    if (attr.uri != androidUri) continue
                    val name = attr.name
                    val tag = attr.parentElement.name
                    if (name == "sharedUserId" || (name == "isSplitRequired" && attr.valueType == ValueType.BOOLEAN && attr.data != 0)) {
                        error("APK con UID compartido o splits obligatorios: no admitida.")
                    }
                    if (tag == "uses-split") error("APK con splits obligatorios: no admitida.")
                    if (attr.valueType != ValueType.STRING) {
                        if (name == "authorities") error("Autoridad referenciada por recurso: no admitida en V1.")
                        continue
                    }
                    val value = attr.valueAsString ?: continue
                    val updated = when {
                        name == "name" && tag in setOf("application","activity","activity-alias","service","receiver","provider","instrumentation") ->
                            CloneNames.className(original, value)
                        name in setOf("targetActivity","parentActivityName","backupAgent","appComponentFactory","manageSpaceActivity","zygotePreloadName") ->
                            CloneNames.className(original, value)
                        name == "authorities" -> value.split(";").joinToString(";") { authority ->
                            val renamed = CloneNames.localName(original, target, authority)
                            require(renamed != authority) { "Autoridad no vinculada al paquete: $authority" }
                            renamed
                        }
                        name in setOf("permission","readPermission","writePermission","taskAffinity","process") ||
                            (name == "name" && tag in setOf("permission","permission-group","permission-tree","uses-permission","uses-permission-sdk-23")) ->
                            CloneNames.localName(original, target, value)
                        else -> value
                    }
                    if (updated != value) attr.setValueAsString(updated)
                }
                module.setPackageName(target)
                manifest.setApplicationLabel(label)
                manifest.mainActivity?.getOrCreateAndroidAttribute("label", 0x01010001)?.setValueAsString(label)
                // Extract native libraries instead of relying on rewritten ZIP alignment.
                // No native binary or executable instructions are changed.
                if (module.listNativeLibraryFiles().isNotEmpty()) {
                    module.setExtractNativeLibs(true)
                    manifest.setExtractNativeLibs(true)
                }
                module.setApkSignatureBlock(null)
                module.writeApk(scratch)
                }
            }
            ApkSigner.Builder(listOf(signer()))
                .setInputApk(scratch).setOutputApk(signed)
                .setMinSdkVersion(24).setV1SigningEnabled(false).setV2SigningEnabled(true)
                .setV3SigningEnabled(false).build().sign()
            val verified = ApkVerifier.Builder(signed).setMinCheckedPlatformVersion(26).build().verify()
            check(verified.isVerified) { "La nueva firma no pasó la verificación: ${verified.errors}" }
            check(pm.getPackageArchiveInfo(signed.absolutePath, 0)?.packageName == target) { "El paquete generado no coincide." }
            if (output.exists()) {
                // Preserve the previous exported copy unless the caller chooses a new slot.
                error("Ya existe una copia exportada con este número. Usa otro número.")
            }
            check(signed.renameTo(output)) { "No se pudo guardar la copia." }
            return Result(output, target)
        } finally {
            scratch.delete()
            signed.delete()
        }
    }
}

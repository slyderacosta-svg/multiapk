# MultiAPK

Clonador local Android de APK propias o autorizadas. Sin anuncios, cuentas, servidores ni root.

## 0.2-alpha — candidato de APK divididas sin compilar
Kotlin; importación mediante selector Android, apps instaladas visibles, renombrado de paquete y componentes, firma local, comprobación de firma, instalación interactiva y exportación. No se afirma que la clonación funcione hasta probarla físicamente.

## Compilar en Windows
Requisitos: Git, JDK 17/21, Android SDK Platform 35. Ejecutar `powershell -ExecutionPolicy Bypass -File .\build-local.ps1` desde este repositorio. El script usa Gradle 8.9, reutiliza caché si existe, verifica la descarga si hace falta y ejecuta las pruebas unitarias y assembleDebug. No se usa Codex ni GitHub Actions. Internet solo para descargar herramientas y dependencias de compilación.

## Límites
Admite APK individuales e intenta fusionar splits de configuración de aplicaciones instaladas mediante ApkBundle 1.4.0, sin forzar la fusión. Módulos dinámicos, importación de APKS/XAPK y conjuntos incompletos no admitidos. No apps de sistema, clones de clones ni UID compartido. No se modifica DEX; las referencias codificadas, OAuth, Firebase, integridad y los SDK que dependen de certificado/paquete pueden fallar. No se eluden controles de seguridad ni licencias. Para APK con bibliotecas nativas se solicita extracción; compatibilidad 16 KB y ejecución pendientes. AndroidKeyStore local: no borrar datos ni desinstalar MultiAPK si se quiere conservar su identidad de firma. No se garantiza actualización de clones, todavía no se implementa. No se copian cuentas ni datos de la APK original.

## Pruebas
Primero APK propia sencilla, luego APK de pruebas autorizada de Ñam Ñam (no producción). Original intacta; cuatro copias con números 1–4 y nombres diferenciados. Verificar instalación, lanzamiento, sesiones, GPS, notificaciones, segundo plano, cámara y actualización. Código de terceros: ARSCLib 1.4.0 y apksig 8.7.3; documentación https://github.com/REAndroid/ARSCLib y https://android.googlesource.com/platform/tools/apksig/.

## Bitácora
2026-12-07: autorización GitHub confirmada. Código inicial escrito. Sin compilación ni ejecución física. Repositorio independiente; no se modifica Ñam Ñam ni se accede a sus datos.

2026-12-07: V0.1 compilada localmente con éxito; instalación, apertura y detección de Ñam Ñam confirmadas por capturas. Selección bloqueada por APK dividida. V0.2 integra fusión de splits de configuración instalados y conserva controles de firma. Compilación y pruebas físicas pendientes. Sin Codex, Actions ni cambios en Ñam Ñam.

# MultiAPK

Clonador Android local para aplicaciones propias o autorizadas. Sin anuncios, cuentas, servidores ni root.

## Estado
Proyecto inicial. La clonación, firma e instalación de copias aún no están implementadas ni validadas.

## Alcance
- Crear paquetes independientes con datos y sesiones separados.
- Importar APK y seleccionar aplicaciones instaladas; detectar paquetes divididos.
- Reescribir identificadores, componentes y autoridades sin sustituir clases originales; conservar recursos y bibliotecas nativas.
- Firmar con una identidad local persistente y verificar antes de instalar. Android solicitará autorización de instalación.
- No eludir protección de firma, integridad, licencias ni mecanismos de seguridad de aplicaciones.
- Validar Android 14–16, cuatro instancias, cámara, GPS, notificaciones, sesiones y actualizaciones. La compatibilidad de OAuth, Firebase y SDKs con nuevos paquetes y certificados no está garantizada.

## Desarrollo
Proyecto independiente, sin credenciales, datos ni código de otros proyectos. Android nativo. Compilación prevista con GitHub Actions.

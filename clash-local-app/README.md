# Clash Local 0.2
Proyecto Android independiente dentro de la rama clash-local. No modifica MultiAPK. Android 11 o posterior. Motor Kotlin heurístico, sin permiso INTERNET ni API. El modelo y los datos de cartas se descargan durante la compilación desde Clash Commander (MIT), revisión fija d627a26f5b6ac2d0c85f7b4a3cd25da9cceb0cc2; la licencia upstream se incluye en los assets del APK. El APK no necesita descargar modelos.
 
## Funciones y límites
- Simulador local, reconocimiento de cartas mediante PyTorch Lite, lectura conservadora de elixir configurable y recomendaciones.
- Sesión iniciada explícitamente, modo observación previo, AUTO solo después de lecturas válidas; gestos limitados al juego visible y a la sesión, parada manual y límite de 4 min.
- No inicia partidas ni abre recompensas. No reconoce tropas enemigas ni torres: AUTO solo usa lógica de ataque/reserva; la defensa se prueba en simulador con amenazas estructuradas. No se garantiza reconocimiento de cartas nuevas, evoluciones, resolución o precisión del elixir. La calibración inicial es estimada.
- No se ha probado físicamente ni se promete ganar partidas. La automatización puede infringir reglas del juego; usar solo en entornos autorizados. No incluye mecanismos de evasión.
- Para compilar: workflow Clash Local Android, artefacto Clash-Local-debug. Los permisos de accesibilidad se habilitan por el usuario. El APK es de depuración, no de publicación.

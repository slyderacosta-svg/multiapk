# Nami Royal PC — laboratorio offline v0.1
Aplicación independiente para analizar grabaciones terminadas y escenarios sintéticos. Sin captura en vivo, control del juego ni APIs obligatorias.

## Arquitectura
- Importador de vídeo local y anotaciones JSONL con tiempo, clase, caja, identidad y confianza; procedencia y versión del conjunto obligatorias.
- Adaptador de inferencia CPU ONNX, con modelos externos verificados y etiquetas específicas; no asumir que pesos COCO reconocen cartas.
- Seguimiento temporal offline con evaluación de identidades y oclusiones contra anotaciones.
- Elixir de ambos jugadores: importar valores visibles o anotados; marcar estimaciones retrospectivas y desconocidos por separado. No inventar valores.
- SQLite: sesiones, fotogramas, observaciones, anotaciones y resultados; separación por partida para entrenamiento y evaluación.
- Predicción offline: evaluar modelos de resultados de partidas y escenarios sintéticos, con particiones temporales y métricas de calibración; sin recomendaciones durante partidas.
- Banco de pruebas aislado: medir latencia p50/p95, RAM máxima, CPU y precisión. Empezar por modelos grandes compatibles, bajar si hay paginación o falta de memoria.
- UI Windows: visor de grabaciones, estado de modelos, informes y exportación.
- No emulador necesario para la primera fase.

## Candidatos
KataCR (https://github.com/wty-yy/KataCR): revisar licencia de pesos y datos por separado, formato de exportación y compatibilidad CPU. No descargar automáticamente.
YOLO11x/l/m/s: candidatos de arquitectura, requieren pesos especializados y revisión de licencia.
Qwen3 8B cuantizado: solo prueba aislada si RAM disponible lo permite; no necesario para visión.
## Criterios de aceptación
Pruebas sintéticas reproducibles; importación de vídeo local; resultados claramente marcados como anotados o inferidos; benchmark en Windows real; no afirmar precisión sin datos etiquetados.

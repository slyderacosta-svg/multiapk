# Nami Royal PC v0.2 — motor local
Windows 10/11 x64, Python 3.11. Abrir PowerShell en esta carpeta y ejecutar:
`powershell -ExecutionPolicy Bypass -File .\install.ps1`
Instala dependencias, ejecuta pruebas y abre la interfaz. No requiere Gemini.
## Funciones
- Video local, inferencia ONNX CPU y anotaciones JSON, seguimiento por identidad y oclusión corta. La inferencia acepta exportaciones YOLO crudas [1,4+C,N] o transpuestas, no formatos arbitrarios. Las etiquetas y la licencia de los pesos son responsabilidad de la fuente; no se incluyen pesos reales todavía.
- Elixir: intervalos por jugador, observación y costos anotados; tasas configurables por intervalo. Sin dato de regeneración se ensancha el intervalo. No deduce automáticamente una jugada desde una aparición de tropa. Elixir desconocido no es cero.
- SQLite guarda fotogramas, tracks y eventos con origen. Predicción inicial por transiciones empíricas de eventos anotados en sesiones anteriores completadas, mínimo cinco muestras; no es una red entrenada ni una probabilidad calibrada.
- Informe JSON con latencia p50/p95, memoria RSS muestreada, FPS efectivos, CPU de proceso y errores; configurable 1–32 hilos (inicial 12).
- Probar primero modelos especializados grandes, aislados; no cargar un LLM a la vez. Modelo ONNX y manifiesto con SHA256, licencia, fuente y etiquetas exactas. Ejemplo en examples/. No se descargan pesos automáticamente.
## Fuentes candidatas
KataCR https://github.com/wty-yy/KataCR (revisar pesos, etiquetas, licencia y exportación CPU). API oficial https://developer.clashroyale.com/ para estadísticas históricas, no fotogramas o tiempos precisos de jugadas. Datos visuales requieren grabaciones y anotaciones con procedencia.
## Estado
Primera implementación de escritorio; falta integrar modelos reales, OCR de elixir, identificación automática de jugadas, entrenamiento especializado y pruebas en Windows físico. No incluye integración de emulador ni teléfono. Pruebas sintéticas verifican lógica, no precisión visual.

## v0.2
Installer detects Python 3.11 x64, installs via WinGet if needed, reuses venv and catalog. Optional -DownloadQwen8B installs Ollama if needed and pulls Qwen3:8b without running it. Not a specialized model. Catalog has SHA256 and retrieval time; historical data (2023), not guaranteed current. Costs used for annotated plays without explicit cost. Mirror and unknown costs stay uncertain. Annotated income supported. GUI synthetic demo exercises pipeline without weights. Hardware report data/hardware-benchmark.json. Isolated detector speed: .venv\Scripts\python.exe benchmark.py --manifest PATH --threads 12. Compare 6, 8, 4. No weights automatically downloaded: KataCR dual YOLOv8 x2 checkpoints need validated export and exact labels. No game integration.

## Visual model preparation (experimental)
Run prepare-vision.ps1 to find the two original 2024 KataCR detectors and print official weight links. Place both .pt files in models/katacr. The original links may require login. Review checkpoint provenance and usage rights independently; the MIT source license alone does not prove checkpoint rights. Only after trusting the files, rerun with -InstallConverter -TrustCheckpoints. This creates a separate .vision-venv, pins upstream source, and attempts CPU ONNX conversion at 896x896. The conversion checks class order, removes padding/belonging channels (side remains unknown), and checks numerical parity on a zero input before creating a manifest. Real-image validation and combining both detectors are pending. Do not infer accuracy from this benchmark. The converter is experimental, not yet executed on original weights.
Run benchmark.py --manifest models/katacr/detector1_v0.7.13-896.json --threads 12 --frames 12 with .venv Python, then the second detector separately. Reports include normalized CPU and memory measurements, not proof of paging. Use completed local video for actual recognition tests.

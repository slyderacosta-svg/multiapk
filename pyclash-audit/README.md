# Auditoría visual independiente

Prototipo de análisis de archivos guardados, sin conexión a teléfonos, sin ADB, sin entradas al juego y sin automatización de partidas. No modifica Clash Local ni copia el código de py-clash-bot.

## Hallazgos
- Versión examinada: py-clash-bot v3.3.2, ae9fa18cdb657486e461c4bff633b60e0d0b0d85.
- La revisión del código de detección muestra comparaciones de plantillas y colores. El diagnóstico original del menú exige coincidencia de varias muestras de píxeles. No se ha establecido la causa exacta del fallo.
- En la grabación móvil de 63,67 s (720 x 1600, 15 FPS), aparecen bandas negras tras el cambio de resolución; se observa una oferta a 27,1 y 36,1 s, el menú a 45,1 s y la oferta de nuevo a 54,1 y 63,2 s. Son observaciones de fotogramas seleccionados, no eventos medidos con precisión de fotograma.
- La grabación de PC dura 91,1 s (1598 x 852, 30 FPS). Los dos videos no están sincronizados; no se atribuye causalidad a pulsaciones específicas.
- No se publican grabaciones, capturas, datos de cuentas ni registros privados.

## Utilidad local
Python 3 y OpenCV: `python -m pip install opencv-python`.

`python inspect_video.py archivo.mp4 --interval 2 --output informe.json`

La utilidad informa dimensiones, duración estimada y bandas oscuras horizontales en muestras de video; no identifica pantallas ni modifica imágenes/dispositivos. Las bandas son una heurística y pueden confundirse con escenas oscuras. Los tiempos se basan en índices y FPS nominales, no sincronizan videos ni constituyen una medición de latencia.

## Fuentes
- https://github.com/pyclashbot/py-clash-bot/blob/v3.3.2/pyclashbot/detection/image_rec.py
- https://github.com/pyclashbot/py-clash-bot/blob/v3.3.2/tests/clash_royale/test_check_if_on_clash_main_menu.py
- https://github.com/pyclashbot/py-clash-bot/blob/v3.3.2/LICENSE

El código upstream tiene licencia no comercial copyleft y sus recursos CC BY-NC-SA 4.0; esta utilidad es independiente y no incorpora esos archivos.

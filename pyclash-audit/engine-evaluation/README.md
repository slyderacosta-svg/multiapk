# Evaluación del motor original, diciembre 2026

Base upstream exacta: [f9a04a4](https://github.com/pyclashbot/py-clash-bot/commit/f9a04a435b57e584feb27c02d8c5dabbdf083f34). No es un release nuevo. La V3.4 anterior queda intacta en pyclash-audit. Esta rama no añade funciones al laboratorio ni produce un instalador.

## Hallazgos de inspección
El ADB original todavía exige 419x633 y densidad 160; el Motorola del usuario ya se probó con captura de solo lectura nativa de 1080x2400 y sin ventana de consola. No son geometrías equivalentes. El detector de cartas original sigue sin cambios respecto a v3.3.2 y su prueba de regresión verifica cuatro cartas de una imagen de referencia, no todo el catálogo actual. El detector de menú reutiliza un fotograma, pero conserva sus referencias de píxeles. La ejecución íntegra del motor no ha sido validada en una partida.

## Ensayo
Se descarga el upstream exacto y se ejecutan directamente pruebas originales seleccionadas de visión, estados, resultados, historial de cartas, coordenadas y ciclo de vida. El runner no tiene acceso al teléfono del usuario, no inicia el juego ni utiliza el modo de integración en emulador. Se guardan informes JUnit. Las pruebas originales son pruebas unitarias/regresiones con dobles y fixtures: no demuestran autonomía en un juego actual ni precisión en cartas nuevas. No se modifica upstream ni se redistribuye su código. No se modifica Clash Local ni MultiAPK.

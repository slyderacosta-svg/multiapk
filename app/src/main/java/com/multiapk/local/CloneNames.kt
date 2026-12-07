package com.multiapk.local

object CloneNames {
    private val pkg = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    fun packageFor(original: String, slot: Int): String {
        require(pkg.matches(original)) { "Paquete original no válido." }
        require(slot > 0) { "Número de copia inválido." }
        val result = "$original.multiapk.c$slot"
        require(result.length <= 220) { "Identificador demasiado largo." }
        return result
    }
    fun className(original: String, value: String): String = when {
        value.startsWith(".") -> original + value
        !value.contains(".") -> "$original.$value"
        else -> value
    }
    fun localName(original: String, replacement: String, value: String): String =
        if (value == original || value.startsWith("$original.")) replacement + value.substring(original.length) else value
}

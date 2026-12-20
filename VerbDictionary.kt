package com.example.scrabbleasistente

import android.content.Context
import java.text.Normalizer

/**
 * Lee formas verbales desde:
 * app/src/main/assets/verbos_conjugados.txt
 *
 * El archivo debe contener una forma por línea, en UTF-8.
 * - Conserva tildes y ñ en los resultados mostrados.
 * - En findByRack() ignora tildes (pero mantiene la ñ como letra distinta)
 *   y admite comodines usando '?' o '*'.
 */
object VerbDictionary {
    @Volatile
    private var cachedWords: Set<String>? = null

    private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun load(context: Context): Set<String> {
        cachedWords?.let { return it }

        val words = context.assets.open("verbos_conjugados.txt")
            .bufferedReader(Charsets.UTF_8)
            .useLines { lines ->
                lines.map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() && it.all { ch -> ch.isLetter() } }
                    .toSet()
            }

        cachedWords = words
        return words
    }

    /**
     * Verifica si una palabra está en el diccionario.
     * Si ignoreAccents = true, permite coincidir sin importar tildes (mantiene ñ).
     */
    fun contains(context: Context, word: String, ignoreAccents: Boolean = false): Boolean {
        val target = word.trim().lowercase()
        val dict = load(context)
        if (!ignoreAccents) return dict.contains(target)

        val normalizedTarget = stripAccentsKeepEnye(target)
        return dict.any { stripAccentsKeepEnye(it) == normalizedTarget }
    }

    /**
     * Busca todas las formas verbales que se pueden armar con las letras del atril.
     * - Ignora tildes al comparar (ej: 'á' coincide con 'a').
     * - Mantiene la 'ñ' como letra independiente de la 'n'.
     * - Soporta comodines con '?' o '*' (cada uno reemplaza a 1 letra cualquiera).
     */
    fun findByRack(context: Context, rack: String): List<String> {
        val cleanRack = rack.trim().lowercase()
        val wildcards = cleanRack.count { it == '?' || it == '*' }
        val normalizedRack = stripAccentsKeepEnye(cleanRack.filter { it.isLetter() })
        val available = normalizedRack.groupingBy { it }.eachCount()

        return load(context).asSequence()
            .filter { word ->
                val normalizedWord = stripAccentsKeepEnye(word)
                if (normalizedWord.length > normalizedRack.length + wildcards) return@filter false

                val needed = normalizedWord.groupingBy { it }.eachCount()
                var missing = 0
                for ((letter, count) in needed) {
                    val have = available[letter] ?: 0
                    if (count > have) {
                        missing += (count - have)
                        if (missing > wildcards) return@filter false
                    }
                }
                true
            }
            .sortedWith(compareBy<String> { it.length }.thenBy { it })
            .toList()
    }

    /**
     * Quita tildes y diéresis (á->a, é->e, í->i, ó->o, ú->u, ü->u)
     * pero preserva la 'ñ'.
     */
    private fun stripAccentsKeepEnye(input: String): String {
        val protected = input.replace('ñ', '\u0001')
        val normalized = Normalizer.normalize(protected, Normalizer.Form.NFD)
        return combiningMarksRegex.replace(normalized, "").replace('\u0001', 'ñ')
    }
}

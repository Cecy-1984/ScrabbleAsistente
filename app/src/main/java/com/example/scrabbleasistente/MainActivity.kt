package com.example.scrabbleasistente

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.Normalizer

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    ScrabbleAsistenteApp(assets = assets)
                }
            }
        }
    }
}

data class ResultadoPalabra(
    val palabra: String,
    val puntos: Int
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScrabbleAsistenteApp(assets: android.content.res.AssetManager) {
    val scope = rememberCoroutineScope()

    var diccionario by remember { mutableStateOf<List<String>>(emptyList()) }
    var cargandoDiccionario by remember { mutableStateOf(true) }
    var errorCarga by remember { mutableStateOf<String?>(null) }

    var inputFichas by remember { mutableStateOf("") }
    var inputTablero by remember { mutableStateOf("") }
    var resultados by remember { mutableStateOf<List<ResultadoPalabra>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }

    // Cargar el diccionario apenas abre la app
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val palabras = mutableListOf<String>()
                assets.open("diccionario.txt").use { inputStream ->
                    BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val limpia = limpiarPalabra(line!!.trim())
                            if (limpia.length >= 2) {
                                palabras.add(limpia)
                            }
                        }
                    }
                }
                diccionario = palabras
            } catch (e: Exception) {
                errorCarga = "No se encontró app/src/main/assets/diccionario.txt"
            } finally {
                cargandoDiccionario = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Asistente Scrabble",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))

        when {
            cargandoDiccionario -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cargando diccionario...", style = MaterialTheme.typography.bodySmall)
                }
            }
            errorCarga != null -> {
                Text(
                    text = errorCarga!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            else -> {
                Text(
                    text = "Diccionario listo: ${diccionario.size} palabras",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = inputFichas,
            onValueChange = { inputFichas = it },
            label = { Text("Tus fichas (ej: a(ch)e(ll)o o ? para comodín)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = inputTablero,
            onValueChange = { inputTablero = it },
            label = { Text("Letras en tablero (opcional, ej: r o (rr))") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                if (inputFichas.isBlank() || diccionario.isEmpty()) return@Button
                buscando = true
                scope.launch(Dispatchers.Default) {
                    val encontradas = buscarPalabras(
                        diccionario = diccionario,
                        fichasRaw = inputFichas + inputTablero
                    )
                    withContext(Dispatchers.Main) {
                        resultados = encontradas
                        buscando = false
                    }
                }
            },
            enabled = !cargandoDiccionario && !buscando,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (buscando) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Buscando...")
            } else {
                Text("Buscar palabras")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Resultados: ${resultados.size} (ordenados por puntaje)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(resultados) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.palabra.uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${item.puntos} pts",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Quita tildes manteniendo la ñ intacta.
 */
fun limpiarPalabra(texto: String): String {
    val minusculas = texto.lowercase()
    val protegida = minusculas.replace("ñ", "\u0001")
    val normalizada = Normalizer.normalize(protegida, Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    return normalizada.replace("\u0001", "ñ")
}

/**
 * Convierte lo que escribís en el input en una lista de fichas.
 * Respeta (ch), (ll) y (rr) entre paréntesis como una sola ficha indivisible.
 * Ej: "a(ch)e(ll)?" -> ["a", "ch", "e", "ll", "?"]
 */
fun tokenizarInputConParentesis(input: String): List<String> {
    val limpio = limpiarPalabra(input).replace(" ", "")
    val fichas = mutableListOf<String>()
    var i = 0
    while (i < limpio.length) {
        if (limpio[i] == '(') {
            val cierre = limpio.indexOf(')', i + 1)
            if (cierre != -1) {
                val contenido = limpio.substring(i + 1, cierre)
                if (contenido == "ch" || contenido == "ll" || contenido == "rr") {
                    fichas.add(contenido)
                } else {
                    // Si escribiste otra cosa entre paréntesis, la separa letra por letra
                    contenido.forEach { fichas.add(it.toString()) }
                }
                i = cierre + 1
                continue
            }
        }
        val c = limpio[i]
        if (c == '*' || c == '?') {
            fichas.add("?")
        } else if (c.isLetter()) {
            fichas.add(c.toString())
        }
        i++
    }
    return fichas
}

/**
 * Convierte una palabra del diccionario en fichas posibles de Scrabble en español.
 */
fun tokenizarPalabraDiccionario(palabra: String): List<String> {
    val fichas = mutableListOf<String>()
    var i = 0
    while (i < palabra.length) {
        if (i + 1 < palabra.length) {
            val par = palabra.substring(i, i + 2)
            if (par == "ch" || par == "ll" || par == "rr") {
                fichas.add(par)
                i += 2
                continue
            }
        }
        fichas.add(palabra[i].toString())
        i++
    }
    return fichas
}

fun buscarPalabras(diccionario: List<String>, fichasRaw: String): List<ResultadoPalabra> {
    val fichasUsuario = tokenizarInputConParentesis(fichasRaw)
    val comodines = fichasUsuario.count { it == "?" }
    val conteoFichas = mutableMapOf<String, Int>()
    for (f in fichasUsuario) {
        if (f != "?") {
            conteoFichas[f] = (conteoFichas[f] ?: 0) + 1
        }
    }

    val maxLargo = fichasUsuario.size + 4 // margen por si una ficha doble se forma con dos sueltas
    val resultados = mutableListOf<ResultadoPalabra>()

    for (palabra in diccionario) {
        if (palabra.length > maxLargo) continue

        val tokens = tokenizarPalabraDiccionario(palabra)
        if (puedeFormarse(tokens, conteoFichas, comodines)) {
            resultados.add(ResultadoPalabra(palabra, calcularPuntos(tokens)))
        }
    }

    return resultados.sortedWith(
        compareByDescending<ResultadoPalabra> { it.puntos }
            .thenByDescending { it.palabra.length }
            .thenBy { it.palabra }
    )
}

fun puedeFormarse(
    tokensPalabra: List<String>,
    disponibles: Map<String, Int>,
    comodinesIniciales: Int
): Boolean {
    val mapa = disponibles.toMutableMap()
    var comodines = comodinesIniciales

    for (token in tokensPalabra) {
        val cant = mapa[token] ?: 0
        if (cant > 0) {
            mapa[token] = cant - 1
        } else if (token.length == 2) {
            // Si la palabra tiene "ch", "ll" o "rr" y no tenemos la ficha doble,
            // permitimos formarla si tenemos las dos letras sueltas (ej: 'c' + 'h')
            val c1 = token[0].toString()
            val c2 = token[1].toString()
            val n1 = mapa[c1] ?: 0
            val n2 = mapa[c2] ?: 0
            if (c1 == c2 && n1 >= 2) {
                mapa[c1] = n1 - 2
            } else if (c1 != c2 && n1 >= 1 && n2 >= 1) {
                mapa[c1] = n1 - 1
                mapa[c2] = n2 - 1
            } else if (comodines > 0) {
                comodines--
            } else {
                return false
            }
        } else if (comodines > 0) {
            comodines--
        } else {
            return false
        }
    }
    return true
}

fun calcularPuntos(tokens: List<String>): Int {
    return tokens.sumOf { ficha ->
        when (ficha) {
            "a", "e", "o", "i", "s", "n", "l", "r", "u", "t" -> 1
            "d", "g" -> 2
            "c", "b", "m", "p" -> 3
            "h", "f", "v", "y" -> 4
            "ch", "q" -> 5
            "j", "ll", "ñ", "rr", "x" -> 8
            "z" -> 10
            else -> 0
        }
    }
}

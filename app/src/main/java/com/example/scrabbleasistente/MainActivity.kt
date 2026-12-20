package com.example.scrabbleasistente

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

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

class PalabraIndexada(
    val texto: String,
    val tokens: List<String>,
    val puntosBase: Int
)

data class Partida(
    val id: String = UUID.randomUUID().toString(),
    val nombreOponente: String,
    val tablero: List<String> = List(225) { "" }, // 15 x 15
    val misFichas: String = ""
)

data class ResultadoPalabra(
    val palabra: String,
    val tokens: List<String>,
    val puntos: Int,
    val fila: Int,
    val col: Int,
    val horizontal: Boolean,
    val esBingo: Boolean = false
)

private const val PREFS_NAME = "scrabble_asistente_prefs"
private const val KEY_PARTIDAS = "partidas_json"

fun guardarPartidas(context: Context, partidas: List<Partida>) {
    val array = JSONArray()
    for (p in partidas) {
        val obj = JSONObject()
        obj.put("id", p.id)
        obj.put("nombreOponente", p.nombreOponente)
        obj.put("misFichas", p.misFichas)
        val tableroArr = JSONArray()
        for (celda in p.tablero) {
            tableroArr.put(celda)
        }
        obj.put("tablero", tableroArr)
        array.put(obj)
    }
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_PARTIDAS, array.toString())
        .apply()
}

fun cargarPartidas(context: Context): List<Partida> {
    val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        .getString(KEY_PARTIDAS, null) ?: return emptyList()

    return try {
        val array = JSONArray(raw)
        val lista = mutableListOf<Partida>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val tableroArr = obj.optJSONArray("tablero")
            val tablero = List(225) { idx ->
                if (tableroArr != null && idx < tableroArr.length()) {
                    tableroArr.optString(idx, "")
                } else {
                    ""
                }
            }
            lista.add(
                Partida(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    nombreOponente = obj.optString("nombreOponente", "Oponente"),
                    tablero = tablero,
                    misFichas = obj.optString("misFichas", "")
                )
            )
        }
        lista
    } catch (e: Exception) {
        emptyList()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScrabbleAsistenteApp(assets: android.content.res.AssetManager) {
    val context = LocalContext.current
    var indicePorLargo by remember { mutableStateOf(emptyMap<Int, List<PalabraIndexada>>()) }
    var totalPalabras by remember { mutableStateOf(0) }
    var cargandoDiccionario by remember { mutableStateOf(true) }
    var errorCarga by remember { mutableStateOf<String?>(null) }

    var partidas by remember { mutableStateOf(cargarPartidas(context)) }
    var partidaActivaId by remember { mutableStateOf<String?>(null) }

    fun actualizarYGuardarPartidas(nuevas: List<Partida>) {
        partidas = nuevas
        guardarPartidas(context, nuevas)
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                val mapa = HashMap<Int, MutableList<PalabraIndexada>>(16)
                var contador = 0
                assets.open("diccionario.txt").use { inputStream ->
                    BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 65536).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val limpia = line!!.trim().lowercase().replace("-", "ñ")
                            if (limpia.length in 2..15) {
                                val tokens = tokenizarPalabraDiccionario(limpia)
                                val item = PalabraIndexada(
                                    texto = limpia,
                                    tokens = tokens,
                                    puntosBase = calcularPuntos(tokens)
                                )
                                mapa.getOrPut(tokens.size) { mutableListOf() }.add(item)
                                contador++
                            }
                        }
                    }
                }
                indicePorLargo = mapa
                totalPalabras = contador
            } catch (e: Exception) {
                errorCarga = "No se encontró app/src/main/assets/diccionario.txt"
            } finally {
                cargandoDiccionario = false
            }
        }
    }

    val partidaActiva = partidas.find { it.id == partidaActivaId }

    if (partidaActiva == null) {
        PantallaListaPartidas(
            partidas = partidas,
            cargandoDiccionario = cargandoDiccionario,
            totalPalabras = totalPalabras,
            errorCarga = errorCarga,
            onCrearPartida = { nombre ->
                val nueva = Partida(nombreOponente = nombre.trim())
                actualizarYGuardarPartidas(partidas + nueva)
                partidaActivaId = nueva.id
            },
            onAbrirPartida = { id -> partidaActivaId = id },
            onEliminarPartida = { id ->
                actualizarYGuardarPartidas(partidas.filterNot { it.id == id })
            }
        )
    } else {
        PantallaTablero(
            partida = partidaActiva,
            indicePorLargo = indicePorLargo,
            cargandoDiccionario = cargandoDiccionario,
            onVolver = { partidaActivaId = null },
            onActualizarPartida = { actualizada ->
                actualizarYGuardarPartidas(
                    partidas.map { if (it.id == actualizada.id) actualizada else it }
                )
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaListaPartidas(
    partidas: List<Partida>,
    cargandoDiccionario: Boolean,
    totalPalabras: Int,
    errorCarga: String?,
    onCrearPartida: (String) -> Unit,
    onAbrirPartida: (String) -> Unit,
    onEliminarPartida: (String) -> Unit
) {
    var mostrarDialogo by remember { mutableStateOf(false) }
    var nombreNuevoOponente by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Asistente Scrabble", fontWeight = FontWeight.Bold) }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { mostrarDialogo = true },
                icon = { Icon(Icons.Default.Add, contentDescription = "Nueva partida") },
                text = { Text("Nueva partida") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            when {
                cargandoDiccionario -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Cargando e indexando diccionario...", style = MaterialTheme.typography.bodySmall)
                    }
                }
                errorCarga != null -> {
                    Text(
                        text = errorCarga,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                else -> {
                    Text(
                        text = "Diccionario listo: $totalPalabras palabras",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (partidas.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No tenés partidas todavía.\nTocá \"Nueva partida\" para crear una.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    text = "Tus partidas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(partidas, key = { it.id }) { partida ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onAbrirPartida(partida.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "vs. ${partida.nombreOponente}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val fichasEnTablero = partida.tablero.count { it.isNotEmpty() }
                                    Text(
                                        text = "$fichasEnTablero fichas en tablero",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onEliminarPartida(partida.id) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Eliminar",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarDialogo) {
        AlertDialog(
            onDismissRequest = { mostrarDialogo = false },
            title = { Text("Nueva partida") },
            text = {
                OutlinedTextField(
                    value = nombreNuevoOponente,
                    onValueChange = { nombreNuevoOponente = it },
                    label = { Text("Nombre del oponente (ej: Danny A.)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (nombreNuevoOponente.isNotBlank()) {
                            onCrearPartida(nombreNuevoOponente)
                            nombreNuevoOponente = ""
                            mostrarDialogo = false
                        }
                    }
                ) {
                    Text("Crear")
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarDialogo = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaTablero(
    partida: Partida,
    indicePorLargo: Map<Int, List<PalabraIndexada>>,
    cargandoDiccionario: Boolean,
    onVolver: () -> Unit,
    onActualizarPartida: (Partida) -> Unit
) {
    val scope = rememberCoroutineScope()
    var celdaSeleccionada by remember { mutableStateOf<Int?>(null) }
    var textoPalabra by remember { mutableStateOf("") }
    var direccionHorizontal by remember { mutableStateOf(true) }
    var resultados by remember { mutableStateOf<List<ResultadoPalabra>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("vs. ${partida.nombreOponente}", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 8.dp)
        ) {
            TableroScrabble15x15(
                tablero = partida.tablero,
                celdaSeleccionada = celdaSeleccionada,
                onCeldaClick = { index ->
                    celdaSeleccionada = index
                    textoPalabra = partida.tablero[index]
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = partida.misFichas,
                onValueChange = { nuevas ->
                    onActualizarPartida(partida.copy(misFichas = nuevas))
                },
                label = { Text("Tus fichas (ej: a(ch)e(ll)o o ? comodín)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    if (partida.misFichas.isBlank() || indicePorLargo.isEmpty()) return@Button
                    buscando = true
                    scope.launch(Dispatchers.Default) {
                        val encontradas = buscarMejoresJugadas(
                            indicePorLargo = indicePorLargo,
                            tablero = partida.tablero,
                            fichasRaw = partida.misFichas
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
                    Text("Buscando las mejores jugadas...")
                } else {
                    Text("Buscar mejores jugadas")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Mejores jugadas: ${resultados.size} (tocá una para colocarla)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            Spacer(modifier = Modifier.height(4.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(resultados) { item ->
                    val flecha = if (item.horizontal) "→" else "↓"
                    val extraBingo = if (item.esBingo) " · ¡BINGO +50!" else ""
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val nuevoTablero = partida.tablero.toMutableList()
                                item.tokens.forEachIndexed { offset, token ->
                                    val r = if (item.horizontal) item.fila else item.fila + offset
                                    val c = if (item.horizontal) item.col + offset else item.col
                                    if (r in 0..14 && c in 0..14) {
                                        nuevoTablero[r * 15 + c] = token.uppercase()
                                    }
                                }
                                onActualizarPartida(partida.copy(tablero = nuevoTablero))
                                resultados = emptyList()
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (item.esBingo) Color(0xFFFFF3CD) else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = item.palabra.uppercase() + extraBingo,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "F${item.fila + 1} - C${item.col + 1} $flecha (tocá para colocar)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${item.puntos} pts",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    if (celdaSeleccionada != null) {
        val idx = celdaSeleccionada!!
        val filaInicio = idx / 15
        val colInicio = idx % 15

        AlertDialog(
            onDismissRequest = { celdaSeleccionada = null },
            title = { Text("Desde F${filaInicio + 1} - C${colInicio + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textoPalabra,
                        onValueChange = { textoPalabra = it },
                        label = { Text("Palabra (ej: CASA, (CH)ICO, C?SA)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Usá ? o * para comodines. Para fichas dobles usá (ch), (ll) o (rr).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = direccionHorizontal,
                            onClick = { direccionHorizontal = true },
                            label = { Text("→ Derecha") },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = !direccionHorizontal,
                            onClick = { direccionHorizontal = false },
                            label = { Text("↓ Abajo") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val nuevoTablero = partida.tablero.toMutableList()
                        val tokens = tokenizarInputConParentesis(textoPalabra)
                        tokens.forEachIndexed { offset, token ->
                            val r = if (direccionHorizontal) filaInicio else filaInicio + offset
                            val c = if (direccionHorizontal) colInicio + offset else colInicio
                            if (r in 0..14 && c in 0..14) {
                                nuevoTablero[r * 15 + c] = if (token == "?") "?" else token.uppercase()
                            }
                        }
                        onActualizarPartida(partida.copy(tablero = nuevoTablero))
                        celdaSeleccionada = null
                    }
                ) {
                    Text("Colocar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val nuevoTablero = partida.tablero.toMutableList()
                        nuevoTablero[idx] = ""
                        onActualizarPartida(partida.copy(tablero = nuevoTablero))
                        celdaSeleccionada = null
                    }
                ) {
                    Text("Borrar celda")
                }
            }
        )
    }
}

@Composable
fun TableroScrabble15x15(
    tablero: List<String>,
    celdaSeleccionada: Int?,
    onCeldaClick: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .border(1.dp, Color.DarkGray)
    ) {
        for (fila in 0 until 15) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (col in 0 until 15) {
                    val idx = fila * 15 + col
                    val letra = tablero[idx]
                    val tipo = obtenerTipoCasilla(fila, col)
                    val colorFondo = when {
                        letra == "?" -> Color(0xFFD6EAF8)
                        letra.isNotEmpty() -> Color(0xFFF5E6C4)
                        else -> colorDeCasilla(tipo)
                    }
                    val bordeColor = if (celdaSeleccionada == idx) Color.Black else Color.White

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(colorFondo, RoundedCornerShape(1.dp))
                            .border(0.5.dp, bordeColor)
                            .clickable { onCeldaClick(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (letra.isNotEmpty()) {
                            Text(
                                text = letra,
                                fontSize = if (letra.length > 1) 8.sp else 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (letra == "?") Color(0xFF154360) else Color.Black
                            )
                        } else if (tipo.isNotEmpty()) {
                            Text(
                                text = tipo,
                                fontSize = 7.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

fun obtenerTipoCasilla(fila: Int, col: Int): String {
    if (fila == 7 && col == 7) return "★"
    val r = minOf(fila, 14 - fila)
    val c = minOf(col, 14 - col)
    val a = minOf(r, c)
    val b = maxOf(r, c)
    return when {
        (a == 0 && b == 0) || (a == 0 && b == 7) -> "TP"
        (a == b && a in 1..4) -> "DP"
        (a == 1 && b == 5) || (a == 5 && b == 5) -> "TL"
        (a == 0 && b == 3) || (a == 2 && b == 6) || (a == 3 && b == 7) || (a == 6 && b == 6) -> "DL"
        else -> ""
    }
}

fun colorDeCasilla(tipo: String): Color = when (tipo) {
    "TP" -> Color(0xFFD32F2F)
    "DP" -> Color(0xFFEC7063)
    "TL" -> Color(0xFF1976D2)
    "DL" -> Color(0xFF64B5F6)
    "★" -> Color(0xFFF39C12)
    else -> Color(0xFFE8F0E8)
}

fun tokenizarInputConParentesis(input: String): List<String> {
    val limpio = input.lowercase().replace(" ", "")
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

fun valorFicha(ficha: String): Int = when (ficha) {
    "a", "e", "o", "i", "s", "n", "l", "r", "u", "t" -> 1
    "d", "g" -> 2
    "c", "b", "m", "p" -> 3
    "h", "f", "v", "y" -> 4
    "ch", "q" -> 5
    "j", "ll", "ñ", "rr", "x" -> 8
    "z" -> 10
    else -> 0
}

/**
 * Calcula los puntos REALES de la jugada en el tablero:
 * - Aplica DL, TL, DP, TP y ★ solo sobre las fichas nuevas.
 * - Suma +50 si se usaron 7 o más fichas nuevas (Bingo/Scrabble).
 */
fun calcularPuntosConTablero(
    tablero: List<String>,
    tokens: List<String>,
    filaInicio: Int,
    colInicio: Int,
    horizontal: Boolean
): Pair<Int, Boolean> {
    var suma = 0
    var multPalabra = 1
    var fichasNuevas = 0

    for (i in tokens.indices) {
        val r = if (horizontal) filaInicio else filaInicio + i
        val c = if (horizontal) colInicio + i else colInicio
        val yaOcupada = tablero[r * 15 + c].isNotEmpty()
        var ptsLetra = valorFicha(tokens[i])

        if (!yaOcupada) {
            fichasNuevas++
            when (obtenerTipoCasilla(r, c)) {
                "DL" -> ptsLetra *= 2
                "TL" -> ptsLetra *= 3
                "DP", "★" -> multPalabra *= 2
                "TP" -> multPalabra *= 3
            }
        }
        suma += ptsLetra
    }

    var total = suma * multPalabra
    val esBingo = fichasNuevas >= 7
    if (esBingo) {
        total += 50
    }
    return total to esBingo
}

/**
 * Busca las MEJORES jugadas por puntuación real en todo el tablero,
 * sin cortar la búsqueda antes de revisar las palabras largas.
 */
fun buscarMejoresJugadas(
    indicePorLargo: Map<Int, List<PalabraIndexada>>,
    tablero: List<String>,
    fichasRaw: String
): List<ResultadoPalabra> {
    val fichasUsuario = tokenizarInputConParentesis(fichasRaw)
    val comodines = fichasUsuario.count { it == "?" }
    val conteoAtril = mutableMapOf<String, Int>()
    for (f in fichasUsuario) {
        if (f != "?") {
            conteoAtril[f] = (conteoAtril[f] ?: 0) + 1
        }
    }

    val tableroVacio = tablero.all { it.isEmpty() }
    val mejores = ArrayList<ResultadoPalabra>(500)
    val vistas = HashSet<String>()

    if (tableroVacio) {
        val maxLargo = (fichasUsuario.size).coerceAtMost(15)
        for (largo in maxLargo downTo 2) {
            val grupo = indicePorLargo[largo] ?: continue
            for (p in grupo) {
                if (puedeFormarse(p.tokens, conteoAtril, comodines)) {
                    // Probamos las distintas posiciones horizontales que cubren el centro (7,7)
                    val minCol = (7 - p.tokens.size + 1).coerceAtLeast(0)
                    val maxCol = 7.coerceAtMost(15 - p.tokens.size)
                    var mejorPts = -1
                    var mejorCol = minCol
                    var mejorBingo = false
                    for (col in minCol..maxCol) {
                        val (pts, bingo) = calcularPuntosConTablero(tablero, p.tokens, 7, col, true)
                        if (pts > mejorPts) {
                            mejorPts = pts
                            mejorCol = col
                            mejorBingo = bingo
                        }
                    }
                    mejores.add(
                        ResultadoPalabra(
                            palabra = p.texto,
                            tokens = p.tokens,
                            puntos = mejorPts,
                            fila = 7,
                            col = mejorCol,
                            horizontal = true,
                            esBingo = mejorBingo
                        )
                    )
                }
            }
        }
    } else {
        val anclasPorLetra = mutableMapOf<String, MutableList<Pair<Int, Int>>>()
        for (r in 0..14) {
            for (c in 0..14) {
                val t = tablero[r * 15 + c].lowercase()
                if (t.isNotEmpty() && t != "?") {
                    anclasPorLetra.getOrPut(t) { mutableListOf() }.add(r to c)
                }
            }
        }

        // Revisamos de la más larga a la más corta para priorizar bingos y jugadas grandes
        val maxLargo = (fichasUsuario.size + 1).coerceAtMost(15)
        for (largo in maxLargo downTo 2) {
            val grupo = indicePorLargo[largo] ?: continue
            for (p in grupo) {
                val tokens = p.tokens

                for (pos in tokens.indices) {
                    val letraAncla = tokens[pos]
                    val posicionesAncla = anclasPorLetra[letraAncla] ?: continue

                    val sinAncla = tokens.toMutableList()
                    sinAncla.removeAt(pos)
                    if (!puedeFormarse(sinAncla, conteoAtril, comodines)) continue

                    for ((ar, ac) in posicionesAncla) {
                        // HORIZONTAL (→)
                        val colH = ac - pos
                        if (cabeEnTablero(tablero, tokens, ar, colH, horizontal = true)) {
                            val clave = "${p.texto}-$ar-$colH-H"
                            if (vistas.add(clave)) {
                                val (pts, bingo) = calcularPuntosConTablero(tablero, tokens, ar, colH, true)
                                mejores.add(
                                    ResultadoPalabra(
                                        palabra = p.texto,
                                        tokens = tokens,
                                        puntos = pts,
                                        fila = ar,
                                        col = colH,
                                        horizontal = true,
                                        esBingo = bingo
                                    )
                                )
                            }
                        }

                        // VERTICAL (↓)
                        val filaV = ar - pos
                        if (cabeEnTablero(tablero, tokens, filaV, ac, horizontal = false)) {
                            val clave = "${p.texto}-$filaV-$ac-V"
                            if (vistas.add(clave)) {
                                val (pts, bingo) = calcularPuntosConTablero(tablero, tokens, filaV, ac, false)
                                mejores.add(
                                    ResultadoPalabra(
                                        palabra = p.texto,
                                        tokens = tokens,
                                        puntos = pts,
                                        fila = filaV,
                                        col = ac,
                                        horizontal = false,
                                        esBingo = bingo
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    return mejores.sortedWith(
        compareByDescending<ResultadoPalabra> { it.puntos }
            .thenByDescending { it.palabra.length }
            .thenBy { it.palabra }
    ).take(150)
}

fun cabeEnTablero(
    tablero: List<String>,
    tokens: List<String>,
    filaInicio: Int,
    colInicio: Int,
    horizontal: Boolean
): Boolean {
    val len = tokens.size
    if (horizontal) {
        if (filaInicio !in 0..14 || colInicio < 0 || colInicio + len > 15) return false
        if (colInicio > 0 && tablero[filaInicio * 15 + (colInicio - 1)].isNotEmpty()) return false
        if (colInicio + len < 15 && tablero[filaInicio * 15 + (colInicio + len)].isNotEmpty()) return false
    } else {
        if (colInicio !in 0..14 || filaInicio < 0 || filaInicio + len > 15) return false
        if (filaInicio > 0 && tablero[(filaInicio - 1) * 15 + colInicio].isNotEmpty()) return false
        if (filaInicio + len < 15 && tablero[(filaInicio + len) * 15 + colInicio].isNotEmpty()) return false
    }

    var pusoNueva = false
    for (i in tokens.indices) {
        val r = if (horizontal) filaInicio else filaInicio + i
        val c = if (horizontal) colInicio + i else colInicio
        val actual = tablero[r * 15 + c].lowercase()
        if (actual.isEmpty()) {
            pusoNueva = true
            if (horizontal) {
                if (r > 0 && tablero[(r - 1) * 15 + c].isNotEmpty()) return false
                if (r < 14 && tablero[(r + 1) * 15 + c].isNotEmpty()) return false
            } else {
                if (c > 0 && tablero[r * 15 + (c - 1)].isNotEmpty()) return false
                if (c < 14 && tablero[r * 15 + (c + 1)].isNotEmpty()) return false
            }
        } else if (actual != tokens[i]) {
            return false
        }
    }
    return pusoNueva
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
    return tokens.sumOf { ficha -> valorFicha(ficha) }
}

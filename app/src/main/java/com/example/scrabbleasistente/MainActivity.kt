package com.example.scrabbleasistente

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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

data class Partida(
    val id: String = UUID.randomUUID().toString(),
    val nombreOponente: String,
    val tablero: List<String> = List(225) { "" },
    val misFichas: String = "",
    val misPuntos: Int = 0,
    val puntosOponente: Int = 0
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

data class PalabraEnTablero(
    val filaInicio: Int,
    val colInicio: Int,
    val horizontal: Boolean,
    val longitud: Int,
    val textoActual: String
)

// ============================================================================
// PERSISTENCIA EN SHARED PREFERENCES
// ============================================================================
private const val PREFS_NAME = "scrabble_asistente_prefs"
private const val KEY_PARTIDAS = "partidas_json"

fun guardarPartidas(context: Context, partidas: List<Partida>) {
    val array = JSONArray()
    for (p in partidas) {
        val obj = JSONObject()
        obj.put("id", p.id)
        obj.put("nombreOponente", p.nombreOponente)
        obj.put("misFichas", p.misFichas)
        obj.put("misPuntos", p.misPuntos)
        obj.put("puntosOponente", p.puntosOponente)
        val tableroArr = JSONArray()
        for (celda in p.tablero) tableroArr.put(celda)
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
                if (tableroArr != null && idx < tableroArr.length()) tableroArr.optString(idx, "") else ""
            }
            lista.add(
                Partida(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    nombreOponente = obj.optString("nombreOponente", "Oponente"),
                    tablero = tablero,
                    misFichas = obj.optString("misFichas", ""),
                    misPuntos = obj.optInt("misPuntos", 0),
                    puntosOponente = obj.optInt("puntosOponente", 0)
                )
            )
        }
        lista
    } catch (e: Exception) {
        emptyList()
    }
}

// ============================================================================
// MOTOR ULTRA RÁPIDO CON INTARRAY(30) + SACO ESPAÑOL
// ============================================================================
// 0..25: a..z | 26: ñ | 27: ch | 28: ll | 29: rr
private const val NUM_FICHAS = 30

// Distribución oficial del Scrabble en español (100 fichas)
val SACO_ESPANOL = listOf(
    "A" to 12, "E" to 12, "O" to 9, "I" to 6, "S" to 6,
    "N" to 5, "L" to 4, "R" to 5, "U" to 5, "T" to 4,
    "D" to 5, "G" to 2, "C" to 4, "B" to 2, "M" to 2,
    "P" to 2, "H" to 2, "F" to 1, "V" to 1, "Y" to 1,
    "CH" to 1, "Q" to 1, "J" to 1, "LL" to 1, "Ñ" to 1,
    "RR" to 1, "X" to 1, "Z" to 1, "?" to 2
)

fun fichaAIndice(ficha: String): Int {
    if (ficha.length == 1) {
        val c = ficha[0]
        if (c in 'a'..'z') return c - 'a'
        if (c == 'ñ') return 26
        return -1
    }
    return when (ficha) {
        "ch" -> 27
        "ll" -> 28
        "rr" -> 29
        else -> -1
    }
}

fun valorFichaIndice(idx: Int): Int = when (idx) {
    0, 4, 14, 8, 18, 13, 11, 17, 20, 19 -> 1 // a,e,o,i,s,n,l,r,u,t
    3, 6 -> 2                                 // d,g
    2, 1, 12, 15 -> 3                         // c,b,m,p
    7, 5, 21, 24 -> 4                         // h,f,v,y
    27, 16 -> 5                               // ch,q
    9, 28, 26, 29, 23 -> 8                    // j,ll,ñ,rr,x
    25 -> 10                                  // z
    else -> 0
}

/**
 * Tokeniza la palabra respetando si queremos tratar ch/ll/rr como ficha doble
 * (usarDobles = true) o como dos letras separadas (usarDobles = false).
 */
fun palabraATokensInt(
    palabra: String,
    out: IntArray,
    usarDobles: Boolean = true
): Int {
    var len = 0
    var i = 0
    val n = palabra.length
    while (i < n && len < out.size) {
        val c = palabra[i]
        if (usarDobles && i + 1 < n) {
            val c2 = palabra[i + 1]
            if (c == 'c' && c2 == 'h') { out[len++] = 27; i += 2; continue }
            if (c == 'l' && c2 == 'l') { out[len++] = 28; i += 2; continue }
            if (c == 'r' && c2 == 'r') { out[len++] = 29; i += 2; continue }
        }
        val idx = when {
            c in 'a'..'z' -> c - 'a'
            c == 'ñ' -> 26
            else -> -1
        }
        if (idx == -1) return -1
        out[len++] = idx
        i++
    }
    return len
}

fun indiceAFicha(idx: Int): String = when (idx) {
    in 0..25 -> ('a' + idx).toString()
    26 -> "ñ"
    27 -> "ch"
    28 -> "ll"
    29 -> "rr"
    else -> ""
}

// ============================================================================
// UI PRINCIPAL + SPLASH CON IDENTIDAD
// ============================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScrabbleAsistenteApp(assets: android.content.res.AssetManager) {
    val context = LocalContext.current
    var diccPorLargo by remember { mutableStateOf<Array<ArrayList<String>>?>(null) }
    var setPalabras by remember { mutableStateOf<HashSet<String>?>(null) }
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
                val grupos = Array(16) { ArrayList<String>() }
                val conjunto = HashSet<String>(700000)
                var contador = 0
                assets.open("diccionario.txt").use { inputStream ->
                    BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 65536).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val limpia = line!!.trim().lowercase().replace("-", "ñ")
                            val l = limpia.length
                            if (l in 2..15) {
                                grupos[l].add(limpia)
                                conjunto.add(limpia)
                                contador++
                            }
                        }
                    }
                }
                diccPorLargo = grupos
                setPalabras = conjunto
                totalPalabras = contador
            } catch (e: Exception) {
                errorCarga = "No se encontró app/src/main/assets/diccionario.txt"
            } finally {
                cargandoDiccionario = false
            }
        }
    }

    if (cargandoDiccionario) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF102A2E))
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_scrabble),
                contentDescription = "ScrabbleAsistente - Web Dev Cecilia Rodriguez",
                modifier = Modifier.size(220.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            CircularProgressIndicator(
                color = Color(0xFFF39C12),
                strokeWidth = 3.dp,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Preparando diccionario...",
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    } else {
        val partidaActiva = partidas.find { it.id == partidaActivaId }

        if (partidaActiva == null) {
            PantallaListaPartidas(
                partidas = partidas,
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
                diccPorLargo = diccPorLargo,
                setPalabras = setPalabras,
                onVolver = { partidaActivaId = null },
                onActualizarPartida = { actualizada ->
                    actualizarYGuardarPartidas(
                        partidas.map { if (it.id == actualizada.id) actualizada else it }
                    )
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaListaPartidas(
    partidas: List<Partida>,
    totalPalabras: Int,
    errorCarga: String?,
    onCrearPartida: (String) -> Unit,
    onAbrirPartida: (String) -> Unit,
    onEliminarPartida: (String) -> Unit
) {
    var mostrarDialogo by remember { mutableStateOf(false) }
    var nombreNuevoOponente by remember { mutableStateOf("") }

    Scaffold(
        topBar = { TopAppBar(title = { Text("ScrabbleAsistente", fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { mostrarDialogo = true },
                icon = { Icon(Icons.Default.Add, contentDescription = "Nueva partida") },
                text = { Text("Nueva partida") }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (errorCarga != null) {
                Text(errorCarga, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            } else {
                Text("Diccionario listo: $totalPalabras palabras", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (partidas.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "No tenés partidas todavía.\nTocá \"Nueva partida\" para crear una.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text("Tus partidas", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(partidas, key = { it.id }) { partida ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onAbrirPartida(partida.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("vs. ${partida.nombreOponente}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    val fichasEnTablero = partida.tablero.count { it.isNotEmpty() }
                                    Text(
                                        "${partida.misPuntos} - ${partida.puntosOponente} pts · $fichasEnTablero fichas",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onEliminarPartida(partida.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Web Dev Cecilia Rodriguez",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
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
                Button(onClick = {
                    if (nombreNuevoOponente.isNotBlank()) {
                        onCrearPartida(nombreNuevoOponente)
                        nombreNuevoOponente = ""
                        mostrarDialogo = false
                    }
                }) { Text("Crear") }
            },
            dismissButton = { TextButton(onClick = { mostrarDialogo = false }) { Text("Cancelar") } }
        )
    }
}

fun detectarPalabraEnCelda(tablero: List<String>, idx: Int): PalabraEnTablero {
    val fila = idx / 15
    val col = idx % 15
    if (tablero[idx].isEmpty()) return PalabraEnTablero(fila, col, true, 0, "")

    var cMin = col
    while (cMin > 0 && tablero[fila * 15 + (cMin - 1)].isNotEmpty()) cMin--
    var cMax = col
    while (cMax < 14 && tablero[fila * 15 + (cMax + 1)].isNotEmpty()) cMax++
    val lenH = cMax - cMin + 1

    var rMin = fila
    while (rMin > 0 && tablero[(rMin - 1) * 15 + col].isNotEmpty()) rMin--
    var rMax = fila
    while (rMax < 14 && tablero[(rMax + 1) * 15 + col].isNotEmpty()) rMax++
    val lenV = rMax - rMin + 1

    val usarHorizontal = lenH >= lenV
    val sb = StringBuilder()
    if (usarHorizontal) {
        for (c in cMin..cMax) {
            val t = tablero[fila * 15 + c]
            sb.append(if (t.length > 1) "($t)" else t)
        }
        return PalabraEnTablero(fila, cMin, true, lenH, sb.toString())
    } else {
        for (r in rMin..rMax) {
            val t = tablero[r * 15 + col]
            sb.append(if (t.length > 1) "($t)" else t)
        }
        return PalabraEnTablero(rMin, col, false, lenV, sb.toString())
    }
}

/**
 * Escáner calibrado para capturas de Scrabble GO:
 * - Recorta el cuadrado 15x15 centrado a lo ancho.
 * - Descarta el encabezado (puntajes/avatares) y el atril inferior.
 * - Filtra multiplicadores (DL, TL, DP, TP, 2L, 3L, DW, TW, etc.).
 * - Quita numeritos de puntaje pegados a las letras (ej: "A1" -> "A").
 */
fun escanearCapturaTablero(
    context: Context,
    uri: Uri,
    onResult: (List<String>, String) -> Unit
) {
    try {
        val image = InputImage.fromFilePath(context, uri)
        val imgAncho = image.width.toFloat().coerceAtLeast(1f)
        val imgAlto = image.height.toFloat().coerceAtLeast(1f)

        // Medidas exactas calibradas para Scrabble GO en español (con banner y encabezado)
        val margenLateral = imgAncho * 0.01f
        val ladoTablero = imgAncho - (margenLateral * 2f)

        val yMinTablero = imgAlto * 0.41f
        val yMaxTablero = (yMinTablero + ladoTablero).coerceAtMost(imgAlto * 0.845f)
        val altoReal = (yMaxTablero - yMinTablero).coerceAtLeast(1f)

        // Incluye tanto los multiplicadores en español (PT, PD, LT, LD) como en inglés
        val ignorar = setOf(
            "PT", "PD", "LT", "LD",
            "TP", "DP", "TL", "DL",
            "DW", "TW", "2L", "3L", "2P", "3P", "2W", "3W",
            "PTS", "X2", "X3"
        )

        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val nuevoTablero = MutableList(225) { "" }
                var colocadas = 0

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        for (element in line.elements) {
                            val box = element.boundingBox ?: continue
                            val cy = box.centerY().toFloat()
                            val cx = box.centerX().toFloat()

                            // Descartar todo lo que esté fuera del cuadrado 15x15
                            if (cy < yMinTablero || cy > yMaxTablero) continue
                            if (cx < margenLateral || cx > imgAncho - margenLateral) continue

                            val raw = element.text.trim().uppercase()
                            if (raw in ignorar) continue

                            // Quitar números de puntaje pegados (ej: "A1" -> "A", "Z10" -> "Z")
                            val soloLetras = raw.filter { it.isLetter() || it == 'Ñ' }
                            if (soloLetras.isEmpty() || soloLetras in ignorar) continue

                            val fila = (((cy - yMinTablero) / altoReal) * 15f)
                                .toInt()
                                .coerceIn(0, 14)

                            if (soloLetras.length == 1 || soloLetras in setOf("CH", "LL", "RR")) {
                                val col = (((cx - margenLateral) / ladoTablero) * 15f)
                                    .toInt()
                                    .coerceIn(0, 14)
                                val idx = fila * 15 + col
                                if (nuevoTablero[idx].isEmpty()) {
                                    nuevoTablero[idx] = soloLetras
                                    colocadas++
                                }
                            } else {
                                // Si leyó una palabra junta, repartir letra por letra
                                val anchoPaso = box.width().toFloat() / soloLetras.length
                                soloLetras.forEachIndexed { i, ch ->
                                    val cxLetra = box.left + (i + 0.5f) * anchoPaso
                                    val col = (((cxLetra - margenLateral) / ladoTablero) * 15f)
                                        .toInt()
                                        .coerceIn(0, 14)
                                    val idx = fila * 15 + col
                                    if (nuevoTablero[idx].isEmpty()) {
                                        nuevoTablero[idx] = ch.toString()
                                        colocadas++
                                    }
                                }
                            }
                        }
                    }
                }

                if (colocadas == 0) {
                    onResult(emptyList(), "No se detectaron fichas en el tablero.")
                } else {
                    onResult(nuevoTablero, "Se importaron $colocadas fichas del tablero.")
                }
            }
            .addOnFailureListener {
                onResult(emptyList(), "Error al leer la captura: ${it.message}")
            }
    } catch (e: Exception) {
        onResult(emptyList(), "No se pudo abrir la captura.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PantallaTablero(
    partida: Partida,
    diccPorLargo: Array<ArrayList<String>>?,
    setPalabras: HashSet<String>?,
    onVolver: () -> Unit,
    onActualizarPartida: (Partida) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var celdaSeleccionada by remember { mutableStateOf<Int?>(null) }
    var palabraEditando by remember { mutableStateOf<PalabraEnTablero?>(null) }
    var textoPalabra by remember { mutableStateOf("") }
    var direccionHorizontal by remember { mutableStateOf(true) }
    var resultados by remember { mutableStateOf<List<ResultadoPalabra>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }

    var historialTableros by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var mostrarSaco by remember { mutableStateOf(false) }
    var mostrarValidador by remember { mutableStateOf(false) }
    var mostrarMarcador by remember { mutableStateOf(false) }
    var mensajeScanner by remember { mutableStateOf<String?>(null) }

    fun guardarYCambiarTablero(nuevoTablero: List<String>, sumarMisPuntos: Int = 0) {
        historialTableros = historialTableros + listOf(partida.tablero)
        onActualizarPartida(
            partida.copy(
                tablero = nuevoTablero,
                misPuntos = partida.misPuntos + sumarMisPuntos
            )
        )
    }

    val selectorCaptura = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            mensajeScanner = "Escaneando tablero..."
            escanearCapturaTablero(context, uri) { nuevoTablero, msg ->
                if (nuevoTablero.isNotEmpty()) {
                    guardarYCambiarTablero(nuevoTablero)
                }
                mensajeScanner = msg
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("vs. ${partida.nombreOponente}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            "Vos: ${partida.misPuntos} pts  ·  ${partida.nombreOponente}: ${partida.puntosOponente} pts",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { mostrarMarcador = true }
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                actions = {
                    TextButton(onClick = { mostrarMarcador = true }) { Text("Pts") }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = { selectorCaptura.launch("image/*") },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) { Text("Escanear", fontSize = 11.sp) }

                OutlinedButton(
                    onClick = { mostrarSaco = true },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) { Text("Saco", fontSize = 11.sp) }

                OutlinedButton(
                    onClick = { mostrarValidador = true },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) { Text("Validar", fontSize = 11.sp) }

                OutlinedButton(
                    onClick = {
                        if (historialTableros.isNotEmpty()) {
                            val anterior = historialTableros.last()
                            historialTableros = historialTableros.dropLast(1)
                            onActualizarPartida(partida.copy(tablero = anterior))
                        }
                    },
                    enabled = historialTableros.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) { Text("Deshacer", fontSize = 11.sp) }
            }

            if (mensajeScanner != null) {
                Text(
                    mensajeScanner!!,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            TableroScrabble15x15(
                tablero = partida.tablero,
                celdaSeleccionada = celdaSeleccionada,
                onCeldaClick = { index ->
                    val detectada = detectarPalabraEnCelda(partida.tablero, index)
                    celdaSeleccionada = index
                    palabraEditando = detectada
                    textoPalabra = detectada.textoActual
                    direccionHorizontal = detectada.horizontal
                }
            )

            Spacer(modifier = Modifier.height(6.dp))

            OutlinedTextField(
                value = partida.misFichas,
                onValueChange = { nuevas -> onActualizarPartida(partida.copy(misFichas = nuevas)) },
                label = { Text("Tus fichas (ej: a(ch)e(ll)o o ? comodín)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    if (partida.misFichas.isBlank() || diccPorLargo == null || setPalabras == null) return@Button
                    buscando = true
                    scope.launch(Dispatchers.Default) {
                        val encontradas = buscarMejoresJugadasRapido(
                            diccPorLargo = diccPorLargo,
                            setPalabras = setPalabras,
                            tablero = partida.tablero,
                            fichasRaw = partida.misFichas
                        )
                        withContext(Dispatchers.Main) {
                            resultados = encontradas
                            buscando = false
                        }
                    }
                },
                enabled = !buscando,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (buscando) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Buscando...")
                } else {
                    Text("Buscar mejores jugadas")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text("Mejores jugadas: ${resultados.size} (tocá una para colocarla)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

            Spacer(modifier = Modifier.height(4.dp))

            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(resultados) { item ->
                    val flecha = if (item.horizontal) "→" else "↓"
                    val extraBingo = if (item.esBingo) " · ¡BINGO +50!" else ""
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable {
                            val nuevoTablero = partida.tablero.toMutableList()
                            item.tokens.forEachIndexed { offset, token ->
                                val r = if (item.horizontal) item.fila else item.fila + offset
                                val c = if (item.horizontal) item.col + offset else item.col
                                if (r in 0..14 && c in 0..14) {
                                    nuevoTablero[r * 15 + c] = token.uppercase()
                                }
                            }
                            guardarYCambiarTablero(nuevoTablero, item.puntos)
                            resultados = emptyList()
                        },
                        colors = CardDefaults.cardColors(
                            containerColor = if (item.esBingo) Color(0xFFFFF3CD) else MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(item.palabra.uppercase() + extraBingo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text("F${item.fila + 1} - C${item.col + 1} $flecha (tocá para colocar)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${item.puntos} pts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (celdaSeleccionada != null && palabraEditando != null) {
        val info = palabraEditando!!
        AlertDialog(
            onDismissRequest = { celdaSeleccionada = null; palabraEditando = null },
            title = {
                Text(
                    if (info.longitud > 0) "Editar palabra (F${info.filaInicio + 1}-C${info.colInicio + 1})"
                    else "Desde F${info.filaInicio + 1} - C${info.colInicio + 1}"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textoPalabra,
                        onValueChange = { textoPalabra = it },
                        label = { Text("Escribí o borrá como un mensaje") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Usá ? o * para comodines. Para fichas dobles usá (ch), (ll) o (rr).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = direccionHorizontal, onClick = { direccionHorizontal = true }, label = { Text("→ Derecha") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = !direccionHorizontal, onClick = { direccionHorizontal = false }, label = { Text("↓ Abajo") }, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val nuevoTablero = partida.tablero.toMutableList()
                    if (info.longitud > 0) {
                        for (offset in 0 until info.longitud) {
                            val r = if (info.horizontal) info.filaInicio else info.filaInicio + offset
                            val c = if (info.horizontal) info.colInicio + offset else info.colInicio
                            if (r in 0..14 && c in 0..14) nuevoTablero[r * 15 + c] = ""
                        }
                    }
                    val tokens = tokenizarInputConParentesis(textoPalabra)
                    tokens.forEachIndexed { offset, token ->
                        val r = if (direccionHorizontal) info.filaInicio else info.filaInicio + offset
                        val c = if (direccionHorizontal) info.colInicio + offset else info.colInicio
                        if (r in 0..14 && c in 0..14) {
                            nuevoTablero[r * 15 + c] = if (token == "?") "?" else token.uppercase()
                        }
                    }
                    guardarYCambiarTablero(nuevoTablero)
                    celdaSeleccionada = null
                    palabraEditando = null
                }) { Text("Guardar") }
            },
            dismissButton = {
                if (info.longitud > 0) {
                    TextButton(onClick = {
                        val nuevoTablero = partida.tablero.toMutableList()
                        for (offset in 0 until info.longitud) {
                            val r = if (info.horizontal) info.filaInicio else info.filaInicio + offset
                            val c = if (info.horizontal) info.colInicio + offset else info.colInicio
                            if (r in 0..14 && c in 0..14) nuevoTablero[r * 15 + c] = ""
                        }
                        guardarYCambiarTablero(nuevoTablero)
                        celdaSeleccionada = null
                        palabraEditando = null
                    }) { Text("Borrar todo") }
                } else {
                    TextButton(onClick = { celdaSeleccionada = null; palabraEditando = null }) { Text("Cancelar") }
                }
            }
        )
    }

    if (mostrarSaco) {
        val usadas = mutableMapOf<String, Int>()
        partida.tablero.forEach { t ->
            if (t.isNotEmpty()) {
                val k = t.uppercase()
                usadas[k] = (usadas[k] ?: 0) + 1
            }
        }
        tokenizarInputConParentesis(partida.misFichas).forEach { t ->
            val k = t.uppercase()
            usadas[k] = (usadas[k] ?: 0) + 1
        }
        val totalRestantes = SACO_ESPANOL.sumOf { (letra, total) ->
            (total - (usadas[letra] ?: 0)).coerceAtLeast(0)
        }

        AlertDialog(
            onDismissRequest = { mostrarSaco = false },
            title = { Text("Saco de fichas ($totalRestantes quedan)") },
            text = {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    modifier = Modifier.height(260.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(SACO_ESPANOL) { (letra, total) ->
                        val quedan = (total - (usadas[letra] ?: 0)).coerceAtLeast(0)
                        Box(
                            modifier = Modifier
                                .background(
                                    if (quedan == 0) Color.LightGray else Color(0xFFF5E6C4),
                                    RoundedCornerShape(4.dp)
                                )
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(letra, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color.Black)
                                Text("$quedan/$total", fontSize = 10.sp, color = if (quedan == 0) Color.Red else Color.DarkGray)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { mostrarSaco = false }) { Text("Cerrar") } }
        )
    }

    if (mostrarValidador) {
        var consulta by remember { mutableStateOf("") }
        val limpia = consulta.trim().lowercase().replace("-", "ñ")
        val existe = if (limpia.length >= 2 && setPalabras != null) setPalabras.contains(limpia) else null

        AlertDialog(
            onDismissRequest = { mostrarValidador = false },
            title = { Text("Validar palabra") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = consulta,
                        onValueChange = { consulta = it },
                        label = { Text("Escribí una palabra") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (existe == true) {
                        Text("✓ ¡SÍ existe en el diccionario!", color = Color(0xFF2E7D32), fontWeight = FontWeight.Bold)
                    } else if (existe == false) {
                        Text("✗ No está en el diccionario.", color = Color(0xFFC62828), fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { mostrarValidador = false }) { Text("Cerrar") } }
        )
    }

    if (mostrarMarcador) {
        var ptsMiosStr by remember { mutableStateOf(partida.misPuntos.toString()) }
        var ptsOpStr by remember { mutableStateOf(partida.puntosOponente.toString()) }

        AlertDialog(
            onDismissRequest = { mostrarMarcador = false },
            title = { Text("Marcador de la partida") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ptsMiosStr,
                        onValueChange = { ptsMiosStr = it.filter { c -> c.isDigit() } },
                        label = { Text("Tus puntos") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = ptsOpStr,
                        onValueChange = { ptsOpStr = it.filter { c -> c.isDigit() } },
                        label = { Text("Puntos de ${partida.nombreOponente}") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onActualizarPartida(
                        partida.copy(
                            misPuntos = ptsMiosStr.toIntOrNull() ?: 0,
                            puntosOponente = ptsOpStr.toIntOrNull() ?: 0
                        )
                    )
                    mostrarMarcador = false
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { mostrarMarcador = false }) { Text("Cancelar") } }
        )
    }
}

@Composable
fun TableroScrabble15x15(tablero: List<String>, celdaSeleccionada: Int?, onCeldaClick: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().aspectRatio(1f).border(1.dp, Color.DarkGray)) {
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
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(colorFondo, RoundedCornerShape(1.dp))
                            .border(0.5.dp, if (celdaSeleccionada == idx) Color.Black else Color.White)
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
                if (contenido == "ch" || contenido == "ll" || contenido == "rr") fichas.add(contenido)
                else contenido.forEach { fichas.add(it.toString()) }
                i = cierre + 1
                continue
            }
        }
        val c = limpio[i]
        if (c == '*' || c == '?') fichas.add("?")
        else if (c.isLetter()) fichas.add(c.toString())
        i++
    }
    return fichas
}

fun validarYCalcularJugada(
    tablero: List<String>,
    setPalabras: HashSet<String>,
    tokensInt: IntArray,
    len: Int,
    filaInicio: Int,
    colInicio: Int,
    horizontal: Boolean
): Pair<Int, Boolean>? {
    if (horizontal) {
        if (filaInicio !in 0..14 || colInicio < 0 || colInicio + len > 15) return null
        if (colInicio > 0 && tablero[filaInicio * 15 + (colInicio - 1)].isNotEmpty()) return null
        if (colInicio + len < 15 && tablero[filaInicio * 15 + (colInicio + len)].isNotEmpty()) return null
    } else {
        if (colInicio !in 0..14 || filaInicio < 0 || filaInicio + len > 15) return null
        if (filaInicio > 0 && tablero[(filaInicio - 1) * 15 + colInicio].isNotEmpty()) return null
        if (filaInicio + len < 15 && tablero[(filaInicio + len) * 15 + colInicio].isNotEmpty()) return null
    }

    var pusoNueva = false
    var sumaPrincipal = 0
    var multPrincipal = 1
    var fichasNuevas = 0
    var puntosCruces = 0
    val sbCruce = StringBuilder()

    for (i in 0 until len) {
        val r = if (horizontal) filaInicio else filaInicio + i
        val c = if (horizontal) colInicio + i else colInicio
        val actual = tablero[r * 15 + c]
        val fichaIdx = tokensInt[i]
        val ptsLetra = valorFichaIndice(fichaIdx)

        if (actual.isEmpty()) {
            pusoNueva = true
            fichasNuevas++
            var multLetra = 1
            var multPalabraCruce = 1
            when (obtenerTipoCasilla(r, c)) {
                "DL" -> multLetra = 2
                "TL" -> multLetra = 3
                "DP", "★" -> { multPrincipal *= 2; multPalabraCruce = 2 }
                "TP" -> { multPrincipal *= 3; multPalabraCruce = 3 }
            }
            sumaPrincipal += ptsLetra * multLetra

            val tieneAntes = if (horizontal) (r > 0 && tablero[(r - 1) * 15 + c].isNotEmpty())
            else (c > 0 && tablero[r * 15 + (c - 1)].isNotEmpty())
            val tieneDespues = if (horizontal) (r < 14 && tablero[(r + 1) * 15 + c].isNotEmpty())
            else (c < 14 && tablero[r * 15 + (c + 1)].isNotEmpty())

            if (tieneAntes || tieneDespues) {
                sbCruce.clear()
                var sumaCruce = ptsLetra * multLetra
                if (horizontal) {
                    var rMin = r
                    while (rMin > 0 && tablero[(rMin - 1) * 15 + c].isNotEmpty()) rMin--
                    var rMax = r
                    while (rMax < 14 && tablero[(rMax + 1) * 15 + c].isNotEmpty()) rMax++
                    for (rr in rMin..rMax) {
                        if (rr == r) sbCruce.append(indiceAFicha(fichaIdx))
                        else {
                            val t = tablero[rr * 15 + c].lowercase()
                            sbCruce.append(t)
                            sumaCruce += valorFichaIndice(fichaAIndice(t))
                        }
                    }
                } else {
                    var cMin = c
                    while (cMin > 0 && tablero[r * 15 + (cMin - 1)].isNotEmpty()) cMin--
                    var cMax = c
                    while (cMax < 14 && tablero[r * 15 + (cMax + 1)].isNotEmpty()) cMax++
                    for (cc in cMin..cMax) {
                        if (cc == c) sbCruce.append(indiceAFicha(fichaIdx))
                        else {
                            val t = tablero[r * 15 + cc].lowercase()
                            sbCruce.append(t)
                            sumaCruce += valorFichaIndice(fichaAIndice(t))
                        }
                    }
                }
                if (!setPalabras.contains(sbCruce.toString())) return null
                puntosCruces += sumaCruce * multPalabraCruce
            }
        } else {
            val actualIdx = fichaAIndice(actual.lowercase())
            if (actualIdx != fichaIdx) return null
            sumaPrincipal += ptsLetra
        }
    }

    if (!pusoNueva) return null
    val esBingo = fichasNuevas >= 7
    val total = (sumaPrincipal * multPrincipal) + puntosCruces + (if (esBingo) 50 else 0)
    return total to esBingo
}

fun puedeFormarseRapido(
    tokensInt: IntArray,
    len: Int,
    atril: IntArray,
    comodinesIniciales: Int,
    usados: IntArray,
    anclaPos: Int
): Boolean {
    for (i in 0 until NUM_FICHAS) usados[i] = 0
    var comodines = comodinesIniciales
    for (i in 0 until len) {
        if (i == anclaPos) continue
        val t = tokensInt[i]
        if (usados[t] < atril[t]) usados[t]++
        else if (comodines > 0) comodines--
        else return false
    }
    return true
}

fun buscarMejoresJugadasRapido(
    diccPorLargo: Array<ArrayList<String>>,
    setPalabras: HashSet<String>,
    tablero: List<String>,
    fichasRaw: String
): List<ResultadoPalabra> {
    val fichasUsuario = tokenizarInputConParentesis(fichasRaw)
    val atril = IntArray(NUM_FICHAS)
    var comodines = 0
    for (f in fichasUsuario) {
        if (f == "?") comodines++
        else {
            val idx = fichaAIndice(f)
            if (idx != -1) atril[idx]++
        }
    }

    val tieneDoblesEnJuego =
        atril[27] > 0 || atril[28] > 0 || atril[29] > 0 ||
        tablero.any { it.equals("ch", true) || it.equals("ll", true) || it.equals("rr", true) }
    val modos = if (tieneDoblesEnJuego) booleanArrayOf(true, false) else booleanArrayOf(false)

    val tableroVacio = tablero.all { it.isEmpty() }
    val mejores = ArrayList<ResultadoPalabra>(300)
    val vistas = HashSet<String>(1024)
    val tokensBuf = IntArray(15)
    val usadosBuf = IntArray(NUM_FICHAS)

    if (tableroVacio) {
        val maxLargo = (fichasUsuario.size + 3).coerceAtMost(15)
        for (largo in maxLargo downTo 2) {
            val lista = diccPorLargo[largo]
            for (i in 0 until lista.size) {
                val palabra = lista[i]
                for (modo in modos) {
                    val len = palabraATokensInt(palabra, tokensBuf, modo)
                    if (len < 2 || len > fichasUsuario.size) continue
                    if (!puedeFormarseRapido(tokensBuf, len, atril, comodines, usadosBuf, -1)) continue

                    val minCol = (7 - len + 1).coerceAtLeast(0)
                    val maxCol = 7.coerceAtMost(15 - len)
                    var mejorPts = -1
                    var mejorCol = minCol
                    var mejorBingo = false
                    for (col in minCol..maxCol) {
                        val res = validarYCalcularJugada(tablero, setPalabras, tokensBuf, len, 7, col, true)
                        if (res != null && res.first > mejorPts) {
                            mejorPts = res.first
                            mejorCol = col
                            mejorBingo = res.second
                        }
                    }
                    if (mejorPts > 0) {
                        val tokensStr = List(len) { indiceAFicha(tokensBuf[it]) }
                        mejores.add(ResultadoPalabra(palabra, tokensStr, mejorPts, 7, mejorCol, true, mejorBingo))
                    }
                }
            }
        }
    } else {
        val anclas = Array(NUM_FICHAS) { ArrayList<Int>() }
        for (r in 0..14) {
            for (c in 0..14) {
                val t = tablero[r * 15 + c].lowercase()
                if (t.isNotEmpty() && t != "?") {
                    val idx = fichaAIndice(t)
                    if (idx != -1) anclas[idx].add(r * 15 + c)
                }
            }
        }

        val maxLargo = (fichasUsuario.size + 4).coerceAtMost(15)
        for (largo in maxLargo downTo 2) {
            val lista = diccPorLargo[largo]
            for (w in 0 until lista.size) {
                val palabra = lista[w]
                for (modo in modos) {
                    val len = palabraATokensInt(palabra, tokensBuf, modo)
                    if (len < 2) continue

                    for (pos in 0 until len) {
                        val letraAncla = tokensBuf[pos]
                        val posAnclas = anclas[letraAncla]
                        if (posAnclas.isEmpty()) continue
                        if (!puedeFormarseRapido(tokensBuf, len, atril, comodines, usadosBuf, pos)) continue

                        for (k in 0 until posAnclas.size) {
                            val rc = posAnclas[k]
                            val ar = rc / 15
                            val ac = rc % 15

                            val colH = ac - pos
                            val resH = validarYCalcularJugada(tablero, setPalabras, tokensBuf, len, ar, colH, true)
                            if (resH != null) {
                                val clave = "$palabra-$ar-$colH-H-$modo"
                                if (vistas.add(clave)) {
                                    val tokensStr = List(len) { indiceAFicha(tokensBuf[it]) }
                                    mejores.add(ResultadoPalabra(palabra, tokensStr, resH.first, ar, colH, true, resH.second))
                                }
                            }

                            val filaV = ar - pos
                            val resV = validarYCalcularJugada(tablero, setPalabras, tokensBuf, len, filaV, ac, false)
                            if (resV != null) {
                                val clave = "$palabra-$filaV-$ac-V-$modo"
                                if (vistas.add(clave)) {
                                    val tokensStr = List(len) { indiceAFicha(tokensBuf[it]) }
                                    mejores.add(ResultadoPalabra(palabra, tokensStr, resV.first, filaV, ac, false, resV.second))
                                }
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

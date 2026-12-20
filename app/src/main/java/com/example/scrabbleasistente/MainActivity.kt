package com.example.scrabbleasistente

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import org.json.JSONArray
import org.json.JSONObject

private data class Game(
    val id: Long,
    val name: String,
    val board: List<String>,
    val rack: String
)

private val premium = mapOf(
    0 to "PT", 7 to "PT", 14 to "PT", 105 to "PT", 112 to "PT", 119 to "PT", 210 to "PT", 217 to "PT", 224 to "PT",
    16 to "PD", 28 to "PD", 32 to "PD", 42 to "PD", 48 to "PD", 56 to "PD", 64 to "PD", 70 to "PD",
    154 to "PD", 160 to "PD", 168 to "PD", 176 to "PD", 182 to "PD", 196 to "PD", 198 to "PD", 206 to "PD",
    20 to "LT", 24 to "LT", 76 to "LT", 80 to "LT", 84 to "LT", 88 to "LT",
    136 to "LT", 140 to "LT", 144 to "LT", 148 to "LT", 200 to "LT", 204 to "LT",
    3 to "LD", 11 to "LD", 36 to "LD", 38 to "LD", 45 to "LD", 52 to "LD", 60 to "LD",
    92 to "LD", 100 to "LD", 108 to "LD", 116 to "LD", 124 to "LD", 132 to "LD",
    172 to "LD", 180 to "LD", 188 to "LD", 213 to "LD", 221 to "LD"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ScrabbleApp() }
    }
}

@Composable
fun ScrabbleApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("games", 0) }
    var games by remember { mutableStateOf(loadGames(prefs.getString("data", "[]") ?: "[]")) }
    var currentId by remember { mutableStateOf<Long?>(null) }
    var newName by remember { mutableStateOf("") }
    var rack by remember { mutableStateOf("") }
    var selected by remember { mutableIntStateOf(-1) }
    var results by remember { mutableStateOf(listOf<String>()) }
    var showNew by remember { mutableStateOf(false) }

    fun save(list: List<Game>) {
        games = list
        prefs.edit().putString("data", encodeGames(list)).apply()
    }

    val game = games.firstOrNull { it.id == currentId }

    MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF176B45))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFFF5F6F4)) {
            if (game == null) {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text(
                        "SCRABBLE ASISTENTE",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF176B45)
                    )
                    Text("Tus partidas guardadas", color = Color.Gray)
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { showNew = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("＋ Nueva partida")
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn {
                        items(games, key = { it.id }) { item ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp)
                                    .clickable {
                                        currentId = item.id
                                        rack = item.rack
                                        selected = -1
                                        results = emptyList()
                                    }
                            ) {
                                Row(
                                    Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${item.board.count { it.isNotBlank() }} letras en el tablero",
                                            color = Color.Gray,
                                            fontSize = 12.sp
                                        )
                                    }
                                    Text("Abrir  ›", color = Color(0xFF176B45))
                                }
                            }
                        }
                    }
                    if (showNew) {
                        AlertDialog(
                            onDismissRequest = { showNew = false },
                            title = { Text("Nueva partida") },
                            text = {
                                OutlinedTextField(
                                    value = newName,
                                    onValueChange = { newName = it },
                                    label = { Text("Nombre de la partida") },
                                    singleLine = true
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    val n = newName.trim().ifBlank { "Partida ${games.size + 1}" }
                                    val g = Game(System.currentTimeMillis(), n, List(225) { "" }, "")
                                    save(games + g)
                                    currentId = g.id
                                    rack = ""
                                    selected = -1
                                    results = emptyList()
                                    newName = ""
                                    showNew = false
                                }) {
                                    Text("Crear")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showNew = false }) {
                                    Text("Cancelar")
                                }
                            }
                        )
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            currentId = null
                            selected = -1
                            results = emptyList()
                        }) {
                            Text("‹ Partidas")
                        }
                        Text(game.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    Text(
                        "Tocá una casilla para escribir o cambiar una letra.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color.LightGray)
                            .padding(2.dp)
                    ) {
                        for (r in 0 until 15) {
                            Row(Modifier.fillMaxWidth()) {
                                for (c in 0 until 15) {
                                    val i = r * 15 + c
                                    val letter = game.board[i]
                                    val p = premium[i] ?: ""
                                    val bg = when {
                                        letter.isNotEmpty() -> Color(0xFFFFE28A)
                                        p == "PT" -> Color(0xFFE72D79)
                                        p == "PD" -> Color(0xFFEF806D)
                                        p == "LT" -> Color(0xFF1685B1)
                                        p == "LD" -> Color(0xFF8CCBF0)
                                        else -> Color(0xFFE5E8EC)
                                    }
                                    val borderMod = if (selected == i) {
                                        Modifier.border(2.dp, Color(0xFF176B45), RoundedCornerShape(2.dp))
                                    } else {
                                        Modifier
                                    }
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(1.dp)
                                            .then(borderMod)
                                            .background(bg, RoundedCornerShape(2.dp))
                                            .clickable { selected = i },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = letter.ifEmpty { p },
                                            fontSize = if (letter.isNotEmpty()) 13.sp else 7.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (letter.isNotEmpty()) Color(0xFF3D321D) else Color.White,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (selected >= 0) {
                        var edit by remember(selected, game.id) { mutableStateOf(game.board[selected]) }
                        Row(
                            Modifier.padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Casilla ${selected / 15 + 1}, ${selected % 15 + 1}",
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.width(8.dp))
                            OutlinedTextField(
                                value = edit,
                                onValueChange = { input ->
                                    edit = input
                                        .uppercase()
                                        .filter { ch -> ch in "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ" }
                                        .take(1)
                                },
                                modifier = Modifier.width(75.dp),
                                singleLine = true,
                                label = { Text("Letra") }
                            )
                            TextButton(onClick = {
                                val b = game.board.toMutableList()
                                b[selected] = edit
                                save(games.map { if (it.id == game.id) it.copy(board = b) else it })
                                selected = -1
                            }) {
                                Text("Guardar")
                            }
                            TextButton(onClick = {
                                val b = game.board.toMutableList()
                                b[selected] = ""
                                save(games.map { if (it.id == game.id) it.copy(board = b) else it })
                                selected = -1
                            }) {
                                Text("Borrar")
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("TUS SIETE FICHAS", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = rack,
                        onValueChange = { input ->
                            val clean = input
                                .uppercase()
                                .filter { ch -> ch in "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ?" }
                                .take(7)
                            rack = clean
                            save(games.map { g -> if (g.id == game.id) g.copy(rack = clean) else g })
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Ej.: CAAORGC") },
                        singleLine = true,
                        supportingText = { Text("Usá ? para un comodín. ${rack.length}/7") }
                    )
                    Button(
                        onClick = { results = findCandidates(game.board, rack) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = rack.isNotBlank()
                    ) {
                        Text("BUSCAR JUGADAS")
                    }
                    if (results.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("Jugadas encontradas: ${results.size}", fontWeight = FontWeight.Bold)
                        results.take(150).forEach {
                            Text("• $it", modifier = Modifier.padding(vertical = 3.dp), fontSize = 13.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Nota: esta versión inicial incluye el tablero editable y guardado local. El buscador usa un vocabulario de demostración; falta integrar el lexicón castellano completo y validar reglas/puntuación oficiales antes de usarlo como solver definitivo.",
                        fontSize = 11.sp,
                        color = Color.Gray
                    )
                }
            }
        }
    }
}

private fun loadGames(raw: String): List<Game> = try {
    val a = JSONArray(raw)
    (0 until a.length()).map {
        val o = a.getJSONObject(it)
        val b = o.getJSONArray("board")
        Game(
            id = o.getLong("id"),
            name = o.getString("name"),
            board = List(225) { j -> b.optString(j, "") },
            rack = o.optString("rack", "")
        )
    }
} catch (_: Exception) {
    emptyList()
}

private fun encodeGames(games: List<Game>): String {
    val a = JSONArray()
    games.forEach { g ->
        val o = JSONObject()
        o.put("id", g.id)
        o.put("name", g.name)
        o.put("rack", g.rack)
        val b = JSONArray()
        g.board.forEach { b.put(it) }
        o.put("board", b)
        a.put(o)
    }
    return a.toString()
}

private val demoWords = setOf(
    "CASA","CASAS","COSA","COSAS","ROCA","CARO","ARCO","CORA","SACO","SACRO",
    "GATO","GATA","RATO","RATA","AMOR","ROMA","MORA","RAMO","COMA","COMAR",
    "CARGO","CARGA","GRACO","ORCA","ACORO","CORO","CARRO","CORAJE","MESA","MESAS",
    "PESO","PESA","PASO","PASA","SOPA","SAPO","OSAR","ROSA","RASO","ASAR",
    "ARO","ORA","MAR","MAS","SAL","SOL","PAN","PAR","POR","PROA",
    "LAGO","LORA","GOMA","GOL","COL","CAL","CALOR","CLARO","CLARA","CORAL",
    "GRASA","GRANO","GRAN","CANTO","CANTAR","CARTA","CARTAS"
)

private val points = mapOf(
    'A' to 1, 'E' to 1, 'I' to 1, 'L' to 1, 'N' to 1, 'O' to 1, 'R' to 1, 'S' to 1, 'T' to 1, 'U' to 1,
    'D' to 2, 'G' to 2,
    'B' to 3, 'C' to 3, 'M' to 3, 'P' to 3,
    'F' to 4, 'H' to 4, 'V' to 4, 'Y' to 4,
    'Q' to 5,
    'J' to 8, 'Ñ' to 8, 'X' to 8,
    'Z' to 10
)

private data class Candidate(val text: String, val score: Int)

private fun findCandidates(board: List<String>, rack: String): List<String> {
    val boardLetters = board.filter { it.isNotBlank() }.map { it[0] }.distinct()
    val candidates = mutableListOf<Candidate>()

    for (word in demoWords) {
        val letters = rack.toMutableList()
        val canBuildFromRackOnly = canSpell(word, letters)
        if (canBuildFromRackOnly) {
            val isBingo = word.length == 7
            val score = word.sumOf { points[it] ?: 0 } + if (isBingo) 50 else 0
            candidates += Candidate(
                "$word · $score puntos${if (isBingo) " · BINGO" else ""} (solo con tu atril)",
                score
            )
            continue
        }

        // Intenta apoyar la palabra en una sola letra ya puesta en el tablero
        for (anchor in boardLetters) {
            val anchorIdx = word.indexOf(anchor)
            if (anchorIdx < 0) continue
            val remainingWord = word.removeRange(anchorIdx, anchorIdx + 1)
            val available = rack.toMutableList()
            if (canSpell(remainingWord, available)) {
                val usedFromRack = remainingWord.length
                val isBingo = usedFromRack == 7
                val score = word.sumOf { points[it] ?: 0 } + if (isBingo) 50 else 0
                candidates += Candidate(
                    "$word · $score puntos${if (isBingo) " · BINGO" else ""} (usando '$anchor' del tablero)",
                    score
                )
                break
            }
        }
    }

    return candidates
        .distinctBy { it.text }
        .sortedByDescending { it.score }
        .map { it.text }
}

private fun canSpell(word: String, available: MutableList<Char>): Boolean {
    for (ch in word) {
        val idx = available.indexOf(ch)
        if (idx >= 0) {
            available.removeAt(idx)
        } else {
            val wildcard = available.indexOf('?')
            if (wildcard >= 0) {
                available.removeAt(wildcard)
            } else {
                return false
            }
        }
    }
    return true
}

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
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

private data class Move(
    val word: String,
    val start: Int,
    val horizontal: Boolean,
    val newTiles: Map<Int, String>,
    val score: Int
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { ScrabbleApp() }
    }
}

@Composable
fun ScrabbleApp() {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val prefs = remember { context.getSharedPreferences("games", 0) }
    var games by remember { mutableStateOf(loadGames(prefs.getString("data", "[]") ?: "[]")) }
    var currentId by remember { mutableStateOf<Long?>(null) }
    var newName by remember { mutableStateOf("") }
    var rack by remember { mutableStateOf("") }
    var selected by remember { mutableIntStateOf(-1) }
    var horizontalTyping by remember { mutableStateOf(true) }
    var results by remember { mutableStateOf(listOf<Move>()) }
    var previewMove by remember { mutableStateOf<Move?>(null) }
    var showNew by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    var typingBuffer by remember { mutableStateOf("") }

    fun save(list: List<Game>) {
        games = list
        prefs.edit().putString("data", encodeGames(list)).apply()
    }

    fun updateCell(game: Game, index: Int, value: String) {
        if (index !in 0..224) return
        val b = game.board.toMutableList()
        b[index] = value
        save(games.map { if (it.id == game.id) it.copy(board = b) else it })
        previewMove = null
    }

    fun applyMove(game: Game, move: Move) {
        val b = game.board.toMutableList()
        move.newTiles.forEach { (idx, letter) -> b[idx] = letter }
        save(games.map { if (it.id == game.id) it.copy(board = b, rack = "") else it })
        rack = ""
        previewMove = null
        results = emptyList()
    }

    fun stepForward(current: Int): Int {
        val r = current / 15
        val c = current % 15
        return if (horizontalTyping) {
            if (c < 14) current + 1 else current
        } else {
            if (r < 14) current + 15 else current
        }
    }

    fun stepBackward(current: Int): Int {
        val r = current / 15
        val c = current % 15
        return if (horizontalTyping) {
            if (c > 0) current - 1 else current
        } else {
            if (r > 0) current - 15 else current
        }
    }

    val game = games.firstOrNull { it.id == currentId }

    // Recalcula automáticamente las jugadas cuando cambia el tablero o el atril
    LaunchedEffect(game?.board, rack) {
        if (game != null && rack.isNotBlank()) {
            results = findMoves(game.board, rack)
        } else {
            results = emptyList()
            previewMove = null
        }
    }

    LaunchedEffect(selected) {
        if (selected >= 0) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    }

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
                                        previewMove = null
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
                                    previewMove = null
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
                // Campo invisible para escribir directo sobre el tablero
                BasicTextField(
                    value = typingBuffer,
                    onValueChange = { newText ->
                        if (selected >= 0) {
                            val clean = newText
                                .uppercase()
                                .filter { it in "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ" }
                            if (clean.isNotEmpty()) {
                                val lastChar = clean.last().toString()
                                updateCell(game, selected, lastChar)
                                selected = stepForward(selected)
                            }
                        }
                        typingBuffer = ""
                    },
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 1.sp),
                    cursorBrush = SolidColor(Color.Transparent),
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(focusRequester)
                        .onPreviewKeyEvent { event ->
                            if (selected >= 0 && event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.Backspace, Key.Delete -> {
                                        if (game.board[selected].isNotEmpty()) {
                                            updateCell(game, selected, "")
                                        } else {
                                            val prev = stepBackward(selected)
                                            updateCell(game, prev, "")
                                            selected = prev
                                        }
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        if (selected % 15 < 14) selected += 1
                                        true
                                    }
                                    Key.DirectionLeft -> {
                                        if (selected % 15 > 0) selected -= 1
                                        true
                                    }
                                    Key.DirectionDown -> {
                                        if (selected / 15 < 14) selected += 15
                                        true
                                    }
                                    Key.DirectionUp -> {
                                        if (selected / 15 > 0) selected -= 15
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        }
                )

                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = {
                            keyboard?.hide()
                            currentId = null
                            selected = -1
                            previewMove = null
                        }) {
                            Text("‹ Partidas")
                        }
                        Text(game.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Tocá una casilla y copiá las letras:",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            FilterChip(
                                selected = horizontalTyping,
                                onClick = { horizontalTyping = true },
                                label = { Text("→ H", fontSize = 11.sp) }
                            )
                            FilterChip(
                                selected = !horizontalTyping,
                                onClick = { horizontalTyping = false },
                                label = { Text("↓ V", fontSize = 11.sp) }
                            )
                        }
                    }

                    // Tablero 15x15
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
                                    val previewLetter = previewMove?.newTiles?.get(i)
                                    val letter = previewLetter ?: game.board[i]
                                    val p = premium[i] ?: ""
                                    val bg = when {
                                        previewLetter != null -> Color(0xFF4CAF50)
                                        game.board[i].isNotEmpty() -> Color(0xFFFFE28A)
                                        p == "PT" -> Color(0xFFE72D79)
                                        p == "PD" -> Color(0xFFEF806D)
                                        p == "LT" -> Color(0xFF1685B1)
                                        p == "LD" -> Color(0xFF8CCBF0)
                                        else -> Color(0xFFE5E8EC)
                                    }
                                    val isSelected = selected == i
                                    Box(
                                        Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .padding(1.dp)
                                            .background(bg, RoundedCornerShape(2.dp))
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(2.dp, Color(0xFF176B45), RoundedCornerShape(2.dp))
                                                } else Modifier
                                            )
                                            .clickable {
                                                previewMove = null
                                                selected = i
                                                focusRequester.requestFocus()
                                                keyboard?.show()
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = letter.ifEmpty { p },
                                            fontSize = if (letter.isNotEmpty()) 13.sp else 7.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = when {
                                                previewLetter != null -> Color.White
                                                game.board[i].isNotEmpty() -> Color(0xFF3D321D)
                                                else -> Color.White
                                            },
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Barra de acción rápida para la jugada previsualizada
                    previewMove?.let { move ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .background(Color(0xFFE8F5E9), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${move.word} · ${move.score} pts",
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1B5E20)
                            )
                            Row {
                                TextButton(onClick = { previewMove = null }) {
                                    Text("Cancelar", fontSize = 12.sp)
                                }
                                Button(
                                    onClick = { applyMove(game, move) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text("Aplicar", fontSize = 12.sp)
                                }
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
                        supportingText = { Text("Se buscan jugadas solas al escribir. Usá ? para comodín (${rack.length}/7)") }
                    )

                    if (results.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Jugadas sugeridas (${results.size}) — tocá una para verla en el tablero:",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        results.take(50).forEach { move ->
                            val dir = if (move.horizontal) "H" else "V"
                            val row = move.start / 15 + 1
                            val col = move.start % 15 + 1
                            val isPreviewing = previewMove == move
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clickable {
                                        keyboard?.hide()
                                        selected = -1
                                        previewMove = move
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isPreviewing) Color(0xFFC8E6C9) else Color.White
                                )
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${move.word}  (F$row, C$col, $dir)",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        "${move.score} pts",
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF176B45)
                                    )
                                }
                            }
                        }
                    } else if (rack.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "No se encontraron jugadas con el vocabulario demo actual.",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                }
            }
        }
    }
}

private fun findMoves(board: List<String>, rackRaw: String): List<Move> {
    val rack = parseTiles(rackRaw)
    if (rack.isEmpty()) return emptyList()
    val occupied = board.any { it.isNotEmpty() }
    val moves = mutableListOf<Move>()

    for (wordText in demoWords.distinct()) {
        val word = parseTiles(wordText)
        if (word.isEmpty() || word.size > 15) continue

        for (horizontal in listOf(true, false)) {
            val step = if (horizontal) 1 else 15

            for (start in 0 until 225) {
                val row = start / 15
                val col = start % 15
                if (if (horizontal) col + word.size > 15 else row + word.size > 15) continue

                val beforeIdx = start - step
                val hasValidBefore = if (horizontal) col > 0 else row > 0
                if (hasValidBefore && board[beforeIdx].isNotEmpty()) continue

                val endIdx = start + word.size * step
                val hasValidAfter = if (horizontal) col + word.size < 15 else row + word.size < 15
                if (hasValidAfter && board[endIdx].isNotEmpty()) continue

                val newTiles = linkedMapOf<Int, String>()
                val needed = mutableListOf<String>()
                var mismatch = false
                var overlap = false
                var touchesCenter = false

                word.forEachIndexed { j, tile ->
                    val index = start + j * step
                    if (index == 112) touchesCenter = true
                    val existing = board[index]
                    if (existing.isNotEmpty()) {
                        if (existing != tile) mismatch = true else overlap = true
                    } else {
                        newTiles[index] = tile
                        needed += tile
                    }
                }

                if (mismatch || needed.isEmpty() || needed.size > rack.size) continue
                if (occupied && !overlap) continue
                if (!occupied && !touchesCenter) continue
                if (!canSpell(needed, rack)) continue

                var wordScore = 0
                var wordMultiplier = 1
                word.forEachIndexed { j, tile ->
                    val index = start + j * step
                    val base = tilePoints(tile)
                    if (index in newTiles) {
                        when (premium[index]) {
                            "LD" -> wordScore += base * 2
                            "LT" -> wordScore += base * 3
                            "PD" -> { wordScore += base; wordMultiplier *= 2 }
                            "PT" -> { wordScore += base; wordMultiplier *= 3 }
                            else -> wordScore += base
                        }
                    } else {
                        wordScore += base
                    }
                }
                var totalScore = wordScore * wordMultiplier
                if (needed.size == 7) totalScore += 50

                moves += Move(wordText, start, horizontal, newTiles, totalScore)
            }
        }
    }

    return moves
        .distinctBy { "${it.word}:${it.start}:${it.horizontal}" }
        .sortedByDescending { it.score }
        .take(100)
}

private fun parseTiles(raw: String): List<String> =
    raw.uppercase()
        .filter { it in "ABCDEFGHIJKLMNÑOPQRSTUVWXYZ?" }
        .map { it.toString() }

private fun tilePoints(tile: String): Int =
    if (tile.length == 1) points[tile[0]] ?: 0 else 0

private fun canSpell(needed: List<String>, rack: List<String>): Boolean {
    val available = rack.toMutableList()
    for (tile in needed) {
        val idx = available.indexOf(tile)
        if (idx >= 0) {
            available.removeAt(idx)
        } else {
            val wildcard = available.indexOf("?")
            if (wildcard >= 0) available.removeAt(wildcard) else return false
        }
    }
    return true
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

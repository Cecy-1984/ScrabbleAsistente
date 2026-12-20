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

                // Evita que la palabra quede pegada a otra letra antes del inicio
                val beforeIdx = start - step
                val hasValidBefore = if (horizontal) col > 0 else row > 0
                if (hasValidBefore && board[beforeIdx].isNotEmpty()) continue

                // Evita que la palabra quede pegada a otra letra después del final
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

                // Cálculo de puntuación con casillas especiales en fichas nuevas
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
                if (needed.size == 7) totalScore += 50 // Bono Bingo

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

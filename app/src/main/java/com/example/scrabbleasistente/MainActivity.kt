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

private data class Game(val id: Long, val name: String, val board: List<String>, val rack: String)
private data class Move(val word: String, val start: Int, val horizontal: Boolean, val newTiles: Map<Int, String>, val score: Int)

private val premium = mapOf(
    0 to "PT", 7 to "PT", 14 to "PT", 105 to "PT", 112 to "PT", 119 to "PT", 210 to "PT", 217 to "PT", 224 to "PT",
    16 to "PD", 28 to "PD", 32 to "PD", 42 to "PD", 48 to "PD", 56 to "PD", 64 to "PD", 70 to "PD", 154 to "PD", 160 to "PD", 168 to "PD", 176 to "PD", 182 to "PD", 196 to "PD", 198 to "PD", 206 to "PD",
    20 to "LT", 24 to "LT", 76 to "LT", 80 to "LT", 84 to "LT", 88 to "LT", 136 to "LT", 140 to "LT", 144 to "LT", 148 to "LT", 200 to "LT", 204 to "LT",
    3 to "LD", 11 to "LD", 36 to "LD", 38 to "LD", 45 to "LD", 52 to "LD", 60 to "LD", 92 to "LD", 100 to "LD", 108 to "LD", 116 to "LD", 124 to "LD", 132 to "LD", 172 to "LD", 180 to "LD", 188 to "LD", 213 to "LD", 221 to "LD"
)

class MainActivity : ComponentActivity() {

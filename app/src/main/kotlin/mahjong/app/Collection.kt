package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import mahjong.engine.Tutor
import mahjong.engine.WinInfo
import mahjong.engine.Yaku
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One saved winning hand. */
@Serializable
class SavedWin(
    val time: Long,
    val handName: String,
    val winner: String,
    val yours: Boolean,
    val loser: String?,
    /** 0 = East (dealer) .. 3 = North. */
    val seat: Int,
    val riichi: Boolean,
    val win: WinInfo,
) {
    /** A name for the hand built from its yaku, e.g. "Riichi + Self-Draw + All Sequences". */
    val name: String get() = win.score.yaku.joinToString(" + ") { it.yaku.english }
    val tsumo: Boolean get() = win.loser < 0
    val points: Int get() = win.deltas[win.winner]

    /** Categories this hand belongs to, for filtering. */
    fun categories(): List<String> {
        val c = win.score.yaku.map { it.yaku.english }.toMutableList()
        if (tsumo) c.add("Won by tsumo") else c.add("Won by ron")
        if (win.melds.any { it.isOpen }) c.add("Open hand") else c.add("Closed hand")
        if (win.score.yakumanCount > 0) c.add("Yakuman")
        else if (win.score.limit.isNotEmpty()) c.add("Mangan or more")
        if (win.score.dora > 0) c.add("With dora")
        return c
    }
}

/** Keeps the saved wins in a small JSON file. */
class WinStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val ser = ListSerializer(SavedWin.serializer())
    val items = mutableStateListOf<SavedWin>().also { list ->
        runCatching { list.addAll(json.decodeFromString(ser, file.readText())) }
    }

    fun add(new: List<SavedWin>, scope: CoroutineScope) {
        items.addAll(0, new)
        while (items.size > 500) items.removeAt(items.size - 1)
        save(scope)
    }

    fun remove(w: SavedWin, scope: CoroutineScope) { items.remove(w); save(scope) }

    private fun save(scope: CoroutineScope) {
        val text = json.encodeToString(ser, items.toList())
        scope.launch(Dispatchers.IO) {
            runCatching {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(file)
            }
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color(0xFF2A2000) else Palette.Ink,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Gold else Palette.FeltDark)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun SavedWinCard(vm: GameViewModel, w: SavedWin, tile: Dp) {
    var open by remember { mutableStateOf(false) }
    val s = w.win.score
    val date = remember(w.time) { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(w.time)) }
    Column(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
            .clickable { open = !open }.padding(10.dp),
    ) {
        Text(w.name, color = if (w.yours) Palette.Good else Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(
            "${if (w.yours) "You" else w.winner} won by ${if (w.tsumo) "tsumo" else "ron on ${if (w.loser == "You") "your" else w.loser + "'s"} discard"} · ${w.handName} · $date",
            color = Palette.InkDim, fontSize = 12.sp,
        )
        Row(Modifier.padding(top = 6.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
            for (t in w.win.hand) TileView(t, tile, labels = vm.labels)
            Spacer(Modifier.width(tile * .25f))
            TileView(w.win.winTile, tile, labels = vm.labels, outline = Palette.Gold)
            for (m in w.win.melds) MeldView(m, w.win.winner, tile * .9f, vm.labels, Modifier.padding(start = 5.dp))
        }
        val value = if (s.yakumanCount > 0) "Yakuman" else "${s.han} han ${s.fu} fu" + if (s.limit.isNotEmpty()) " · ${s.limit}" else ""
        Text("$value · +${fmt(w.points)}", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        if (open) {
            for (y in s.yaku) Text("• ${y.yaku.english} (${y.yaku.japanese}), ${if (y.yaku.yakuman) "yakuman" else "${y.han} han"}: ${y.yaku.desc}",
                color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
            if (s.dora > 0) Text("• Dora: ${s.dora} han", color = Palette.Ink, fontSize = 12.sp)
            if (s.uraDora > 0) Text("• Ura dora: ${s.uraDora} han", color = Palette.Ink, fontSize = 12.sp)
            Text("How the points were counted", color = Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            for (l in Tutor.explainWin(w.win, PLAYER_NAMES, (w.win.winner - w.seat + 4) % 4).drop(1)) {
                Text("• $l", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
            }
            TextButton({ vm.winStore.remove(w, vm.viewModelScopePublic) }) { Text("Remove from collection") }
        } else {
            Text("Tap to see the yaku and how it was scored", color = Palette.InkDim, fontSize = 11.sp)
        }
    }
}

/** Every win saved so far, filterable by category. */
@Composable
fun CollectionScreen(vm: GameViewModel) {
    val all = vm.winStore.items
    var filter by remember { mutableStateOf("All") }
    var onlyMine by remember { mutableStateOf(false) }
    val counts = remember(all.size) {
        all.flatMap { it.categories() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
    }
    val shown = all.filter { (!onlyMine || it.yours) && (filter == "All" || filter in it.categories()) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 60f) / 15f, 26f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Winning hands", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text("${all.size} saved · ${all.count { it.yours }} won by you", color = Palette.InkDim, fontSize = 12.sp)
                }
                TextButton({ vm.screen = vm.collectionFrom }) { Text("Close") }
            }
            if (all.isEmpty()) {
                Text("Every hand that anyone wins is saved here automatically, with its tiles, yaku and points. Play a game and come back!",
                    color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(16.dp))
                return@Column
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip("All (${all.size})", filter == "All") { filter = "All" }
                Chip(if (onlyMine) "Only mine ✓" else "Only mine", onlyMine) { onlyMine = !onlyMine }
                for ((c, n) in counts) Chip("$c ($n)", filter == c) { filter = c }
            }
            if (filter != "All") {
                val desc = Yaku.entries.firstOrNull { it.english == filter }?.desc
                if (desc != null) Text(desc, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 14.dp))
            }
            LazyColumn(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                items(shown, key = { it.time.toString() + it.winner + it.win.winTile }) { w -> SavedWinCard(vm, w, tile) }
                item { Spacer(Modifier.padding(10.dp)) }
            }
        }
    }
}

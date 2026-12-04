package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Tiles
import java.text.DateFormat
import java.util.Date

private val WIND_WORDS = listOf("East", "South", "West", "North")

/** A finished hand, studied: everyone's tiles, discards, waits and plans, and your discards next to the tutor's. */
@Composable
fun ReviewScreen(vm: GameViewModel) {
    val r = vm.reviewing ?: run { vm.screen = vm.reviewFrom; return }
    val saved = vm.records.items.any { it.id == r.id }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 48f) / 14.5f, 26f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hand review", color = Palette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("${r.handName} · ${r.title}", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                TextButton({ vm.screen = vm.reviewFrom }) { Text("Close") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                Text(r.verdict, color = Palette.Ink, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.testTag("verdict"))
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Bonus indicators ", color = Palette.InkDim, fontSize = 12.sp)
                    for (t in r.doraIndicators) TileView(t, tile * .8f, labels = vm.labels)
                    if (r.uraIndicators.isNotEmpty() && r.players.any { it.away < 0 && it.riichi }) {
                        Text("  ura ", color = Palette.InkDim, fontSize = 12.sp)
                        for (t in r.uraIndicators) TileView(t, tile * .8f, labels = vm.labels)
                    }
                }
                // Save to the record book, with a note on why
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!saved) BigButton("📒 Save to record book", { vm.records.add(r, vm.viewModelScopePublic) }, Modifier.weight(1f).testTag("save-record"))
                    else {
                        Text("📒 In your record book", color = Palette.Good, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(top = 12.dp))
                        TextButton({ vm.records.remove(r, vm.viewModelScopePublic) }) { Text("Remove") }
                    }
                }
                if (saved) {
                    var note by remember(r.id) { mutableStateOf(vm.records.items.firstOrNull { it.id == r.id }?.note ?: "") }
                    OutlinedTextField(note, { note = it; vm.records.setNote(r, it, vm.viewModelScopePublic) }, Modifier.fillMaxWidth().padding(top = 4.dp).testTag("record-note"),
                        label = { Text("My note: what I learned from this hand") }, minLines = 2)
                }
                // You first, then the others
                val order = r.players.sortedBy { if (it.name == SHORT_NAMES[0]) 0 else 1 }
                for (p in order) PlayerCard(vm, p, tile)
                if (r.myDiscards.isNotEmpty()) MyDiscardsCard(vm, r, tile)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerCard(vm: GameViewModel, p: PlayerRecord, tile: Dp) {
    val won = p.away < 0
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
            .border(if (won) 2.dp else 0.dp, if (won) Palette.Gold else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp).testTag("player-${p.name}"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${p.name} · ${WIND_WORDS.getOrElse(p.wind) { "" }}" + if (p.riichi) "  RIICHI" else "", color = if (won) Palette.Gold else Palette.Ink,
                fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (p.delta != 0) Text((if (p.delta > 0) "+" else "") + fmt(p.delta), color = if (p.delta > 0) Palette.Good else Palette.Bad, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text(p.outcome, color = if (won) Palette.Good else if (p.outcome.startsWith("Dealt")) Palette.Bad else Palette.InkDim, fontSize = 13.sp)
        // the hand
        FlowRow(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.Bottom) {
            for (t in p.hand) TileView(t, tile, labels = vm.labels)
            if (p.winTile >= 0) Column(Modifier.padding(start = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                TileView(p.winTile, tile, labels = vm.labels, outline = Palette.Gold)
            }
            for (m in p.melds) Row(Modifier.padding(start = 6.dp)) { for (t in m.tiles) TileView(t, tile * .85f, labels = vm.labels, tint = Palette.FeltLight.copy(alpha = .25f)) }
        }
        // what it was heading for
        Text(
            (if (won) "Won on ${Tiles.name(p.winTile)} (gold) with: " else "Going for: ") + p.plan + (p.planPoints?.let { "  ·  ${if (won || p.waits.isNotEmpty()) "" else "≈ "}${fmt(it)} pts" } ?: ""),
            color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp),
        )
        if (p.waits.isNotEmpty()) {
            Text("Waiting for:", color = Palette.Good, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            for (w in p.waits) Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                TileView(w.tile, tile * .85f, labels = vm.labels, dim = w.left == 0)
                Column(Modifier.padding(start = 8.dp)) {
                    Text("${Tiles.name(w.tile)} · ${if (w.left == 0) "none left for them" else "${w.left} still hidden from them"}" + (w.points?.let { " · ${fmt(it)} pts" } ?: " · no yaku"),
                        color = if (w.left == 0) Palette.Bad else Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(w.desc, color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        } else if (p.away > 0) Text("${p.away} ${if (p.away == 1) "tile" else "tiles"} from ready at the end.", color = Palette.InkDim, fontSize = 12.sp)
        // discards along the way
        Text("Discards in order (${p.discards.size})", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Palette.Table).padding(4.dp)) {
            if (p.discards.isEmpty()) Text("(none)", color = Palette.InkDim, fontSize = 12.sp)
            for (d in p.discards) TileView(d.tile, tile * .75f, labels = vm.labels, dim = d.calledBy >= 0,
                outline = if (d.riichi) Palette.Bad else null, landscape = d.riichi)
        }
        Text("Red outline: the riichi tile. Faded: taken by a call.", color = Palette.InkDim, fontSize = 10.sp)
    }
}

@Composable
private fun MyDiscardsCard(vm: GameViewModel, r: HandRecord, tile: Dp) {
    var openRow by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(horizontal = 10.dp, vertical = 8.dp).testTag("my-discards")) {
        Text("Your discards, next to the tutor's pick", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("✓ = the same tile or just as good. ✗ = a better choice was there. Tap a row for why.", color = Palette.InkDim, fontSize = 12.sp)
        r.myDiscards.forEachIndexed { i, d ->
            Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { openRow = if (openRow == i) -1 else i }.padding(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.width(24.dp))
                    TileView(d.tile, tile * .8f, labels = vm.labels)
                    Text(if (d.ok) "  ✓" else "  ✗", color = if (d.ok) Palette.Good else Palette.Bad, fontSize = 16.sp, fontWeight = FontWeight.Black)
                    if (!d.ok) {
                        Text("  better: ", color = Palette.InkDim, fontSize = 12.sp)
                        TileView(d.pick, tile * .8f, labels = vm.labels, outline = Palette.Good)
                    }
                    Text(
                        "  " + readyWords(d.away) + if (!d.ok) " (vs ${readyWords(d.pickAway)})" else "",
                        color = Palette.InkDim, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f),
                    )
                }
                if (openRow == i) Text(
                    "You threw ${Tiles.name(d.tile)}: ${readyWords(d.away)}, ${d.useful} tiles would help next.\n" +
                        (if (d.tile == d.pick) "That was the tutor's pick too." else "Tutor's pick ${Tiles.name(d.pick)}: ${readyWords(d.pickAway)}, ${d.pickUseful} tiles would help next.") +
                        "\n" + d.why,
                    color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(start = 24.dp, top = 4.dp),
                )
            }
        }
    }
}

private fun readyWords(away: Int) = when { away < 0 -> "complete"; away == 0 -> "ready"; away == 1 -> "1 from ready"; else -> "$away from ready" }

/** Every hand you saved, newest first. */
@Composable
fun RecordsScreen(vm: GameViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("📒 Record book", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            if (vm.records.items.isEmpty()) Text(
                "No hands saved yet. At the end of a hand, tap \"Review\" on the results, then \"Save to record book\". " +
                    "Save as many as you like: big wins, painful deal-ins, hands where the tutor disagreed with you.",
                color = Palette.InkDim, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp),
            )
            for (r in vm.records.items) {
                val me = r.players.firstOrNull { it.name == SHORT_NAMES[0] }
                val misses = r.myDiscards.count { !it.ok }
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
                        .clickable { vm.openReview(r) }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("record-row"),
                ) {
                    Row {
                        Text("${r.handName} · ${r.title}", color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        me?.let { if (it.delta != 0) Text((if (it.delta > 0) "+" else "") + fmt(it.delta), color = if (it.delta > 0) Palette.Good else Palette.Bad, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                    }
                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(r.time)) +
                        (if (r.myDiscards.isNotEmpty()) " · $misses of ${r.myDiscards.size} discards could be better" else ""),
                        color = Palette.InkDim, fontSize = 12.sp)
                    if (r.note.isNotBlank()) Text("“${r.note}”", color = Palette.Gold, fontSize = 13.sp, maxLines = 2)
                    me?.let { Row(Modifier.padding(top = 4.dp)) { for (t in it.hand) TileView(t, 16.dp, labels = vm.labels) } }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

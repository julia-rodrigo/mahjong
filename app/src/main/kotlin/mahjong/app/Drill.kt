package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Reader
import mahjong.engine.SoloDrill
import mahjong.engine.Tiles

/** Solo practice: just you and the wall. Every discard is graded. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrillScreen(vm: GameViewModel) {
    var drill by remember { mutableStateOf(SoloDrill()) }
    var v by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(-1) }
    var hint by remember { mutableStateOf(false) }
    var riichiMode by remember { mutableStateOf(false) }
    val d = drill
    val opts = remember(v, d) { if (d.over) emptyList() else d.options() }
    val bestTiles = opts.filter { it.rank == 1 }.map { it.tile }.toSet()
    val riichiTiles = remember(v, d) { if (d.over) emptyList() else d.riichiTiles() }
    fun act(tile: Int) {
        d.discard(tile, declareRiichi = riichiMode)
        selected = -1; hint = false; riichiMode = false; v++
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 20f) / 14.6f, 44f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Discard practice", color = Palette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Draw ${d.draws} of ${d.maxDraws} · best discards ${d.bestCount} of ${d.graded}" +
                        (if (d.graded > 0) " (${d.bestCount * 100 / d.graded}%)" else ""), color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                Text("Just you and the wall. Make 4 sets and a pair within ${d.maxDraws} draws. Every discard is compared with the best one.",
                    color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp)
                Text("Your discards", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                FlowRow(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Table).padding(6.dp)) {
                    if (d.discards.isEmpty()) Text("(none yet)", color = Palette.InkDim, fontSize = 12.sp)
                    for (t in d.discards) TileView(t, tile * .75f, labels = vm.labels)
                }
                val sh = d.shantenNow()
                val status = when {
                    d.won != null -> "You won!"
                    d.over -> "Out of draws."
                    sh <= 0 && d.riichi -> "Riichi: waiting on ${Tiles.names(Tiles.counts(d.hand.dropLast(1)).let { mahjong.engine.Shanten.waits(it, 0) })}. Tap the drawn tile to discard."
                    riichiTiles.isNotEmpty() -> "One discard from ready! Discard ${Tiles.names(riichiTiles)} to be ready, and declare riichi if you like."
                    else -> "${sh} tile${if (sh == 1) "" else "s"} from ready"
                }
                Text(status, color = if (d.won != null || riichiTiles.isNotEmpty()) Palette.Good else Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                d.won?.let { s ->
                    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(10.dp)) {
                        Text("Tsumo in ${d.draws} draws!", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(Reader.describe(s), color = Palette.Ink, fontSize = 14.sp)
                        Text("Your best-discard score: ${d.bestCount} of ${d.graded}.", color = Palette.InkDim, fontSize = 13.sp)
                    }
                }
                d.last?.let { f ->
                    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
                        .border(2.dp, if (f.isBest) Palette.Good else Palette.Warn, RoundedCornerShape(12.dp)).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Last discard: ", color = Palette.InkDim, fontSize = 13.sp)
                            TileView(f.chosen.tile, 22.dp, labels = vm.labels)
                        }
                        Text(f.text, color = if (f.isBest) Palette.Good else Palette.Warn, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                        Text("All choices, best first:", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        for (o in f.all.take(6)) {
                            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("#${o.rank}", color = if (o.rank == 1) Palette.Good else Palette.InkDim, fontSize = 12.sp, modifier = Modifier.width(28.dp))
                                TileView(o.tile, 20.dp, labels = vm.labels, outline = if (o.tile == f.chosen.tile) Palette.Gold else null)
                                Text("  ${if (o.shanten == 0) "ready" else "${o.shanten} away"} · ${o.useful} useful tiles", color = Palette.Ink, fontSize = 12.sp)
                            }
                        }
                    }
                }
                if (hint && !d.over) Text("Hint: the best discards are ${Tiles.names(bestTiles.toList())} (green outline).", color = Palette.Good, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.padding(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.over) BigButton("New practice hand", { drill = SoloDrill(); v++; selected = -1 }, Modifier.weight(1f))
                else {
                    BigButton(if (hint) "Hide hint" else "Hint", { hint = !hint }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    if (riichiTiles.isNotEmpty()) BigButton(if (riichiMode) "Cancel riichi" else "Riichi", { riichiMode = !riichiMode; selected = -1 },
                        Modifier.weight(1f), color = Color(0xFFFF9F1C))
                }
            }
            Row(Modifier.fillMaxWidth().background(Palette.FeltDark).padding(top = 16.dp, bottom = 10.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center) {
                d.hand.forEachIndexed { i, t ->
                    val isDrawn = d.drawn >= 0 && i == d.hand.size - 1
                    if (isDrawn) Spacer(Modifier.width(tile * .3f))
                    val canTap = !d.over && (!d.riichi || t == d.drawn) && (!riichiMode || t in riichiTiles)
                    val sel = selected == t
                    TileView(
                        t, tile, labels = vm.labels, dim = !canTap && !d.over,
                        outline = when { sel -> Palette.Gold; hint && t in bestTiles -> Palette.Good; else -> null },
                        modifier = Modifier.testTag("drill-tile").offset(y = if (sel) (-10).dp else 0.dp).clickable(enabled = canTap) {
                            if (selected == t || d.riichi) act(t) else selected = t
                        },
                    )
                }
            }
        }
    }
}

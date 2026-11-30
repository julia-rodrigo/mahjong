package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.delay
import mahjong.engine.DiscardInfo
import mahjong.engine.GameState
import mahjong.engine.Meld
import mahjong.engine.Tiles

/** One step of a hand, captured for the replay. */
class Frame(
    val hands: List<List<Int>>,
    val drawn: List<Int>,
    val melds: List<List<Meld>>,
    val discards: List<List<DiscardInfo>>,
    val scores: List<Int>,
    val riichi: List<Boolean>,
    val seatWinds: List<Int>,
    val wall: Int,
    val actor: Int,
    val text: List<String>,
    val thought: String?,
) {
    companion object {
        fun of(st: GameState, actor: Int, text: List<String>, thought: String?) = Frame(
            hands = st.players.map { pl -> pl.hand.toList().let { h -> if (pl.drawn >= 0) h.dropLast(1).sorted() + pl.drawn else h.sorted() } },
            drawn = st.players.map { it.drawn },
            melds = st.players.map { it.melds.toList() },
            discards = st.players.map { pl -> pl.discards.map { it.copy() } },
            scores = st.players.map { it.score },
            riichi = st.players.map { it.riichi },
            seatWinds = (0 until 4).map { st.seatWind(it) - Tiles.EAST },
            wall = st.wall.size,
            actor = actor,
            text = text,
            thought = thought,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SeatCard(f: Frame, seat: Int, labels: Boolean, tile: Dp, highlight: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Panel)
            .border(2.dp, if (highlight) Palette.Gold else Color.Transparent, RoundedCornerShape(10.dp)).padding(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ESWN"[f.seatWinds[seat]].toString(), color = if (f.seatWinds[seat] == 0) Palette.Gold else Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("  ${PLAYER_NAMES[seat]}", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("  ${fmt(f.scores[seat])}", color = Palette.InkDim, fontSize = 13.sp)
            if (f.riichi[seat]) Text("  RIICHI", color = Palette.Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom) {
            val hand = f.hands[seat]
            hand.forEachIndexed { i, t ->
                if (f.drawn[seat] >= 0 && i == hand.size - 1) Spacer(Modifier.width(tile * .3f))
                TileView(t, tile, labels = labels)
            }
            for (m in f.melds[seat]) MeldView(m, seat, tile * .85f, labels, Modifier.padding(start = 5.dp))
        }
        if (f.discards[seat].isNotEmpty()) {
            Text("Discards", color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            FlowRow {
                for (d in f.discards[seat]) {
                    TileView(d.tile, tile * .8f, labels = labels, dim = d.calledBy >= 0, landscape = d.riichi, faceTurn = 1,
                        tint = if (d.riichi) Color(0xFFFFE2B8) else null)
                }
            }
        }
    }
}

/** Step through the hand that just ended, with every player's tiles face up and their reasoning. */
@Composable
fun ReplayScreen(vm: GameViewModel) {
    val frames = vm.frames.toList()
    val g = vm.game
    if (frames.isEmpty() || g == null) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Nothing to replay yet.", color = Palette.Ink, fontSize = 18.sp)
            TextButton({ vm.screen = Screen.GAME }) { Text("Back") }
        }
        return
    }
    var idx by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(playing, idx) {
        if (playing) {
            delay(1800)
            if (idx < frames.size - 1) idx++ else playing = false
        }
    }
    val f = frames[idx.coerceIn(0, frames.size - 1)]
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 40f) / 15.5f, 30f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Replay · ${g.state.handName}", color = Palette.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Step ${idx + 1} of ${frames.size} · ${f.wall} tiles left in the wall", color = Palette.InkDim, fontSize = 12.sp)
                }
                TextButton({ vm.screen = Screen.GAME }) { Text("Close") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
                for (seat in 0 until 4) if (g.state.isActive(seat)) SeatCard(f, seat, vm.labels, tile, seat == f.actor)
                Spacer(Modifier.padding(4.dp))
            }
            Column(Modifier.fillMaxWidth().background(Palette.FeltDark).padding(10.dp)) {
                Column(Modifier.fillMaxWidth().heightIn(min = 90.dp, max = 170.dp).verticalScroll(rememberScrollState())) {
                    for (l in f.text) Text(l, color = Palette.Ink, fontSize = 14.sp, lineHeight = 18.sp)
                    f.thought?.let {
                        Text(
                            "What they were thinking: $it", color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(Palette.Blue.copy(alpha = .16f)).border(1.dp, Palette.Blue, RoundedCornerShape(8.dp)).padding(8.dp),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BigButton("⏮", { playing = false; idx = 0 }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    BigButton("◀", { playing = false; if (idx > 0) idx-- }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    BigButton(if (playing) "Pause" else "Play", { playing = !playing }, Modifier.weight(1.4f))
                    BigButton("▶", { playing = false; if (idx < frames.size - 1) idx++ }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    BigButton("⏭", { playing = false; idx = frames.size - 1 }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                }
            }
        }
    }
}

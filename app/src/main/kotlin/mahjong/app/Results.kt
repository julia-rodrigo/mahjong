package mahjong.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import mahjong.engine.WhatIfScore
import mahjong.engine.Yaku
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Game
import mahjong.engine.Tiles
import mahjong.engine.Tutor
import mahjong.engine.WinInfo

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(12.dp),
    ) { content() }
}

@Composable
private fun WinCard(vm: GameViewModel, g: Game, w: WinInfo, tile: Dp) {
    val s = w.score
    Card {
        Text(
            if (w.winner == HUMAN) "You won!" else "${PLAYER_NAMES[w.winner]} won",
            color = if (w.winner == HUMAN) Palette.Good else Palette.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            if (w.loser < 0) "by tsumo (drew the winning tile)" else "by ron on ${if (w.loser == HUMAN) "your" else PLAYER_NAMES[w.loser] + "'s"} discard",
            color = if (w.loser == HUMAN) Palette.Bad else Palette.InkDim, fontSize = 14.sp,
        )
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            for (t in w.hand) TileView(t, tile, labels = vm.labels)
            Spacer(Modifier.width(6.dp))
            TileView(w.winTile, tile, labels = vm.labels, outline = Palette.Gold)
        }
        if (w.melds.isNotEmpty()) Row(Modifier.padding(top = 4.dp)) { for (m in w.melds) MeldView(m, w.winner, tile, vm.labels, Modifier.padding(end = 4.dp)) }
        Spacer(Modifier.height(8.dp))
        // Untick a yaku (or the dora) to see what the hand would have been worth without it.
        val removed = remember(w) { mutableStateListOf<Yaku>() }
        var noDora by remember(w) { mutableStateOf(false) }
        var noUra by remember(w) { mutableStateOf(false) }
        Text("Untick a line to see the hand without it", color = Palette.InkDim, fontSize = 12.sp)
        for (y in s.yaku) YakuCheckRow(
            "${y.yaku.english}  (${y.yaku.japanese})", y.yaku.desc, if (y.yaku.yakuman) "yakuman" else "${y.han} han",
            y.yaku !in removed, "yaku-check-${y.yaku.name}",
        ) { if (y.yaku in removed) removed.remove(y.yaku) else removed.add(y.yaku) }
        if (s.dora > 0) YakuCheckRow("Dora (bonus tiles)", null, "${s.dora} han", !noDora, "yaku-check-dora") { noDora = !noDora }
        if (s.uraDora > 0) YakuCheckRow("Ura dora (riichi bonus)", null, "${s.uraDora} han", !noUra, "yaku-check-ura") { noUra = !noUra }
        if (removed.isNotEmpty() || noDora || noUra) WhatIfBox(w, removed.toSet(), noDora, noUra)
        val head = if (s.yakumanCount > 0) "Yakuman" else "${s.han} han, ${s.fu} fu" + (if (s.limit.isNotEmpty()) "  ·  ${s.limit}" else "")
        Text("$head  =  ${fmt(w.deltas[w.winner])} points", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Text("How the score was worked out", color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        for (line in Tutor.explainWin(w, PLAYER_NAMES, g.state.dealer).drop(1)) {
            Text("•  $line", color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

/** A yaku (or dora) line in the win card, with a box you can untick. */
@Composable
private fun YakuCheckRow(title: String, desc: String?, value: String, on: Boolean, tag: String, toggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = toggle).padding(vertical = 2.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(RoundedCornerShape(5.dp)).background(if (on) Palette.Good else Color.Transparent)
                .border(2.dp, if (on) Palette.Good else Palette.InkDim, RoundedCornerShape(5.dp)),
            contentAlignment = Alignment.Center,
        ) { if (on) Text("✓", color = Palette.OnGold, fontSize = 14.sp, fontWeight = FontWeight.Black) }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(title, color = if (on) Palette.Ink else Palette.InkDim, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                textDecoration = if (on) null else androidx.compose.ui.text.style.TextDecoration.LineThrough)
            if (desc != null && on) Text(desc, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Text(value, color = if (on) Palette.Gold else Palette.InkDim, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            textDecoration = if (on) null else androidx.compose.ui.text.style.TextDecoration.LineThrough)
    }
}

/** The hand re-scored without the unticked lines, next to what it really scored. */
@Composable
private fun WhatIfBox(w: WinInfo, removed: Set<Yaku>, noDora: Boolean, noUra: Boolean) {
    val tsumo = w.loser < 0
    val real = WhatIfScore.of(w.score, w.winner, w.isDealer, tsumo, emptySet(), false, false)
    val alt = WhatIfScore.of(w.score, w.winner, w.isDealer, tsumo, removed, noDora, noUra)
    val without = (removed.map { it.english } + listOfNotNull("Dora".takeIf { noDora }, "Ura dora".takeIf { noUra })).joinToString(", ")
    val diff = alt.points - real.points
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(Palette.FeltLight)
            .border(1.dp, if (alt.canWin) Palette.Blue else Palette.Bad, RoundedCornerShape(10.dp)).padding(10.dp).testTag("yaku-what-if"),
    ) {
        Text("🧪 Without $without", color = Palette.Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        if (!alt.canWin) {
            Text("No yaku left, so this hand couldn't win at all!", color = Palette.Bad, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("Dora only add to a hand that already has a yaku. Without one, ${if (tsumo) "Tsumo" else "Ron"} isn't allowed.",
                color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
        } else {
            val head = if (alt.limit == "Yakuman") "Yakuman" else "${alt.han} han, ${alt.fu} fu" + (if (alt.limit.isNotEmpty()) " · ${alt.limit}" else "")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$head  =  ${fmt(alt.points)}", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (diff == 0) "same" else (if (diff > 0) "+" else "−") + fmt(kotlin.math.abs(diff)),
                    color = if (diff < 0) Palette.Bad else if (diff > 0) Palette.Good else Palette.InkDim, fontSize = 16.sp, fontWeight = FontWeight.Black)
            }
            Text(
                when {
                    diff == 0 -> "It would still pay ${fmt(real.points)}: the hand is past a limit (or the lost han didn't change the payment band)."
                    else -> "The real hand paid ${fmt(real.points)}, so ${if (removed.size + (if (noDora) 1 else 0) + (if (noUra) 1 else 0) == 1) "that line was" else "those lines were"} worth ${fmt(-diff)} points."
                } + if (alt.fu != w.score.fu) " (Without All Sequences, the self-draw adds 2 fu: ${w.score.fu} → ${alt.fu} fu.)" else "",
                color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        Text("Points for the hand itself: repeat counters and riichi sticks aren't included.", color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * One player's line in "Where the points went": the old score first, then the change pops in
 * and the score counts up (or down) to the new total.
 */
@Composable
private fun ScoreRow(vm: GameViewModel, name: String, before: Int, delta: Int, after: Int, serial: Int, seat: Int, ura: Boolean) {
    val animate = vm.animations && delta != 0
    val shown = remember(serial, seat) { Animatable(if (animate) before.toFloat() else after.toFloat()) }
    val pop = remember(serial, seat) { Animatable(if (animate) 0f else 1f) }
    // Wait until nothing covers the results (the "Hand unlocked!" card), so you see the count.
    val covered = vm.unlocks.isNotEmpty()
    // If a card covered the results, the ura dora reveal already played underneath it.
    val wasCovered = remember(serial, seat) { booleanArrayOf(false) }
    if (covered) wasCovered[0] = true
    LaunchedEffect(serial, seat, covered) {
        if (!animate || covered || shown.value.toInt() == after) return@LaunchedEffect
        // let the ura dora reveal above finish first
        delay((if (ura && !wasCovered[0]) 2600L else 500L) + 250L * seat)
        pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .45f, stiffness = 320f))
        delay(250)
        shown.animateTo(after.toFloat(), tween(1400, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val counting = shown.value.toInt() != after && delta != 0
    Row(Modifier.fillMaxWidth().padding(top = 6.dp).testTag("score-$seat"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, color = Palette.Ink, fontSize = 15.sp)
            if (delta != 0) Text("was ${fmt(before)}", color = Palette.InkDim, fontSize = 11.sp)
        }
        if (delta != 0) Text(
            (if (delta > 0) "+" else "") + fmt(delta),
            color = if (delta > 0) Palette.Good else Palette.Bad, fontSize = 16.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.padding(end = 12.dp).scale(pop.value.coerceAtLeast(0f)).alpha(pop.value.coerceIn(0f, 1f)),
        )
        Text(
            fmt(shown.value.toInt()),
            color = when { !counting -> Palette.Ink; delta > 0 -> Palette.Good; else -> Palette.Bad },
            fontSize = if (counting) 18.sp else 15.sp, fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun HandResultOverlay(vm: GameViewModel, g: Game, w: Dp) {
    val st = g.state
    val r = st.result ?: return
    val tile = (w - 56.dp) / 15f
    Column(Modifier.fillMaxSize().background(Palette.FeltDark).clickable(enabled = false) {}) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp)) {
            Text(st.handName + if (r.isDraw) ": draw" else ": hand over", color = Palette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            if (r.wins.isNotEmpty()) Text("Saved to your winning hands collection.", color = Palette.InkDim, fontSize = 12.sp)
            if (r.wins.isNotEmpty()) key(st.handSerial) { DoraReveal(vm, g, minOf(tile * 1.5f, 34.dp)) }
            Card {
                Text("Where the points went", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                for (p in st.active) {
                    ScoreRow(vm, PLAYER_NAMES[p], r.scoresBefore.getOrElse(p) { st.players[p].score - r.deltas[p] }, r.deltas[p], st.players[p].score, st.handSerial, p, r.uraIndicators.isNotEmpty())
                    for (line in pointLines(st, p)) Text(line, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Text(
                    if (r.dealerContinues) "${PLAYER_NAMES[st.dealer]} ${if (st.dealer == HUMAN) "stay" else "stays"} dealer and the repeat counter goes up."
                    else "The deal passes to ${PLAYER_NAMES[(st.dealer + 1) % 4]}.",
                    color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                )
            }
            for (win in r.wins) WinCard(vm, g, win, tile)
            if (r.isDraw) Card {
                Text("Nobody won before the wall ran out.", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                val ready = (0 until 4).filter { r.tenpai[it] }
                Text(
                    when (ready.size) {
                        0 -> "No one was ready (tenpai), so no points change hands."
                        4 -> "Everyone was ready (tenpai), so no points change hands."
                        else -> "Ready (tenpai): ${ready.joinToString(", ") { PLAYER_NAMES[it] }}. The players who were not ready pay them 3,000 points in total."
                    },
                    color = Palette.InkDim, fontSize = 14.sp, lineHeight = 19.sp,
                )
            }
            Card { EveryonesHands(vm, g, tile) }
            Spacer(Modifier.height(10.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton("Table", { vm.peekTable = true }, Modifier.weight(.7f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("Replay", { vm.screen = Screen.REPLAY }, Modifier.weight(.8f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("Scoring", vm::openScoring, Modifier.weight(.85f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("Saved", vm::openCollection, Modifier.weight(.7f), color = Palette.FeltLight, textColor = Palette.Ink)
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (vm.undoCount > 0) BigButton("↶ Undo", vm::undo, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("📋 Review", { vm.handReview()?.let { vm.openReview(it) } }, Modifier.weight(1.2f).testTag("open-review"), color = Palette.Blue, textColor = Color.White)
            BigButton("Continue", vm::nextHand, Modifier.weight(1.6f))
        }
    }
}

@Composable
fun GameOverOverlay(vm: GameViewModel, g: Game) {
    val rank = g.ranking()
    val place = rank.indexOf(HUMAN) + 1
    Column(Modifier.fillMaxSize().background(Palette.FeltDark).clickable(enabled = false) {}.padding(20.dp), verticalArrangement = Arrangement.Center) {
        Text("Game over", color = Palette.Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Text(
            "You finished in ${listOf("1st", "2nd", "3rd", "4th")[place - 1]} place." + if (place == 1) " Well played!" else "",
            color = if (place == 1) Palette.Good else Palette.InkDim, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp),
        )
        rank.forEachIndexed { i, p ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (p == HUMAN) Palette.FeltLight else Palette.Panel).padding(14.dp),
            ) {
                Text("${i + 1}.  ${PLAYER_NAMES[p]}", color = Palette.Ink, fontSize = 17.sp, modifier = Modifier.weight(1f))
                Text(fmt(g.state.players[p].score), color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(20.dp))
        BigButton("New game", vm::newGame, Modifier.fillMaxWidth())
        if (vm.undoCount > 0) {
            Spacer(Modifier.height(10.dp))
            BigButton("↶ Undo my last move", vm::undo, Modifier.fillMaxWidth(), color = Palette.FeltLight, textColor = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        Spacer(Modifier.height(8.dp))
        BigButton("📋 Review the last hand", { vm.handReview()?.let { vm.openReview(it) } }, Modifier.fillMaxWidth(), color = Palette.Blue, textColor = Color.White)
        Spacer(Modifier.height(8.dp))
        BigButton("Main menu", vm::quitToHome, Modifier.fillMaxWidth(), color = Palette.FeltLight, textColor = Palette.Ink)
    }
}

/** Explains each line of the points table: riichi bets, payments and sticks. */
private fun pointLines(st: mahjong.engine.GameState, p: Int): List<String> {
    val r = st.result ?: return emptyList()
    val pl = st.players[p]
    val out = ArrayList<String>()
    if (pl.riichi && !pl.riichiPending) out.add("Riichi bet: −1,000, put on the table when they declared (already taken from the score during the hand).")
    if (pl.riichi && pl.riichiPending) out.add("Their riichi discard was won on, so the riichi bet was never paid.")
    for (w in r.wins) {
        if (w.winner == p) {
            val hand = w.deltas[p] - w.riichiSticksWon * 1000
            out.add("Won ${fmt(hand)} for the hand" + (if (w.honba > 0) " (including ${fmt(300 * w.honba)} for repeats)" else "") +
                (if (w.riichiSticksWon > 0) " + ${fmt(w.riichiSticksWon * 1000)} from ${w.riichiSticksWon} riichi stick${if (w.riichiSticksWon == 1) "" else "s"} on the table${if (pl.riichi && !pl.riichiPending) " (one of them their own)" else ""}." else "."))
        } else if (w.deltas[p] < 0) {
            out.add(if (w.loser == p) "Paid ${fmt(-w.deltas[p])} to ${PLAYER_NAMES[w.winner]}: their winning tile was this player's discard, so they pay it all."
                else "Paid ${fmt(-w.deltas[p])} as their share of ${PLAYER_NAMES[w.winner]}'s tsumo" + (if (p == st.dealer) " (the dealer pays double)." else "."))
        }
    }
    if (r.isDraw && r.deltas[p] != 0) out.add(if (r.deltas[p] > 0) "Was ready at the draw: receives ${fmt(r.deltas[p])}." else "Was not ready at the draw: pays ${fmt(-r.deltas[p])}.")
    return out
}

/** Every player's final hand, revealed one after another, with how close each one was. */
@Composable
private fun EveryonesHands(vm: GameViewModel, g: Game, tile: Dp) {
    val st = g.state
    val r = st.result ?: return
    Text("Everyone's hands", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text("Study what the others were holding. Open \"Replay\" to step through the whole hand and see what each player was thinking.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    val order = (r.wins.map { it.winner } + st.active).distinct()
    order.forEachIndexed { i, p ->
        val reveal = remember(st.handSerial, p) { Animatable(0f) }
        LaunchedEffect(st.handSerial, p) { delay(250L + 450L * i); reveal.animateTo(1f, tween(400)) }
        val pl = st.players[p]
        val hand = r.hands[p].let { h -> if (r.wins.any { it.winner == p && it.loser < 0 }) h else h }
        val win = r.wins.firstOrNull { it.winner == p }
        val conc = win?.hand ?: hand
        val status = when {
            win != null -> "Won with ${win.score.yaku.joinToString(", ") { it.yaku.english }}"
            else -> {
                val c = mahjong.engine.Tiles.counts(conc)
                val waits = mahjong.engine.Shanten.waits(c, pl.melds.size)
                val sh = mahjong.engine.Shanten.shanten(c, pl.melds.size)
                when {
                    conc.size + pl.melds.size * 3 != 13 -> ""
                    waits.isNotEmpty() -> "Was ready, waiting on ${waits.joinToString(", ") { Tiles.name(it) }}"
                    else -> "Was $sh tile${if (sh == 1) "" else "s"} from ready"
                }
            }
        }
        Column(Modifier.padding(top = 8.dp).graphicsLayer { alpha = reveal.value; translationX = (1f - reveal.value) * 60f }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(PLAYER_NAMES[p], color = if (win != null) Palette.Good else Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (pl.riichi) Text("  RIICHI", color = Palette.Bad, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                for (t in conc.sorted()) TileView(t, tile, labels = vm.labels)
                if (win != null) { Spacer(Modifier.width(4.dp)); TileView(win.winTile, tile, labels = vm.labels, outline = Palette.Gold) }
            }
            if (pl.melds.isNotEmpty()) Row(Modifier.padding(top = 2.dp)) { for (m in pl.melds) MeldView(m, p, tile * .9f, vm.labels, Modifier.padding(end = 4.dp)) }
            if (status.isNotEmpty()) Text(status, color = Palette.InkDim, fontSize = 12.sp)
        }
    }
}

/** One flipping tile: face down first, then it turns over (around its vertical axis) to show [kind]. */
@Composable
private fun FlipTile(kind: Int, width: Dp, open: Boolean, labels: Boolean, animate: Boolean, outline: Color? = null, tint: Color? = null) {
    val turn = remember { Animatable(if (open && !animate) 180f else 0f) }
    LaunchedEffect(open) { if (open) { if (animate) turn.animateTo(180f, tween(650)) else turn.snapTo(180f) } }
    val a = turn.value
    Box(Modifier.graphicsLayer { rotationY = a; cameraDistance = 12f * density }) {
        if (a < 90f) TileView(kind, width, labels = labels, faceDown = true)
        else Box(Modifier.graphicsLayer { rotationY = 180f }) { TileView(kind, width, labels = labels, outline = outline, tint = tint) }
    }
}

/**
 * The end-of-hand bonus-tile reveal: the dora indicators and their bonus tiles, then, when a winner
 * declared riichi, the tiles underneath are turned over one by one to show the ura-dora.
 */
@Composable
private fun DoraReveal(vm: GameViewModel, g: Game, tile: Dp) {
    val st = g.state
    val r = st.result ?: return
    val inds = st.revealedDora
    val ura = r.uraIndicators
    val riichiWinners = r.wins.filter { st.players[it.winner].riichi || it.score.yaku.any { y -> y.yaku == mahjong.engine.Yaku.RIICHI || y.yaku == mahjong.engine.Yaku.DOUBLE_RIICHI } }
    // steps: each dora appears, then each ura flips
    val total = inds.size + ura.size
    var step by remember { mutableIntStateOf(if (vm.animations) 0 else total) }
    LaunchedEffect(Unit) {
        if (!vm.animations) return@LaunchedEffect
        delay(400)
        while (step < total) { delay(if (step < inds.size) 450 else 1100); step++ }
    }
    // The messages wait until the tile has finished turning over.
    var settled by remember { mutableIntStateOf(step) }
    LaunchedEffect(step) { if (vm.animations && step > 0) delay(700); settled = step }
    fun held(w: WinInfo, k: Int) = (w.hand + w.winTile + w.melds.flatMap { it.tiles }).count { it == k }
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
            .clickable { step = total }.padding(12.dp).testTag("dora-reveal"),
    ) {
        Text("Bonus tiles", color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Black)
        Text(if (step < total) "Tap to show them all at once." else "The indicator points to the next tile: that tile is the bonus.",
            color = Palette.InkDim, fontSize = 12.sp)
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.padding(end = 6.dp)) {
                Text("Dora", color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.height(tile * 1.36f).padding(top = tile * .4f))
                if (ura.isNotEmpty()) Text("Ura", color = Palette.Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = tile * .5f))
            }
            inds.forEachIndexed { i, ind ->
                Column(Modifier.padding(end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FlipTile(ind, tile * .8f, step > i, vm.labels, vm.animations)
                        Text("→", color = Palette.Gold, fontSize = 12.sp)
                        FlipTile(Tiles.doraFor(ind), tile, step > i, vm.labels, vm.animations, outline = Palette.Gold, tint = Color(0xFFFFF1C4))
                    }
                    // the ura indicator lies under this dora indicator
                    if (i < ura.size) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val open = step > inds.size + i
                        FlipTile(ura[i], tile * .8f, open, vm.labels, vm.animations)
                        Text("→", color = if (open) Palette.Blue else Color.Transparent, fontSize = 12.sp)
                        FlipTile(Tiles.doraFor(ura[i]), tile, open, vm.labels, vm.animations, outline = Palette.Blue, tint = Color(0xFFDDEBFF))
                    }
                }
            }
        }
        // what the dora gave each winner
        if (settled >= inds.size) for (w in r.wins) {
            val hits = inds.sumOf { held(w, Tiles.doraFor(it)) }
            val who = if (w.winner == HUMAN) "You hold" else "${PLAYER_NAMES[w.winner]} holds"
            Text(if (hits > 0) "$who $hits dora: +$hits han!" else "$who no dora.", color = if (hits > 0) Palette.Gold else Palette.InkDim,
                fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        }
        if (ura.isNotEmpty()) {
            if (settled >= inds.size && settled < total) Text("Riichi win! Turning over the tiles underneath the indicators… (${settled - inds.size} of ${ura.size})",
                color = Palette.Blue, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            if (settled >= total) for (w in riichiWinners) {
                val hits = ura.sumOf { held(w, Tiles.doraFor(it)) }
                val who = if (w.winner == HUMAN) "You" else PLAYER_NAMES[w.winner]
                Text(if (hits > 0) "Ura-dora! $who ${if (w.winner == HUMAN) "hold" else "holds"} $hits: +$hits han, a lucky surprise!" else "Ura-dora: no luck this time for $who.",
                    color = if (hits > 0) Palette.Blue else Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }
            if (settled >= total) Text("Ura-dora only count for a player who declared riichi. Each kan added one more pair of indicators.",
                color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 4.dp))
        } else if (settled >= total) Text("No riichi winner, so the tiles under the indicators (ura-dora) stay hidden.",
            color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

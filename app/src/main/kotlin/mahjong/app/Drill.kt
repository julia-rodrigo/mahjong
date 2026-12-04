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

/** Wall practice: alone, or with 1 to 3 computer players. Every discard is graded. */
@Composable
fun DrillScreen(vm: GameViewModel) {
    var players by remember { mutableIntStateOf(1) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Players:", color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            for (n in 1..4) {
                val on = n == players
                Text("$n", color = if (on) Palette.OnGold else Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("players-$n").padding(start = 8.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Gold else Palette.FeltDark)
                        .clickable { players = n }.padding(horizontal = 14.dp, vertical = 5.dp))
            }
            Spacer(Modifier.weight(1f))
            TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
        }
        androidx.compose.runtime.key(players) {
            var intro by remember { mutableStateOf(true) }
            if (intro) LevelIntro(players, Modifier.weight(1f)) { intro = false }
            else if (players == 1) SoloDrillView(vm, Modifier.weight(1f), onNext = { players = 2 })
            else TablePractice(vm, players, Modifier.weight(1f), onNext = { if (players < 4) players++ })
        }
    }
}

private val LEVELS = listOf(
    Triple("Just you and the wall", "Draw a tile, discard a tile, and try to make 4 sets and a pair. Every discard is graded, so you learn which tiles to keep.",
        listOf("Keep tiles that connect with others", "Throw lone winds and dragons early", "Try to finish within 18 draws")),
    Triple("Aki joins the table", "Now you take turns: you, then Aki. Aki's discards appear in Aki's own pile.",
        listOf("Tiles Aki throws away are 100% safe against Aki", "They show what Aki does NOT need", "If Aki discards your winning tile, you can call Ron", "Copies in Aki's pile can't be drawn any more")),
    Triple("Ren joins too", "Three players: more discards to read, and the wall runs out faster.",
        listOf("Watch two discard piles", "When someone declares riichi, prefer tiles already in their pile", "Fewer draws each: aim for quicker hands")),
    Triple("The full table", "Four players: this is real riichi mahjong.",
        listOf("Count tiles across all piles", "Read who is close to winning", "When you're ready, try a real game with calls")),
)

/** What is new at this practice level. */
@Composable
private fun LevelIntro(players: Int, modifier: Modifier, onStart: () -> Unit) {
    val (title, body, points) = LEVELS[players - 1]
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Level $players of 4", color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Palette.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(body, color = Palette.Ink, fontSize = 17.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 10.dp))
        Text("What to look for", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        for (p in points) Text("•  $p", color = Palette.Ink, fontSize = 16.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.padding(top = 14.dp)) {
            for (seat in 0 until 4) {
                val here = seat < players
                Text(if (here) PLAYER_NAMES[seat].substringBefore(" ") else "–", color = if (here) Palette.OnGold else Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(12.dp)).background(if (here) Palette.Gold else Palette.FeltDark).padding(horizontal = 12.dp, vertical = 6.dp))
            }
        }
        BigButton("Start practising", onStart, Modifier.testTag("start-level").padding(top = 24.dp).fillMaxWidth())
    }
}

/** At the end of a practice hand: move up a level, or play a real game at this table size. */
@Composable
private fun NextSteps(vm: GameViewModel, players: Int, onNext: () -> Unit, onAgain: () -> Unit) {
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(10.dp)) {
        Text("What next?", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        BigButton("Practise again with $players player${if (players == 1) "" else "s"}", onAgain, Modifier.padding(top = 6.dp).fillMaxWidth(), color = Palette.FeltLight, textColor = Palette.Ink)
        if (players < 4) BigButton("Add a player (${players + 1} players)", onNext, Modifier.testTag("add-player").padding(top = 6.dp).fillMaxWidth())
        if (players >= 2) BigButton("Play a real game with $players players", {
            vm.setPlayersPref(players); vm.finishLesson(); vm.newGame()
        }, Modifier.padding(top = 6.dp).fillMaxWidth(), color = Palette.Good, textColor = Palette.OnGold)
        if (players >= 2) Text("A real game adds chi, pon and kan, points and several hands.", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoloDrillView(vm: GameViewModel, modifier: Modifier, onNext: () -> Unit) {
    var drill by remember { mutableStateOf(SoloDrill()) }
    var v by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(-1) }
    var hint by remember { mutableStateOf(false) }
    var riichiMode by remember { mutableStateOf(false) }
    val d = drill
    // A finished practice hand counts towards the roadmap's discarding step.
    androidx.compose.runtime.LaunchedEffect(d, d.over) { if (d.over) vm.progress.update(vm.viewModelScopePublic) { drills++ } }
    val opts = remember(v, d) { if (d.over) emptyList() else d.options() }
    val bestTiles = opts.filter { it.rank == 1 }.map { it.tile }.toSet()
    val riichiTiles = remember(v, d) { if (d.over) emptyList() else d.riichiTiles() }
    fun act(tile: Int) {
        d.discard(tile, declareRiichi = riichiMode)
        selected = -1; hint = false; riichiMode = false; v++
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 20f) / 14.6f, 44f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Discard practice", color = Palette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Draw ${d.draws} of ${d.maxDraws} · best discards ${d.bestCount} of ${d.graded}" +
                        (if (d.graded > 0) " (${d.bestCount * 100 / d.graded}%)" else ""), color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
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
                if (d.over) NextSteps(vm, 1, onNext) { drill = SoloDrill(); v++; selected = -1 }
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

/** One graded discard at a practice table. */
private class TableFeedback(val tile: Int, val rank: Int, val of: Int, val best: Int, val isBest: Boolean, val text: String)

/**
 * Wall practice with computer players: everyone draws from the same wall, nobody calls chi/pon/kan,
 * riichi and wins work as usual. Your discards are graded.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TablePractice(vm: GameViewModel, players: Int, modifier: Modifier, onNext: () -> Unit) {
    var game by remember { mutableStateOf(mahjong.engine.Game.create(mahjong.engine.GameConfig(players = players))) }
    var v by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(-1) }
    var riichiMode by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<TableFeedback?>(null) }
    var graded by remember { mutableIntStateOf(0) }
    var best by remember { mutableIntStateOf(0) }
    val g = game
    val st = g.state
    val names = PLAYER_NAMES
    val calls = setOf<mahjong.engine.Action>(mahjong.engine.Action.Pon, mahjong.engine.Action.OpenKan)
    fun noCalls(p: Int, a: mahjong.engine.Action): mahjong.engine.Action = when {
        a in calls || a is mahjong.engine.Action.Chi -> mahjong.engine.Action.Pass
        a is mahjong.engine.Action.ClosedKan || a is mahjong.engine.Action.AddedKan ->
            if (st.players[p].riichi) mahjong.engine.Action.Discard(st.players[p].drawn)
            else mahjong.engine.Action.Discard(mahjong.engine.Analysis.discardOptions(g, p).first().tile)
        else -> a
    }
    // the other players, and automatic passes for you when you could only call
    androidx.compose.runtime.LaunchedEffect(g, v) {
        while (st.phase == mahjong.engine.Phase.DISCARD || st.phase == mahjong.engine.Phase.RESPOND) {
            val actors = g.actors()
            if (st.phase == mahjong.engine.Phase.RESPOND) {
                for (p in actors.filter { it != HUMAN }) g.act(p, noCalls(p, mahjong.engine.Ai.decide(g, p, mahjong.engine.Difficulty.NORMAL)))
                if (st.phase == mahjong.engine.Phase.RESPOND && HUMAN in g.actors() && mahjong.engine.Action.Ron !in g.legalActions(HUMAN)) g.act(HUMAN, mahjong.engine.Action.Pass)
                v++
                if (st.phase == mahjong.engine.Phase.RESPOND && HUMAN in g.actors()) break
                continue
            }
            val p = actors.first()
            if (p == HUMAN) break
            kotlinx.coroutines.delay(650)
            g.act(p, noCalls(p, mahjong.engine.Ai.decide(g, p, mahjong.engine.Difficulty.NORMAL)))
            v++
        }
    }
    val myTurn = st.phase == mahjong.engine.Phase.DISCARD && st.turn == HUMAN
    val acts = if (HUMAN in g.actors()) g.legalActions(HUMAN) else emptyList()
    val rows = remember(v, g) { if (myTurn && !st.players[HUMAN].riichi) mahjong.engine.Coach.compare(g, HUMAN, mahjong.engine.Analysis.discardOptions(g, HUMAN).first().tile, names).first else emptyList() }
    val bestTiles = rows.filter { r -> rows.firstOrNull()?.let { r.shanten == it.shanten && r.ukeire == it.ukeire } == true }.map { it.tile }.toSet()
    fun doDiscard(tile: Int) {
        val pl = st.players[HUMAN]
        if (!pl.riichi && rows.isNotEmpty()) {
            val chosen = rows.first { it.tile == tile }
            val top = rows.first()
            val isBest = tile in bestTiles
            graded++
            if (isBest) best++
            feedback = TableFeedback(tile, if (isBest) 1 else chosen.rank, rows.size, top.tile, isBest,
                if (isBest) "Best choice! ${chosen.text.removePrefix("Suggested. ")}" else "Ranked #${chosen.rank} of ${rows.size}. ${chosen.text} Best was ${Tiles.name(top.tile)}: ${top.text.removePrefix("Suggested. ")}")
        }
        g.act(HUMAN, if (riichiMode) mahjong.engine.Action.Riichi(tile) else mahjong.engine.Action.Discard(tile))
        selected = -1; riichiMode = false; hint = false; v++
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 20f) / 14.6f, 44f).dp
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 16.dp, top = 2.dp)) {
                Text("Wall practice · $players players", color = Palette.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("${st.wall.size} tiles left · best discards $best of $graded" + (if (graded > 0) " (${best * 100 / graded}%)" else ""),
                    color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
                Text("Everyone draws from the same wall. No chi, pon or kan in practice: focus on what to discard, and watch what the others throw away.",
                    color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
                for (p in st.active) {
                    val pl = st.players[p]
                    val turn = st.phase == mahjong.engine.Phase.DISCARD && st.turn == p
                    Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Table)
                        .border(2.dp, if (turn) Palette.Gold else Color.Transparent, RoundedCornerShape(10.dp)).padding(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(if (p == HUMAN) "Your discards" else "${names[p]}'s discards", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            if (pl.riichi) Text("  RIICHI", color = Palette.Bad, fontSize = 12.sp, fontWeight = FontWeight.Black)
                            if (turn && p != HUMAN) Text("  thinking…", color = Palette.InkDim, fontSize = 11.sp)
                        }
                        FlowRow {
                            if (pl.discards.isEmpty()) Text("(none yet)", color = Palette.InkDim, fontSize = 11.sp)
                            for (dd in pl.discards) TileView(dd.tile, tile * .62f, labels = vm.labels, landscape = dd.riichi, faceTurn = 1)
                        }
                        if (st.phase == mahjong.engine.Phase.HAND_END && p != HUMAN) {
                            Text("Their hand:", color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                            Row { for (t in pl.hand.sorted()) TileView(t, tile * .62f, labels = vm.labels) }
                        }
                    }
                }
                val r = st.result
                if (r != null) {
                    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(10.dp)) {
                        if (r.isDraw) Text("The wall ran out: a draw.", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        for (w in r.wins) {
                            Text(
                                (if (w.winner == HUMAN) "You won" else "${names[w.winner]} won") + " by " +
                                    (if (w.loser < 0) "tsumo" else "ron on ${if (w.loser == HUMAN) "your" else names[w.loser] + "'s"} ${Tiles.name(w.winTile)}") + "!",
                                color = if (w.winner == HUMAN) Palette.Good else Palette.Warn, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            )
                            Text(Reader.describe(w.score), color = Palette.Ink, fontSize = 13.sp)
                        }
                        Text("Your best-discard score: $best of $graded.", color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    NextSteps(vm, players, onNext) { game = mahjong.engine.Game.create(mahjong.engine.GameConfig(players = players)); feedback = null; graded = 0; best = 0; v++ }
                }
                feedback?.let { f ->
                    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
                        .border(2.dp, if (f.isBest) Palette.Good else Palette.Warn, RoundedCornerShape(12.dp)).padding(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Your last discard: ", color = Palette.InkDim, fontSize = 13.sp)
                            TileView(f.tile, 22.dp, labels = vm.labels)
                        }
                        Text(f.text, color = if (f.isBest) Palette.Good else Palette.Warn, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                if (hint && bestTiles.isNotEmpty()) Text("Hint: the best discards are ${Tiles.names(bestTiles.toList())} (green outline).", color = Palette.Good, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.padding(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    st.phase == mahjong.engine.Phase.HAND_END || st.phase == mahjong.engine.Phase.GAME_END ->
                        BigButton("New practice hand", { game = mahjong.engine.Game.create(mahjong.engine.GameConfig(players = players)); feedback = null; v++ }, Modifier.weight(1f))
                    mahjong.engine.Action.Ron in acts -> {
                        BigButton("Ron!", { g.act(HUMAN, mahjong.engine.Action.Ron); v++ }, Modifier.weight(1f), color = Palette.Bad, textColor = Color.White)
                        BigButton("Pass", { g.act(HUMAN, mahjong.engine.Action.Pass); v++ }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    }
                    myTurn -> {
                        if (mahjong.engine.Action.Tsumo in acts) BigButton("Tsumo!", { g.act(HUMAN, mahjong.engine.Action.Tsumo); v++ }, Modifier.weight(1f), color = Palette.Bad, textColor = Color.White)
                        if (acts.any { it is mahjong.engine.Action.Riichi }) BigButton(if (riichiMode) "Cancel riichi" else "Riichi", { riichiMode = !riichiMode; selected = -1 }, Modifier.weight(1f), color = Color(0xFFFF9F1C))
                        if (!st.players[HUMAN].riichi) BigButton(if (hint) "Hide hint" else "Hint", { hint = !hint }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                    }
                    else -> Text("Waiting for the other players…", color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
            }
            val pl = st.players[HUMAN]
            val allowed = acts.mapNotNull { a -> when (a) { is mahjong.engine.Action.Discard -> if (!riichiMode) a.tile else null; is mahjong.engine.Action.Riichi -> if (riichiMode) a.tile else null; else -> null } }.toSet()
            Row(Modifier.fillMaxWidth().background(Palette.FeltDark).padding(top = 16.dp, bottom = 10.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center) {
                pl.hand.forEachIndexed { i, t ->
                    val isDrawn = pl.drawn >= 0 && i == pl.hand.size - 1
                    if (isDrawn) Spacer(Modifier.width(tile * .3f))
                    val canTap = myTurn && t in allowed
                    val sel = selected == t
                    TileView(
                        t, tile, labels = vm.labels, dim = myTurn && !canTap,
                        outline = when { sel -> Palette.Gold; hint && t in bestTiles -> Palette.Good; else -> null },
                        modifier = Modifier.testTag("table-tile").offset(y = if (sel) (-10).dp else 0.dp).clickable(enabled = canTap) {
                            if (selected == t || allowed.size == 1) doDiscard(t) else selected = t
                        },
                    )
                }
            }
        }
    }
}

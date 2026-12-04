package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.DiscardQuestion
import mahjong.engine.Examples
import mahjong.engine.Meld
import mahjong.engine.MeldType
import mahjong.engine.QuizMaker
import mahjong.engine.QuizQuestion
import mahjong.engine.Tiles
import mahjong.engine.WaitQuestion
import mahjong.engine.Yaku
import mahjong.engine.YakuQuestion
import kotlin.random.Random

@Composable
private fun TileChoice(kind: Int, tile: Dp, labels: Boolean, state: Int, onClick: () -> Unit) {
    // state: 0 = not answered, 1 = the right answer, 2 = picked and wrong, 3 = other after answering
    val border = when (state) { 1 -> Palette.Good; 2 -> Palette.Bad; else -> Color.Transparent }
    Box(
        Modifier.testTag("option").clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).border(3.dp, border, RoundedCornerShape(10.dp))
            .clickable(enabled = state == 0, onClick = onClick).padding(8.dp),
    ) { TileView(kind, tile, labels = labels, dim = state == 3) }
}

@Composable
private fun TextChoice(text: String, state: Int, onClick: () -> Unit) {
    val border = when (state) { 1 -> Palette.Good; 2 -> Palette.Bad; else -> Color.Transparent }
    Text(
        text, color = if (state == 3) Palette.InkDim else Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag("option").padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark)
            .border(3.dp, border, RoundedCornerShape(10.dp)).clickable(enabled = state == 0, onClick = onClick).padding(14.dp),
    )
}

@Composable
private fun Groups(groups: List<List<Int>>, tile: Dp, labels: Boolean, highlight: Int) {
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        var marked = false
        for (g in groups) {
            Row(Modifier.padding(end = 5.dp)) {
                for (t in g) {
                    val hl = !marked && t == highlight
                    if (hl) marked = true
                    TileView(t, tile, labels = labels, outline = if (hl) Palette.Gold else null)
                }
            }
        }
    }
}

/** Short quizzes: find the winning tile, name the yaku, pick the best discard. */
@Composable
fun QuizScreen(vm: GameViewModel) {
    val rng = remember { Random(System.nanoTime()) }
    var kind by remember { mutableStateOf(QuizMaker.Kind.MIXED) }
    var q by remember { mutableStateOf<QuizQuestion>(QuizMaker.make(QuizMaker.Kind.MIXED, rng)) }
    var picked by remember { mutableStateOf<Any?>(null) }
    var right by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    fun next(k: QuizMaker.Kind = kind) { q = QuizMaker.make(k, rng); picked = null }
    fun answer(choice: Any, correct: Boolean) {
        if (picked != null) return
        picked = choice; total++
        if (correct) {
            right++
            val k = when (q) { is YakuQuestion -> "yaku"; is DiscardQuestion -> "discard"; else -> "wait" }
            vm.progress.update(vm.viewModelScopePublic) { quiz[k] = (quiz[k] ?: 0) + 1 }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tile = minOf((maxWidth.value - 40f) / 14.5f, 28f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Quick quiz", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(if (total == 0) "Answer as many as you like" else "$right of $total right", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((k, label) in listOf(QuizMaker.Kind.MIXED to "Mixed", QuizMaker.Kind.WAITS to "Winning tile", QuizMaker.Kind.YAKU to "Name the yaku", QuizMaker.Kind.DISCARD to "Best discard")) {
                    val on = k == kind
                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Palette.OnGold else Palette.Ink,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Gold else Palette.FeltDark)
                            .clickable { kind = k; next(k) }.padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                when (val x = q) {
                    is WaitQuestion -> WaitQ(vm, x, tile, picked) { c -> answer(c, c == x.answer) }
                    is YakuQuestion -> YakuQ(vm, x, tile, picked) { c -> answer(c, c in x.correct) }
                    is DiscardQuestion -> DiscardQ(vm, x, tile, picked) { c -> answer(c, c == x.answer) }
                }
                Spacer(Modifier.height(16.dp))
            }
            if (picked != null) BigButton("Next question", { next() }, Modifier.fillMaxWidth().padding(10.dp))
        }
    }
}

@Composable
private fun Verdict(ok: Boolean, text: String) {
    Text((if (ok) "Correct! " else "Not quite. ") + text, color = if (ok) Palette.Good else Palette.Warn, fontSize = 15.sp, lineHeight = 20.sp,
        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun WaitQ(vm: GameViewModel, q: WaitQuestion, tile: Dp, picked: Any?, onPick: (Int) -> Unit) {
    Text("Which tile completes this hand?", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    Text("The hand is ready (one tile away). Find the tile that makes four sets and a pair.", color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp)
    Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState())) { for (t in q.hand) TileView(t, tile, labels = vm.labels) }
    Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (o in q.options) TileChoice(o, 40.dp, vm.labels, stateOf(picked, o, q.answer)) { onPick(o) }
    }
    if (picked != null) {
        Verdict(picked == q.answer, if (q.waits.size == 1) "Only ${Tiles.name(q.answer)} wins." else "This hand wins on ${q.waits.size} different tiles: ${Tiles.names(q.waits)}.")
        for (w in q.waits) {
            Text("With ${Tiles.name(w)}:", color = Palette.Ink, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            Groups(q.completions[w] ?: emptyList(), tile * .9f, vm.labels, w)
        }
        Text("Tip: look for a set that is missing one tile (like 4-5 waiting for 3 or 6), or a lone tile that needs a partner to become the pair.",
            color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun stateOf(picked: Any?, option: Any, answer: Any): Int = when {
    picked == null -> 0
    option == answer -> 1
    option == picked -> 2
    else -> 3
}

@Composable
private fun YakuQ(vm: GameViewModel, q: YakuQuestion, tile: Dp, picked: Any?, onPick: (Yaku) -> Unit) {
    val e = q.example
    Text("Which yaku does this hand have?", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
        for (t in e.concealed) TileView(t, tile, labels = vm.labels)
        Spacer(Modifier.width(tile * .25f))
        TileView(e.winTile, tile, labels = vm.labels, outline = Palette.Gold)
        for (m in e.meldList) MeldView(m, 1, tile * .9f, vm.labels, Modifier.padding(start = 5.dp))
    }
    Text("Winning tile (gold): ${e.situation}.", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
    val answer = q.options.first { it in q.correct }
    for (o in q.options) TextChoice("${o.english} (${o.japanese})", stateOf(picked, o, answer)) { onPick(o) }
    if (picked != null) {
        Verdict(picked in q.correct, "${answer.english}: ${answer.desc}")
        ExampleCard(e, vm.labels, tile * .85f, details = true, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun DiscardQ(vm: GameViewModel, q: DiscardQuestion, tile: Dp, picked: Any?, onPick: (Int) -> Unit) {
    Text("Which tile should you discard?", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
    Text("You just drew the tile on the right. Pick the discard that keeps your hand closest to ready, with the most useful tiles.",
        color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp)
    Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState())) {
        for (t in q.hand) TileView(t, tile, labels = vm.labels)
        Spacer(Modifier.width(tile * .3f))
        TileView(q.drawn, tile, labels = vm.labels)
    }
    Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (o in q.options) TileChoice(o, 40.dp, vm.labels, stateOf(picked, o, q.answer)) { onPick(o) }
    }
    if (picked != null) {
        Verdict(picked == q.answer, "The best discard is ${Tiles.name(q.answer)}. ${q.status}")
        Text(q.summary, color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        for (r in q.rows.filter { it.tile in q.options }) {
            Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(8.dp)) {
                TileView(r.tile, 24.dp, labels = vm.labels, outline = if (r.recommended) Palette.Good else null)
                Text(r.text, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** Step by step: what a Tsumo Rinshan Kaihou win looks like. */
@Composable
fun RinshanSteps(labels: Boolean, tile: Dp) {
    val hand = Tiles.parse("123m55p456s78s")
    val kan = Meld(MeldType.CLOSED_KAN, Tiles.parse("9999p"))
    val win = Tiles.parse("9s")[0]
    @Composable fun Step(n: Int, title: String, body: String, content: @Composable () -> Unit) {
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(10.dp)) {
            Text("$n. $title", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(vertical = 6.dp)) { content() }
            Text(body, color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
    Step(1, "You hold four of the same tile", "Four 9-pin. You can declare a kan: a set of four.") {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (t in hand) TileView(t, tile, labels = labels)
            Spacer(Modifier.width(tile * .3f))
            for (t in Tiles.parse("9999p")) TileView(t, tile, labels = labels, outline = Palette.Blue)
        }
    }
    Step(2, "Declare KAN and draw from the dead wall", "The four tiles are set aside (two face down for a concealed kan). Your hand is now one tile short, so you draw a replacement from the dead wall, the part of the wall nobody normally draws from.") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MeldView(kan, 0, tile, labels)
            Spacer(Modifier.width(14.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row {
                    repeat(6) { TileView(0, tile * .7f, faceDown = true) }
                    TileView(0, tile * .7f, faceDown = true, outline = Palette.Gold)
                }
                Text("dead wall · replacement tile (gold)", color = Palette.InkDim, fontSize = 10.sp)
            }
        }
    }
    Step(3, "The replacement tile completes your hand: TSUMO!", "It is 9-sou, which finishes 7-8-9 of bamboo. Winning on the replacement tile is Rinshan Kaihou (1 han). You drew it yourself, so it is a tsumo win, and your hand is still closed, so Self-Draw adds 1 more han.") {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
            for (t in hand) TileView(t, tile, labels = labels)
            Spacer(Modifier.width(tile * .25f))
            TileView(win, tile, labels = labels, outline = Palette.Gold)
            Spacer(Modifier.width(6.dp))
            MeldView(kan, 0, tile, labels)
        }
    }
    Step(4, "And if the replacement tile does not help?", "Nothing bad happens. You keep it, discard a tile as on any normal turn, and play goes on: you made a kan but missed the bonus. Only calling \"Tsumo\" on a tile that does not complete your hand is a mistake (a penalty in real games), and the app only shows the Tsumo button when your hand really is complete.") {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
            for (t in hand) TileView(t, tile, labels = labels)
            Spacer(Modifier.width(tile * .25f))
            TileView(Tiles.NORTH, tile, labels = labels, outline = Palette.Warn)
            Spacer(Modifier.width(6.dp))
            MeldView(kan, 0, tile, labels)
        }
    }
}

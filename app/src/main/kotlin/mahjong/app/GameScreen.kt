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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mahjong.engine.Action
import mahjong.engine.Reader
import mahjong.engine.ScoreMath
import mahjong.engine.Advice
import mahjong.engine.Analysis
import mahjong.engine.Coach
import mahjong.engine.Game
import mahjong.engine.GameState
import mahjong.engine.Glossary
import mahjong.engine.HandPlan
import mahjong.engine.Phase
import mahjong.engine.Shanten
import mahjong.engine.Tiles
import mahjong.engine.Tutor
import mahjong.engine.Verdict

fun fmt(n: Int): String = "%,d".format(n)

@Composable
fun GameScreen(vm: GameViewModel) {
    val v = vm.version
    val g = vm.game ?: return
    val st = g.state
    var menu by remember { mutableStateOf(false) }
    var standings by remember { mutableStateOf(false) }
    var doraHelp by remember { mutableStateOf(false) }
    val anim = remember(g) { TableAnimator() }
    vm.animator = anim
    anim.density = LocalDensity.current.density
    LaunchedEffect(g) { anim.run(g) { vm.animations } }
    val advice = remember(v) { vm.advice() }
    val shown = if (vm.tutorShows(g)) advice else null

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { anim.rootOrigin = it.positionInRoot() }) {
        val w = maxWidth.value
        val h = maxHeight.value
        val handTile = minOf((w - 16f) / 14.6f, 44f)
        val meldTile = handTile * .7f
        val fixed = 44f + 54f + (meldTile * 1.36f + 12f) + (handTile * 1.36f + 40f + (if (vm.groupHand) 10f else 0f)) + (if (vm.tutorLevel != TutorLevel.OFF && vm.showWorth) (if (vm.worthOpen) 150f else 44f) else 0f) + (if (vm.guided && vm.guideSay != null) 120f else 0f)
        // The starting-hand panel needs room for its title, shuffle options and pinned buttons.
        val panelMin = if (vm.startPanel) 300f else if (vm.tutorCollapsed) 60f else 190f
        val geo = remember(w, h, panelMin) { TableGeometry.fit(w - 4f, h - fixed - panelMin) }
        anim.geo = geo
        Column(Modifier.fillMaxSize()) {
            key(v) { Header(st, vm.labels, { standings = true }, { menu = true }, { doraHelp = true }) }
            // The guided tutor speaks from the top of the screen, above the hints, never over the table.
            if (vm.guided) GuideBubble(vm)
            // Notices and yaku cards take the place of the hints, so they never cover the table.
            val notice = vm.notice
            val slot = if (!vm.tutorCollapsed || (vm.startPanel && notice == null)) Modifier.weight(1f).heightIn(min = if (vm.startPanel) 240.dp else 0.dp)
                else Modifier.heightIn(max = 170.dp)
            when {
                notice != null -> key(notice.id) { NoticePanel(vm, notice, slot) }
                vm.startPanel -> StartPanel(vm, st.handName, slot)
                vm.tutorCollapsed -> HintBar(vm, g, v, advice, shown, Modifier)
                else -> TutorPanel(vm, g, v, advice, shown, Modifier.weight(1f))
            }
            // Before the first discard, the shuffle controls stay in view even with the starting panel closed.
            if (!vm.startPanel && notice == null && vm.canReshuffle && vm.shuffleTools) key(v) { ShuffleBar(vm, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), withButton = true) }
            key(v) { ActionBar(vm, g, advice, shown) }
            // With the hints folded away, the spare height is shared around the table.
            Box(Modifier.fillMaxWidth().then(if (vm.tutorCollapsed) Modifier.weight(1f) else Modifier), contentAlignment = Alignment.Center) {
                key(v, anim.shown) {
                    TableView(g, v, geo, vm.labels, anim, Modifier.onGloballyPositioned { anim.tableOrigin = it.positionInRoot() }, showAll = vm.showAll,
                        peek = vm.peekSeat, onPeek = vm::togglePeek)
                }
                if (vm.peekSeat in 1..3) key(v) { PeekCard(vm, g, vm.peekSeat, minOf(handTile * .8f, 30f).dp) }
            }
            key(v, anim.shown) {
                MyMelds(vm, g, meldTile.dp, anim)
                MyHand(vm, g, handTile.dp, shown, anim)
            }
        }
        FlightLayer(anim, vm.labels)

        // The end of the hand plays out on the table before the results: who won and on which tile, or a draw.
        val stage = anim.endStage
        if ((st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) && !anim.endShown && stage != null) EndStageCard(vm, stage) { anim.skipEnd = true }
        key(v) {
            if (st.phase == Phase.HAND_END && anim.endShown) {
                if (vm.peekTable) {
                    Box(Modifier.fillMaxSize().padding(bottom = 12.dp), contentAlignment = Alignment.BottomCenter) {
                        BigButton("Back to the results", { vm.peekTable = false }, Modifier.padding(horizontal = 40.dp).fillMaxWidth())
                    }
                } else HandResultOverlay(vm, g, maxWidth)
            }
            if (st.phase == Phase.GAME_END && anim.endShown) GameOverOverlay(vm, g)
            // After your win: the hand types you made, as "unlocked", with how many times and what they look like.
            if ((st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) && anim.endShown && vm.unlocks.isNotEmpty()) UnlockOverlay(vm)
        }
    }
    if (menu) GameMenu(vm) { menu = false }
    if (standings) StandingsDialog(vm, g) { standings = false }
    if (vm.goalPicker) GoalPickerDialog(vm)
    if (doraHelp) DoraDialog(vm, g) { doraHelp = false }
    if (vm.askUndoPrevious) UndoPreviousDialog(vm, st.handName)
}

/** "Hand unlocked!": each yaku of your win pops in, with a count and an example of what it looks like. */
@Composable
private fun UnlockOverlay(vm: GameViewModel) {
    val items = vm.unlocks
    val anyNew = items.any { it.times <= 1 }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).clickable { }.testTag("unlock"), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(16.dp).clip(RoundedCornerShape(18.dp)).background(Palette.Panel).border(3.dp, Palette.Gold, RoundedCornerShape(18.dp))
                .verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val pop = remember { androidx.compose.animation.core.Animatable(.3f) }
            LaunchedEffect(Unit) { pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .45f, stiffness = 300f)) }
            Text(if (anyNew) "🔓" else "🏅", fontSize = 44.sp, modifier = Modifier.scale(pop.value))
            Text(if (anyNew) "Hand unlocked!" else "You made it again!", color = Palette.Gold, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Text("Remember these: you'll spot them faster next time.", color = Palette.InkDim, fontSize = 13.sp, textAlign = TextAlign.Center)
            items.forEachIndexed { i, u ->
                // each one pops in a moment after the one before
                val s = remember { androidx.compose.animation.core.Animatable(0f) }
                LaunchedEffect(Unit) { delay(350L + 380L * i); s.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .5f, stiffness = 260f)) }
                Column(
                    Modifier.padding(top = 10.dp).fillMaxWidth().scale(s.value).alpha(s.value.coerceIn(0f, 1f)).clip(RoundedCornerShape(12.dp))
                        .background(if (u.times <= 1) Palette.Gold.copy(alpha = .16f) else Palette.FeltLight).padding(10.dp).testTag("unlock-${u.yaku.name}"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(u.yaku.english, color = Palette.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(if (u.times <= 1) "NEW" else "×${u.times}", color = if (u.times <= 1) Palette.OnGold else Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Black,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (u.times <= 1) Palette.Gold else Color.Transparent).padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                    Text("${u.yaku.japanese} · ${u.han} han · " + when (u.times) { 1 -> "your first time!"; 2 -> "your 2nd time"; 3 -> "your 3rd time"; else -> "${u.times} times so far" },
                        color = Palette.InkDim, fontSize = 12.sp)
                    Text(u.yaku.desc, color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
                    // An example, to recognise it next time
                    mahjong.engine.Examples.forYaku(u.yaku)?.let { ex ->
                        Text("What it looks like:", color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
                            for (t in ex.concealed) TileView(t, 17.dp, labels = vm.labels)
                            Spacer(Modifier.width(3.dp))
                            TileView(ex.winTile, 17.dp, labels = vm.labels, outline = Palette.Gold)
                            for (m in ex.meldList) Row(Modifier.padding(start = 4.dp)) { for (t in m.tiles) TileView(t, 15.dp, labels = vm.labels) }
                        }
                        Text(ex.how, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                }
            }
            BigButton("Nice! See the results", { vm.unlocks = emptyList() }, Modifier.padding(top = 12.dp).fillMaxWidth().testTag("unlock-close"))
        }
    }
}

/** The pause before the results: "Ron!", "Tsumo!" or "Draw", with the tile. Tap to skip. */
@Composable
private fun EndStageCard(vm: GameViewModel, s: EndStage, skip: () -> Unit) {
    val scale = remember(s) { androidx.compose.animation.core.Animatable(.6f) }
    LaunchedEffect(s) { scale.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .55f)) }
    Box(Modifier.fillMaxSize().clickable(onClick = skip).testTag("end-stage"), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(top = 70.dp, start = 24.dp, end = 24.dp).scale(scale.value).clip(RoundedCornerShape(16.dp))
                .background(Palette.Panel).border(3.dp, s.color, RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.icon, fontSize = 30.sp)
                Text(s.title, color = s.color, fontSize = 28.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 10.dp))
                if (s.tile >= 0) TileView(s.tile, 34.dp, labels = vm.labels, outline = Palette.Gold)
            }
            Text(s.body, color = Palette.Ink, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            Text("Tap to see the results ▶", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** "2 tiles from ready", "ready!" and so on, with a colour: green when ready, gold when close. */
fun readyShort(shanten: Int, oneDiscardAway: Boolean): Pair<String, Color> = when {
    shanten < 0 -> "complete!" to Palette.Good
    shanten == 0 && oneDiscardAway -> "one discard from ready" to Palette.Gold
    shanten == 0 -> "READY" to Palette.Good
    shanten == 1 -> "1 tile from ready" to Palette.Gold
    else -> "$shanten tiles from ready" to Palette.Warn
}

/** Undo stops at the deal of the hand; going further back asks first. */
@Composable
private fun UndoPreviousDialog(vm: GameViewModel, handName: String) {
    AlertDialog(
        onDismissRequest = { vm.answerUndoPrevious(false) },
        confirmButton = { TextButton({ vm.answerUndoPrevious(true) }, Modifier.testTag("undo-previous-yes")) { Text("Yes, go back") } },
        dismissButton = { TextButton({ vm.answerUndoPrevious(false) }, Modifier.testTag("undo-previous-no")) { Text("Stay in $handName") } },
        title = { Text("Go back to the previous hand?") },
        text = { Text("You are at the deal of $handName, the very start of this hand. You can reshuffle from here.\n\nUndoing further goes back into the previous hand and takes back how it ended.") },
    )
}

/**
 * Reshuffle controls: the shuffle mode (neutral, or toward your goal) and the deals so far,
 * so you can go back to the previous deal or the first one.
 */
@Composable
fun ShuffleBar(vm: GameViewModel, modifier: Modifier = Modifier, withButton: Boolean, showReady: Boolean = true) {
    if (!vm.canReshuffle || !vm.shuffleTools) return
    @Composable fun chip(text: String, tag: String, enabled: Boolean = true, on: Boolean = false, click: () -> Unit) =
        Text(text, color = if (!enabled) Palette.InkDim.copy(alpha = .45f) else if (on) Palette.OnGold else Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag(tag).clip(RoundedCornerShape(12.dp)).background(if (on) Palette.Gold else Palette.FeltLight)
                .clickable(enabled = enabled, onClick = click).padding(horizontal = 9.dp, vertical = 5.dp))
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Panel).padding(horizontal = 6.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (withButton) chip("🔀 Reshuffle", "reshuffle") { vm.reshuffle() }
            Text("Shuffle:", color = Palette.InkDim, fontSize = 12.sp)
            chip("Neutral", "shuffle-neutral", on = !vm.shuffleTowardGoal) { vm.setShuffleTowardGoalPref(false) }
            chip("🎯 Toward goal", "shuffle-goal", on = vm.shuffleTowardGoal) { vm.setShuffleTowardGoalPref(true) }
        }
        if (showReady) vm.game?.let { g ->
            val away = vm.tilesFromReady(g.state)
            val (t, c) = readyShort(away, g.state.players[HUMAN].hand.size == 14)
            Text("This deal: $t", color = c, fontSize = 16.sp, fontWeight = FontWeight.Black, modifier = Modifier.testTag("deal-ready").padding(top = 4.dp, start = 2.dp))
        }
        if (vm.dealAway.size > 1) Row(Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Deals:", color = Palette.InkDim, fontSize = 12.sp)
            val best = vm.dealAway.minOrNull()
            vm.dealAway.forEachIndexed { i, a ->
                chip("#${i + 1}: ${if (a <= 0) "ready" else "$a away"}${if (a == best) " ★" else ""}", "deal-$i", on = i == vm.dealIndex) { vm.goToDeal(i) }
            }
        }
        if (vm.dealCount > 1) Row(Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Deal ${vm.dealIndex + 1} of ${vm.dealCount}", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            chip("⏮ First", "deal-first", enabled = vm.dealIndex > 0) { vm.goToDeal(0) }
            chip("◀ Previous", "deal-prev", enabled = vm.dealIndex > 0) { vm.goToDeal(vm.dealIndex - 1) }
            chip("Next ▶", "deal-next", enabled = vm.dealIndex < vm.dealCount - 1) { vm.goToDeal(vm.dealIndex + 1) }
        }
        val goal = vm.target
        Text(
            when {
                !vm.shuffleTowardGoal -> "Neutral: every reshuffle is a plain random deal."
                goal == null -> "Pick a goal (🎯 Goal) and reshuffles will favour it. With no goal, they stay random."
                vm.focus != null -> "Focus practice already deals tiles for ${vm.focus}."
                else -> "Reshuffles favour \"$goal\"" + (if (goal.contains("kan", true) || goal.contains("Rinshan", true) || goal.contains("triplet", true) || goal.contains("Toitoi", true)) ": more pairs and triplets." else ".")
            },
            color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 3.dp, start = 2.dp),
        )
    }
}

/** An opponent's riichi or call, shown in the hint area. The game waits for Continue (unless pausing is switched off). */
@Composable
private fun NoticePanel(vm: GameViewModel, b: Banner, modifier: Modifier) {
    var left by remember { mutableStateOf((vm.noticeMode.ms / 1000).toInt()) }
    if (vm.noticeMode != NoticeMode.TAP) LaunchedEffect(b.id) { while (left > 0) { delay(1000); left-- } }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp)).background(Palette.Panel).border(2.dp, b.color, RoundedCornerShape(12.dp))
            .clickable { vm.dismissNotice() },
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(b.title, color = b.color, fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text(b.body, color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
            if (b.tiles.isNotEmpty()) {
                Text(b.tilesLabel, color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) { for (t in b.tiles) TileView(t, 22.dp, labels = vm.labels) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(when (vm.noticeMode) {
                    NoticeMode.TAP -> "Game paused · tap to continue"
                    NoticeMode.SHORT -> "Continuing in $left s · tap to continue now"
                    NoticeMode.OFF -> "Details in \"Read opponents\""
                },
                color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("Continue ▶", color = Palette.OnGold, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Gold).clickable { vm.dismissNotice() }.padding(horizontal = 14.dp, vertical = 6.dp))
        }
    }
}

/** At the start of a hand: the winning hands your own tiles can make. Pick one to aim for. */
@Composable
private fun StartPanel(vm: GameViewModel, handName: String, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
            .then(if (vm.startWaits) Modifier else Modifier.clickable { vm.startPanel = false }),
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text("$handName: your starting hand", color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            ShuffleBar(vm, Modifier.padding(top = 4.dp, bottom = 2.dp), withButton = false, showReady = false)
            Text("These are the winning hands your tiles could become. Tap \"Aim for this\" to make one your target.", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show my hand grouped into sets", color = Palette.Ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(vm.groupHand, vm::setGroupHandPref)
            }
            if (vm.handNow == null) Text("Looking at your tiles…", color = Palette.Ink, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            HandNowSection(vm, null)
        }
        // Always visible, whatever the screen size: shuffle mode and deals, reshuffle, pick a goal, start.
        // Pinned: how far this deal is from ready, and the three buttons.
        if (vm.shuffleTools) vm.game?.let { g ->
            val (t, c) = readyShort(vm.tilesFromReady(g.state), g.state.players[HUMAN].hand.size == 14)
            Text("This deal: $t" + if (vm.dealCount > 1) "  (deal ${vm.dealIndex + 1} of ${vm.dealCount})" else "", color = c, fontSize = 15.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.testTag("deal-ready").padding(start = 12.dp, end = 8.dp, top = 2.dp, bottom = 4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // ◀ back to the previous deal, ▶ forward again: shown once you have reshuffled.
            if (vm.canReshuffle && vm.dealCount > 1) BigButton("◀", { vm.goToDeal(vm.dealIndex - 1) }, Modifier.testTag("deal-back").width(40.dp),
                color = if (vm.dealIndex > 0) Palette.FeltLight else Palette.Panel, textColor = if (vm.dealIndex > 0) Palette.Ink else Palette.InkDim)
            if (vm.canReshuffle) BigButton(if (vm.dealCount > 1) "🔀 Shuffle" else "🔀 Reshuffle", vm::reshuffle,
                Modifier.testTag("reshuffle").weight(if (vm.dealCount > 1) 1.15f else 1f), color = Palette.FeltLight, textColor = Palette.Ink)
            if (vm.canReshuffle && vm.dealCount > 1) BigButton("▶", { vm.goToDeal(vm.dealIndex + 1) }, Modifier.testTag("deal-forward").width(40.dp),
                color = if (vm.dealIndex < vm.dealCount - 1) Palette.FeltLight else Palette.Panel, textColor = if (vm.dealIndex < vm.dealCount - 1) Palette.Ink else Palette.InkDim)
            BigButton(if (vm.canReshuffle && vm.dealCount > 1) "🎯" else "🎯 Goal", { vm.goalPicker = true }, Modifier.testTag("choose-goal").weight(if (vm.canReshuffle && vm.dealCount > 1) .45f else .8f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("Start ▶", { vm.startPanel = false }, Modifier.testTag("start-hand").weight(1f))
        }
    }
}

@Composable
private fun StandingsDialog(vm: GameViewModel, g: Game, onClose: () -> Unit) {
    val st = g.state
    val rank = g.ranking()
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text("Close") } },
        dismissButton = { TextButton({ onClose(); vm.openScoring() }) { Text("How scoring works") } },
        title = { Text("Scores right now") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rank.forEachIndexed { i, p ->
                    val gap = st.players[p].score - st.players[HUMAN].score
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Text("${i + 1}. ${PLAYER_NAMES[p]}${if (p == st.dealer) " (dealer)" else ""}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(fmt(st.players[p].score), fontWeight = FontWeight.Bold)
                        Text(if (p == HUMAN) "" else if (gap > 0) "  +${fmt(gap)}" else "  ${fmt(gap)}", color = if (gap > 0) Palette.Bad else Palette.Good, modifier = Modifier.width(70.dp), textAlign = TextAlign.End)
                    }
                }
                Text("+/− is how far each player is ahead of or behind you.", fontSize = 12.sp, color = Palette.InkDim)
                if (st.riichiSticks > 0 || st.honba > 0) {
                    Text("On the table: ${st.riichiSticks} riichi stick${if (st.riichiSticks == 1) "" else "s"} (${fmt(st.riichiSticks * 1000)}) and ${st.honba} repeat counter${if (st.honba == 1) "" else "s"} (+${300 * st.honba}). The next winner collects all of it on top of their hand's value.",
                        fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                val ahead = rank.filter { st.players[it].score > st.players[HUMAN].score }
                for (p in ahead) {
                    Text("To pass ${PLAYER_NAMES[p]} in one hand you need about:", fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    for (l in ScoreMath.toOvertake(st, HUMAN, p, PLAYER_NAMES)) Text("• $l", fontSize = 13.sp)
                }
                if (ahead.isEmpty()) Text("Nobody is ahead of you. Stay there by not dealing in to big hands.", fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            }
        },
    )
}

@Composable
private fun Header(st: GameState, labels: Boolean, onScores: () -> Unit, onMenu: () -> Unit, onDora: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().height(44.dp).background(Palette.FeltDark).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The bonus tiles: tap for an explanation.
        Row(
            Modifier.testTag("dora").clip(RoundedCornerShape(8.dp)).background(Palette.Gold.copy(alpha = .18f))
                .border(1.dp, Palette.Gold, RoundedCornerShape(8.dp)).clickable(onClick = onDora).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("DORA", color = Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.Black, lineHeight = 12.sp)
                Text("bonus ⓘ", color = Palette.InkDim, fontSize = 9.sp, lineHeight = 10.sp)
            }
            Spacer(Modifier.width(4.dp))
            // The face-up indicator (one of its 4 copies is used up here), then the bonus tile it points to.
            val many = st.revealedDora.size > 1
            st.revealedDora.forEachIndexed { i, ind ->
                if (i > 0) Spacer(Modifier.width(4.dp))
                TileView(ind, if (many) 16.dp else 19.dp, labels = labels, dim = true)
                Text("→", color = Palette.Gold, fontSize = if (many) 10.sp else 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 1.dp))
                TileView(Tiles.doraFor(ind), if (many) 22.dp else 26.dp, labels = labels, outline = Palette.Gold, tint = Color(0xFFFFF1C4))
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("Repeats ${st.honba}\nRiichi bets ${st.riichiSticks}", color = Palette.InkDim, fontSize = 11.sp, lineHeight = 13.sp, modifier = Modifier.weight(1f))
        Text("Scores", color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Palette.FeltLight).clickable(onClick = onScores).padding(horizontal = 10.dp, vertical = 4.dp))
        Text("☰", color = Palette.Ink, fontSize = 24.sp, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onMenu).padding(horizontal = 8.dp))
    }
}

/** Your called sets, shown face up between your discards and your hand. */
@Composable
private fun MyMelds(vm: GameViewModel, g: Game, tile: Dp, anim: TableAnimator) {
    val st = g.state
    val pl = st.players[HUMAN]
    val pending = pendingFor(st, anim.shown)
    Row(
        Modifier.fillMaxWidth().height(tile * 1.36f + 12.dp).padding(horizontal = 8.dp, vertical = 4.dp)
            .onGloballyPositioned { anim.meldRowRect = it.boundsInRoot() },
        verticalAlignment = Alignment.Bottom,
    ) {
        if (pl.melds.isEmpty()) {
            Text("Your called sets (chi, pon, kan) will appear here", color = Palette.InkDim.copy(alpha = .6f), fontSize = 12.sp,
                textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.weight(1f))
            // Called sets are laid out right to left: the first one sits at the far right.
            for (i in pl.melds.indices.reversed()) {
                MeldView(pl.melds[i], HUMAN, tile, vm.labels, Modifier.padding(start = 6.dp),
                    onCalledPositioned = { anim.meldRects[i] = it }, hidden = isMeldHidden(pending, HUMAN, i))
            }
        }
    }
}

private fun dangerColor(d: Int): Color = when {
    d == 0 -> Palette.Good
    d <= 4 -> Color(0xFFC6E36F)
    d <= 8 -> Palette.Warn
    else -> Palette.Bad
}

@Composable
private fun MyHand(vm: GameViewModel, g: Game, tileW: Dp, shown: Advice?, anim: TableAnimator) {
    val st = g.state
    val pl = st.players[HUMAN]
    val acts = if (st.phase == Phase.DISCARD && st.turn == HUMAN) g.legalActions(HUMAN) else emptyList()
    val discardable = acts.filterIsInstance<Action.Discard>().map { it.tile }.toSet()
    val riichiable = acts.filterIsInstance<Action.Riichi>().map { it.tile }.toSet()
    val allowed = if (vm.riichiMode) riichiable else discardable
    val recTile = when (val r = shown?.recommended) {
        is Action.Discard -> if (vm.riichiMode) -1 else r.tile
        is Action.Riichi -> if (vm.riichiMode) r.tile else -1
        else -> -1
    }
    val danger = if (shown != null) vm.coach?.danger else null
    val unseen = if (vm.tutorLevel == TutorLevel.FULL) Analysis.unseen(st, HUMAN) else null
    val pending = pendingFor(st, anim.shown)
    val hand = pl.hand
    val hasDrawn = pl.drawn >= 0 && hand.isNotEmpty()
    val recIndex = hand.lastIndexOf(recTile)
    val targetTile = if (shown != null && !vm.riichiMode) vm.coach?.target?.tile ?: -1 else -1
    val targetIndex = if (targetTile != recTile) hand.lastIndexOf(targetTile) else -1
    Column(Modifier.fillMaxWidth().background(Palette.FeltDark).padding(top = 4.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val wind = st.seatWind(HUMAN) - Tiles.EAST
            // Ready, but a winning tile is in your own discards: you can only win by drawing it yourself.
            val furiten = vm.tutorLevel != TutorLevel.OFF && remember(st.events.size, hand.toList(), pl.discards.size) {
                runCatching {
                    val c = pl.counts().copyOf()
                    if ((c.sum() + pl.melds.size * 3) == 14) { if (pl.drawn < 0) return@runCatching false; c[pl.drawn]-- }
                    val w = mahjong.engine.Shanten.waits(c, pl.melds.size)
                    w.isNotEmpty() && vm.game!!.isFuriten(HUMAN, w)
                }.getOrDefault(false)
            }
            // One line that shortens itself, so the Sorted/Group button keeps its shape.
            val ready = vm.handNow?.takeIf { vm.tutorLevel != TutorLevel.OFF && vm.showReady }?.let { hn -> readyShort(hn.shanten, hn.tiles == 14 && hn.readyDiscards.isNotEmpty()) }
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append("Your hand · ${Tiles.WIND_NAMES[wind]}${if (wind == 0) " (dealer)" else ""}")
                    if (pl.riichi) withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Bad)) { append("  RIICHI") }
                    if (furiten) withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Warn)) { append("  FURITEN") }
                    ready?.let { (t, c) -> withStyle(androidx.compose.ui.text.SpanStyle(color = c)) { append(" · $t") } }
                },
                color = if (acts.isNotEmpty()) Palette.Gold else Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag("hand-ready"),
            )
            if (danger != null) Text("bar = danger  ", color = Palette.InkDim, fontSize = 11.sp, maxLines = 1, softWrap = false)
            else if (unseen != null && ready == null) Text("×n = copies left  ", color = Palette.InkDim, fontSize = 11.sp, maxLines = 1, softWrap = false)
            Text(
                if (vm.groupHand) "≡ Sorted" else "▦ Group", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                modifier = Modifier.testTag("group-toggle").clip(RoundedCornerShape(12.dp)).background(Palette.FeltLight)
                    .clickable { vm.setGroupHandPref(!vm.groupHand) }.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        // In grouped mode the hand is shown as sets, pair, almost-sets and loose tiles, with gaps and coloured underlines.
        val grouped = vm.groupHand
        val doraKinds = st.revealedDora.map { Tiles.doraFor(it) }.toSet()
        // Every way to group these tiles. One tile from winning, each way shows which tiles win with it.
        val ways = remember(hand.toList(), grouped, pl.drawn, pl.melds.size) {
            if (!grouped) emptyList()
            else runCatching {
                val body = if (hasDrawn) hand.dropLast(1) else hand.toList()
                mahjong.engine.HandBreakdown.ways(Tiles.counts(body), pl.melds.size)
            }.getOrDefault(emptyList())
        }
        val sevenGoal = vm.target == mahjong.engine.Yaku.CHIITOITSU.english
        var wayIndex by remember(ways, sevenGoal) { mutableIntStateOf(if (sevenGoal) maxOf(ways.indexOfFirst { it.sevenPairs }, 0) else 0) }
        val way = ways.getOrNull(wayIndex)
        val order: List<Pair<Int, Int>> = remember(hand.toList(), grouped, pl.drawn, pl.melds.size, way) {
            if (!grouped) hand.indices.map { it to -1 }
            else {
                val body = (if (hasDrawn) hand.indices.toList().dropLast(1) else hand.indices.toList()).toMutableList()
                val b = way ?: mahjong.engine.HandBreakdown.of(Tiles.counts(body.map { hand[it] }), pl.melds.size)
                // Like with like: triplets, then runs, then every pair, then almost-runs, then the loose tiles.
                // Seven Pairs: each pair is a finished part (G_PAIR_DONE, green).
                fun isTriplet(t: List<Int>) = t.size >= 3 && t.all { it == t[0] }
                val partialPairs = b.partials.map { it.first }.filter { it.size == 2 && it[0] == it[1] }
                val partialRuns = b.partials.map { it.first }.filterNot { it.size == 2 && it[0] == it[1] }
                val groups = b.sets.filter { isTriplet(it) }.map { it to G_TRIPLET } + b.sets.filterNot { isTriplet(it) }.map { it to G_RUN } +
                    b.pairs7.map { it to G_PAIR_DONE } + listOfNotNull(b.pair?.let { it to G_PAIR }) + partialPairs.map { it to G_PAIR } +
                    partialRuns.map { it to G_ALMOST } + (if (b.loose.isNotEmpty()) listOf(b.loose.sorted() to G_LOOSE) else emptyList())
                val out = ArrayList<Pair<Int, Int>>()
                groups.forEachIndexed { gid, (tiles, type) ->
                    for (k in tiles) body.firstOrNull { hand[it] == k }?.let { idx -> body.remove(idx); out.add(idx to gid * 8 + type) }
                }
                for (idx in body) out.add(idx to 99 * 8 + G_LOOSE)
                if (hasDrawn) out.add(hand.size - 1 to -1)
                out
            }
        }
        val gapCount = if (grouped) order.zipWithNext().count { (a, b) -> a.second != b.second } else 0
        val tw = if (grouped) tileW * (14.6f / (14.6f + gapCount * .25f)) else tileW
        // The tiles in sections (one per group), each with its name underneath in grouped mode.
        val sections = remember(order) {
            val out = ArrayList<MutableList<Pair<Int, Int>>>()
            // One section per kind (all triplets together, all pairs together...); the drawn tile on its own.
            fun kind(k: Int) = if (k < 0) -1 else if (k % 8 == G_PAIR_DONE) G_PAIR else k % 8
            for (e in order) if (out.isNotEmpty() && e.second >= 0 && out.last().last().second >= 0 && kind(out.last().last().second) == kind(e.second)) out.last().add(e) else out.add(mutableListOf(e))
            out
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
            sections.forEachIndexed { si, sec ->
                val gkey = sec[0].second
                val isDrawnSec = hasDrawn && sec[0].first == hand.size - 1
                if (isDrawnSec) Spacer(Modifier.width(tw * .3f)) else if (grouped && si > 0) Spacer(Modifier.width(tw * .25f))
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = if (grouped && gkey >= 0) Modifier.testTag("group-${groupName(gkey % 8)}") else Modifier) {
                    Row {
                        sec.forEachIndexed { j, (i, key) ->
                            // a small gap between two groups of the same kind
                            if (j > 0 && sec[j - 1].second != key) Spacer(Modifier.width(tw * .12f))
                            val t = hand[i]
                            val isDrawn = hasDrawn && i == hand.size - 1
                            val selected = vm.selectedTile == t && allowed.isNotEmpty()
                            val canTap = t in allowed
                            val invisible = isDrawn && pending.hideDrawn[HUMAN]
                            Column(
                                Modifier.offset(y = if (selected) (-10).dp else 0.dp)
                                    .onGloballyPositioned { c -> anim.handRects[i] = c.boundsInRoot() }
                                    .alpha(if (invisible) 0f else 1f)
                                    .clickable(enabled = canTap) {
                                        if (vm.selectedTile == t && !vm.riichiMode || vm.riichiMode && vm.selectedTile == t) anim.myDiscardFrom = anim.handRects[i]
                                        vm.tapTile(t)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                TileView(
                                    t, tw, labels = vm.labels,
                                    tint = if (t in doraKinds) Color(0xFFFFF1C4) else null,
                                    dim = acts.isNotEmpty() && !canTap,
                                    outline = when { selected -> Palette.Gold; i == recIndex -> Palette.Good; i == targetIndex -> Palette.Blue; else -> null },
                                )
                                if (grouped) Box(Modifier.padding(top = 2.dp).size(tw, 3.dp).background(if (gkey < 0) Color.Transparent else groupColor(gkey % 8)))
                                val d = danger?.get(t)
                                Box(Modifier.padding(top = 2.dp).size(tw * .7f, 4.dp).clip(RoundedCornerShape(2.dp))
                                    .background(if (d == null) Color.Transparent else dangerColor(d)))
                                if (unseen != null) Text("×${unseen[t]}", color = if (unseen[t] == 0) Palette.Bad else Palette.InkDim, fontSize = 10.sp, lineHeight = 11.sp)
                            }
                        }
                    }
                    if (grouped) Text(
                        if (gkey < 0) "new" else sec.map { it.second }.distinct().size.let { n -> if (n > 1) "$n ${groupName(gkey % 8)}s" else groupName(gkey % 8) },
                        color = if (gkey < 0) Palette.Gold else groupColor(gkey % 8), fontSize = 9.sp, lineHeight = 10.sp, maxLines = 1, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        // 4 or more pairs and no calls: offer Seven Pairs as the goal.
        val pairCount = if (pl.melds.isEmpty()) Tiles.counts(hand).count { it >= 2 } else 0
        if (vm.tutorLevel != TutorLevel.OFF && pairCount >= 4 && st.phase != Phase.HAND_END && !pl.riichi) Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("You have $pairCount pairs.", color = Palette.Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (!sevenGoal || !grouped) Text(if (sevenGoal) "▦ Show as Seven Pairs" else "🎯 Aim for Seven Pairs", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp).testTag("aim-seven-pairs").clip(RoundedCornerShape(12.dp)).background(Palette.FeltLight)
                    .clickable { vm.chooseTarget(mahjong.engine.Yaku.CHIITOITSU.english); vm.setGroupHandPref(true) }.padding(horizontal = 10.dp, vertical = 4.dp))
            else Text("  Goal: Seven Pairs ✓", color = Palette.Good, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        // While you wait for your turn: the tiles that would help next (with "Tiles from ready" on).
        if (vm.tutorLevel != TutorLevel.OFF && vm.showReady && !(grouped && way?.wins?.isNotEmpty() == true)) {
            val need = remember(hand.toList(), pl.melds.size) {
                runCatching {
                    val c = Tiles.counts(hand)
                    if (c.sum() + pl.melds.size * 3 != 13) return@runCatching null
                    val sh = mahjong.engine.Shanten.shanten(c, pl.melds.size)
                    if (sh > 2) return@runCatching null
                    val tiles = if (sh == 0) mahjong.engine.Shanten.waits(c.copyOf(), pl.melds.size)
                    else (0 until Tiles.KINDS).filter { k -> c[k] < 4 && run { c[k]++; val n = mahjong.engine.Shanten.shanten(c, pl.melds.size); c[k]--; n < sh } }
                    if (tiles.isEmpty()) null else sh to tiles
                }.getOrNull()
            }
            if (need != null) Row(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp).horizontalScroll(rememberScrollState()).testTag("need-next"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (need.first == 0) "Wins on" else "Tiles you need next", color = if (need.first == 0) Palette.Good else Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                for (k in need.second) {
                    Column(Modifier.padding(start = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        TileView(k, 20.dp, labels = vm.labels, dim = unseen != null && unseen[k] == 0)
                        if (unseen != null) Text("×${unseen[k]}", color = if (unseen[k] == 0) Palette.Bad else Palette.InkDim, fontSize = 9.sp, lineHeight = 10.sp)
                    }
                }
            }
        }
        if (grouped && way != null && (ways.size > 1 || way.wins.isNotEmpty())) Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            val needs = if (way.sevenPairs && way.wins.isEmpty()) "Seven Pairs: ${minOf(way.pairs7.size, 7)} of 7 pairs"
                else if (way.sevenPairs) "Seven Pairs · wins on " + way.wins.joinToString(" or ") { Tiles.name(it) }
                else if (way.wins.isNotEmpty()) "wins on " + way.wins.joinToString(" or ") { Tiles.name(it) }
                else way.partials.flatMap { it.second }.distinct().sorted().takeIf { it.isNotEmpty() }?.let { n -> "needs " + n.joinToString(", ") { Tiles.name(it) } } ?: ""
            Text(
                (if (ways.size > 1) "Grouping ${wayIndex + 1} of ${ways.size}" else "Grouping") + (if (needs.isNotEmpty()) " · $needs" else ""),
                color = if (way.wins.isNotEmpty()) Palette.Good else Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).testTag("way-label"),
            )
            if (ways.size > 1) Text("⇄ Other way", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp).testTag("next-way").clip(RoundedCornerShape(12.dp)).background(Palette.FeltLight)
                    .clickable { wayIndex = (wayIndex + 1) % ways.size }.padding(horizontal = 10.dp, vertical = 4.dp))
        }
        if (vm.tutorLevel != TutorLevel.OFF && vm.showWorth) HandWorthLine(vm, pl.score)
    }
}

private const val G_TRIPLET = 0
private const val G_RUN = 1
private const val G_PAIR = 2
private const val G_PAIR_DONE = 3
private const val G_ALMOST = 4
private const val G_LOOSE = 5

private fun groupName(type: Int) = when (type) { G_TRIPLET -> "triplet"; G_RUN -> "run"; G_PAIR, G_PAIR_DONE -> "pair"; G_ALMOST -> "almost"; else -> "loose" }
private fun groupColor(type: Int) = when (type) {
    G_TRIPLET, G_RUN, G_PAIR_DONE -> Palette.Good
    G_PAIR -> Palette.Blue
    G_ALMOST -> Palette.Warn
    else -> Palette.InkDim.copy(alpha = .6f)
}

/** An opponent's hand, after you tapped their hidden tiles: their tiles at a readable size, and how close they are. */
@Composable
private fun PeekCard(vm: GameViewModel, g: Game, seat: Int, tile: Dp) {
    val st = g.state
    val pl = st.players[seat]
    val hasDrawn = pl.drawn >= 0
    val concealed = (if (hasDrawn) pl.hand.dropLast(1) else pl.hand).sorted()
    val status = remember(st.events.size, seat) {
        runCatching {
            val counts = Tiles.counts(concealed)
            val sh = Shanten.shanten(counts, pl.melds.size)
            when {
                sh < 0 -> "Their hand is complete."
                sh == 0 -> {
                    val unseen = Analysis.unseen(st, HUMAN)
                    val waits = Shanten.waits(counts, pl.melds.size)
                    "Ready! Waiting on " + waits.joinToString(", ") { "${Tiles.name(it)} (${maxOf(0, unseen[it])} left)" } +
                        ". Don't discard these, or they can call Ron on you."
                }
                else -> "$sh tile${if (sh == 1) "" else "s"} from ready."
            }
        }.getOrDefault("")
    }
    Column(
        Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel.copy(alpha = .97f))
            .border(2.dp, Palette.Blue, RoundedCornerShape(12.dp)).clickable { vm.togglePeek(seat) }.padding(10.dp).testTag("peek-card"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("👁 ${PLAYER_NAMES[seat]}'s hand" + if (pl.riichi) "  · RIICHI" else "", color = Palette.Blue, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("✕", color = Palette.InkDim, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
            for (t in concealed) TileView(t, tile, labels = vm.labels)
            if (hasDrawn) { Spacer(Modifier.width(tile * .3f)); TileView(pl.drawn, tile, labels = vm.labels, outline = Palette.Gold) }
        }
        if (pl.melds.isNotEmpty()) Row(Modifier.padding(top = 4.dp)) { for (m in pl.melds) MeldView(m, seat, tile * .85f, vm.labels, Modifier.padding(end = 4.dp)) }
        if (status.isNotEmpty()) Text(status, color = if (status.startsWith("Ready")) Palette.Warn else Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp))
        Text("Study peek: in a real game their tiles stay hidden. Tap here or their tiles again to hide.", color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Under your tiles: what your hand is worth in points right now. Changes with every draw, discard and call. */
@Composable
private fun HandWorthLine(vm: GameViewModel, score: Int) {
    // A tile is selected on your turn: show what discarding it does to the points.
    val worths = vm.coach?.worths.orEmpty()
    val sel = vm.selectedTile
    val sw = worths[sel]
    if (sw != null) {
        val base = vm.guidePick.takeIf { it >= 0 && it != sel } ?: vm.advice()?.recommended.let { r -> when (r) { is mahjong.engine.Action.Discard -> r.tile; is mahjong.engine.Action.Riichi -> r.tile; else -> -1 } }.takeIf { it != sel }
        val bw = base?.let { worths[it] }
        val diff = if (sw.points != null && bw?.points != null) sw.points - bw.points else null
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp).clip(RoundedCornerShape(10.dp))
                .background(Palette.Panel).border(1.dp, when { diff == null -> Palette.Gold; diff < 0 -> Palette.Bad; diff > 0 -> Palette.Good; else -> Palette.Gold }, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp).testTag("discard-worth"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("💰", fontSize = 16.sp)
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append("If you discard ${Tiles.name(sel)}:  ")
                        withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Gold, fontWeight = FontWeight.Black)) { append(sw.text) }
                        if (diff != null && bw != null && base != null) withStyle(androidx.compose.ui.text.SpanStyle(color = if (diff < 0) Palette.Bad else if (diff > 0) Palette.Good else Palette.InkDim)) {
                            append(when { diff < 0 -> "  ⚠ −${fmt(-diff)} vs ${Tiles.name(base)}"; diff > 0 -> "  +${fmt(diff)} vs ${Tiles.name(base)}"; else -> "  same as ${Tiles.name(base)}" })
                        } else if (base == null) withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Good)) { append("  (tutor's pick)") }
                    },
                    color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                Text((if (sw.away <= 0) "ready · " else "${sw.away} from ready · ") + sw.label, color = Palette.InkDim, fontSize = 11.sp, lineHeight = 13.sp,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            WhatIfButton(vm)
            sw.recipe?.let { RecipeButton(vm, it, "If you discard ${Tiles.name(sel)}") }
        }
        return
    }
    val w = vm.handNow?.value
    val canOpen = w != null && (w.full != null || w.extras.isNotEmpty())
    Column(
        Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 4.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Panel)
            .then(if (vm.worthOpen && w != null) Modifier.border(1.dp, Palette.Gold.copy(alpha = .6f), RoundedCornerShape(10.dp)) else Modifier),
    ) {
        // The base value: what the hand pays the plain way. Tap for the full potential.
        Row(
            Modifier.fillMaxWidth().clickable { if (canOpen) vm.worthOpen = !vm.worthOpen else vm.openScoring() }
                .padding(horizontal = 10.dp, vertical = 4.dp).testTag("hand-worth"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("💰", fontSize = 16.sp)
            Column(Modifier.weight(1f).padding(start = 6.dp)) {
                if (w == null) Text("Working out what your hand is worth…", color = Palette.InkDim, fontSize = 12.sp)
                else {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append(w.title)
                            w.points?.let { p ->
                                withStyle(androidx.compose.ui.text.SpanStyle(color = if (w.sure) Palette.Gold else Palette.Ink, fontWeight = FontWeight.Black)) {
                                    append("  ${if (w.sure) "" else "≈ "}${fmt(p)} pts")
                                }
                                withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.InkDim, fontWeight = FontWeight.Normal)) { append("  → ${fmt(score + p)}") }
                            }
                        },
                        color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                    Text(w.detail, color = Palette.InkDim, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    vm.worthNote?.let { Text(it, color = if (it.startsWith("↑")) Palette.Good else Palette.Bad, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, modifier = Modifier.testTag("worth-note")) }
                }
            }
            if (canOpen) Text(if (vm.worthOpen) "▴" else "▾", color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 4.dp))
            WhatIfButton(vm)
            w?.recipe?.let { RecipeButton(vm, it, w.title) }
        }
        if (vm.worthOpen && w != null) Column(Modifier.fillMaxWidth().padding(start = 32.dp, end = 10.dp, bottom = 6.dp).testTag("worth-full")) {
            Text("That's the base value: the plain way to win this hand.", color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp)
            if (w.full != null) Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            append("Full potential  ")
                            withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Good, fontWeight = FontWeight.Black)) { append("${if (w.sure) "" else "≈ "}${fmt(w.full)} pts") }
                            w.points?.let { b -> withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.InkDim, fontWeight = FontWeight.Normal)) { append("  (+${fmt(w.full - b)})") } }
                        },
                        color = Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    )
                    Text(w.fullDetail, color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp)
                }
                w.fullRecipe?.let { RecipeButton(vm, it, "Full potential") }
            }
            if (w.extras.isNotEmpty()) {
                Text("Ways to add more:", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
                for (e in w.extras) Text("•  $e", color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp)
            }
            Text("📖 How scoring works", color = Palette.Blue, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { vm.openScoring() }.padding(vertical = 2.dp))
        }
    }
}

/** 🔮: on your turn, every tile you could discard and what your hand would be worth afterwards. */
@Composable
private fun WhatIfButton(vm: GameViewModel) {
    if (vm.coach?.worths.isNullOrEmpty()) return
    var open by remember { mutableStateOf(false) }
    Text("🔮 All", color = Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("what-if").padding(start = 6.dp).clip(RoundedCornerShape(10.dp))
        .background(Palette.FeltLight).clickable { open = true }.padding(horizontal = 8.dp, vertical = 4.dp))
    if (open) WhatIfDialog(vm) { open = false }
}

@Composable
fun WhatIfDialog(vm: GameViewModel, onClose: () -> Unit) {
    val worths = vm.coach?.worths.orEmpty()
    val now = vm.handNow?.value?.points
    val pick = vm.guidePick.takeIf { it >= 0 } ?: vm.advice()?.recommended.let { r -> when (r) { is mahjong.engine.Action.Discard -> r.tile; is mahjong.engine.Action.Riichi -> r.tile; else -> -1 } }
    // Best first: ready hands, then fewer tiles from ready, then more points.
    val rows = worths.values.sortedWith(compareBy<DiscardWorth>({ maxOf(it.away, 0) }, { -(it.points ?: -1) }))
    val base = worths[pick]?.points
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose, Modifier.testTag("what-if-close")) { Text("Close") } },
        title = { Text("🔮 What if I discard…") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Each tile you could throw away, and what your hand would be worth after it. " +
                    "\"≈\" is an estimate: you still need tiles. + and − compare with the tutor's pick ★. Best first: closest to ready, then most points. Tap a row to select that tile, then tap the tile again to discard it.",
                    color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
                now?.let { Text("Right now: ≈ ${fmt(it)} pts", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)) }
                for (w in rows) {
                    val sel = w.tile == vm.selectedTile
                    val diff = if (w.points != null && base != null && w.tile != pick) w.points - base else null
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp))
                            .background(if (sel) Palette.FeltLight else Palette.Panel)
                            .border(1.dp, if (w.tile == pick) Palette.Good else Color.Transparent, RoundedCornerShape(10.dp))
                            .clickable { vm.selectedTile = w.tile; onClose() }.padding(horizontal = 8.dp, vertical = 5.dp).testTag("what-if-${w.tile}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TileView(w.tile, 26.dp, labels = vm.labels)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(
                                androidx.compose.ui.text.buildAnnotatedString {
                                    withStyle(androidx.compose.ui.text.SpanStyle(color = if (w.points == null) Palette.Bad else Palette.Gold, fontWeight = FontWeight.Black)) { append(w.text) }
                                    if (diff != null && diff != 0) withStyle(androidx.compose.ui.text.SpanStyle(color = if (diff < 0) Palette.Bad else Palette.Good)) { append(if (diff < 0) "  −${fmt(-diff)}" else "  +${fmt(diff)}") }
                                    if (w.tile == pick) withStyle(androidx.compose.ui.text.SpanStyle(color = Palette.Good)) { append("  ★ tutor's pick") }
                                },
                                fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text((if (w.away <= 0) "ready" else "${w.away} from ready") + (if (w.label.isNotBlank()) " · ${w.label}" else ""),
                                color = Palette.InkDim, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
    )
}

/** 🧮: opens how the points are formed. */
@Composable
private fun RecipeButton(vm: GameViewModel, r: PointsRecipe, title: String) {
    var open by remember { mutableStateOf(false) }
    Text("🧮", fontSize = 18.sp, modifier = Modifier.testTag("points-recipe").padding(start = 6.dp).clip(RoundedCornerShape(10.dp))
        .background(Palette.FeltLight).clickable { open = true }.padding(horizontal = 7.dp, vertical = 3.dp))
    if (open) PointsRecipeDialog(vm, r, title) { open = false }
}

/** Step by step: han, fu, basic points, payment. */
@Composable
fun PointsRecipeDialog(vm: GameViewModel, r: PointsRecipe, title: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose, Modifier.testTag("recipe-close")) { Text("Got it") } },
        dismissButton = { TextButton({ onClose(); vm.openScoring() }) { Text("How scoring works") } },
        title = { Text("🧮 How ${if (r.exact) "" else "≈ "}${fmt(r.total)} points are formed") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(title, color = Palette.InkDim, fontSize = 12.sp)
                r.note?.let { Text(it, color = Palette.Warn, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp)) }
                @Composable fun table(head: String, rows: List<Pair<String, String>>, color: Color) {
                    if (rows.isEmpty()) return
                    Text(head, color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    rows.forEachIndexed { i, (a, b) ->
                        val last = i == rows.size - 1 && a.startsWith("Total")
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            Text(a, color = if (last) Palette.Ink else Palette.InkDim, fontSize = 13.sp, fontWeight = if (last) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            Text(b, color = if (last) color else Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                table("1. Han: the value of your yaku and bonus tiles", r.han, Palette.Gold)
                table("2. Fu: points for the shape of the hand", r.fu, Palette.Blue)
                Text("${if (r.fu.isEmpty()) "2" else "3"}. From han and fu to points", color = Palette.Good, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                r.steps.forEach { Text("• $it", color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp)) }
                Text("= ${if (r.exact) "" else "≈ "}${fmt(r.total)} points", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 8.dp))
                if (r.fu.isEmpty()) Text("With 5 han or more the fu no longer matter: the points are fixed (mangan and above).", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
            }
        },
    )
}

@Composable
private fun ActionBar(vm: GameViewModel, g: Game, advice: Advice?, shown: Advice?) {
    val acts = if (HUMAN in g.actors()) g.legalActions(HUMAN) else emptyList()
    // After an undo the game waits: show what was taken back, with buttons to go further back or carry on.
    if (vm.paused && acts.isEmpty()) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("⏸ Took back ${vm.undoneLabel ?: "a move"}", color = Palette.Ink, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.weight(1.4f))
            if (vm.undoCount > 0) BigButton("↶ Undo", vm::undo, Modifier.testTag("undo-more").weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
            BigButton("▶ Resume", vm::resumePlay, Modifier.testTag("resume").weight(1f))
        }
        return
    }
    val buttons = ArrayList<Triple<String, Action, Color>>()
    val red = Color(0xFFE5484D)
    val blue = Color(0xFF4F8FE8)
    for (a in acts) {
        when (a) {
            Action.Tsumo -> buttons.add(Triple("Tsumo", a, red))
            Action.Ron -> buttons.add(Triple("Ron", a, red))
            Action.Pon -> buttons.add(Triple("Pon", a, blue))
            Action.OpenKan -> buttons.add(Triple("Kan", a, blue))
            is Action.Chi -> buttons.add(Triple("Chi ${Tiles.num(a.low)}${Tiles.num(a.low) + 1}${Tiles.num(a.low) + 2}", a, blue))
            is Action.ClosedKan -> buttons.add(Triple("Kan ${Tiles.short(a.tile)}", a, blue))
            is Action.AddedKan -> buttons.add(Triple("Kan ${Tiles.short(a.tile)}", a, blue))
            Action.Pass -> buttons.add(Triple("Pass", a, Color(0xFF6B7C73)))
            else -> {}
        }
    }
    val canRiichi = acts.any { it is Action.Riichi }
    val autoRiichiNow = vm.autoRiichiDiscard && g.state.players[HUMAN].riichi && acts.size <= 1
    if (vm.autoPlay || autoRiichiNow) {
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            BigButton(
                if (vm.autoPlay) "■ Stop auto-play: I'll play myself" else "■ Stop auto-discarding after riichi",
                { if (vm.autoPlay) vm.setAuto(false) else vm.setAutoRiichiDiscardPref(false) },
                Modifier.fillMaxWidth(), color = Palette.Bad, textColor = Color.White,
            )
        }
        return
    }
    val timed = vm.callSeconds > 0 && vm.tutorLevel != TutorLevel.FULL && !vm.autoPlay && g.state.phase == Phase.RESPOND &&
        Action.Pass in acts && Action.Ron !in acts
    var left by remember { mutableStateOf(vm.callSeconds) }
    if (timed) LaunchedEffect(g.state.events.size, g.state.lastDiscard) {
        left = vm.callSeconds
        while (left > 0) { delay(1000); left-- }
        vm.humanAct(Action.Pass)
    }
    // "You pick first" still offers a hint for calls (Pon, Chi, Ron...), where there is no tile to select.
    val needHint = (vm.tutorLevel == TutorLevel.HINTS || (vm.tutorLevel == TutorLevel.FIRST && g.state.phase == Phase.RESPOND)) && advice != null && !vm.hintShown
    Row(
        Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (buttons.isEmpty() && !canRiichi) {
            val text = when {
                acts.isNotEmpty() && g.state.players[HUMAN].riichi -> "In riichi: tap your drawn tile once to discard it"
                acts.isNotEmpty() && vm.tutorLevel == TutorLevel.FIRST && vm.selectedTile < 0 -> "Pick your discard: tap a tile, and the tutor shows its choice"
                acts.isNotEmpty() -> "Tap a tile in your hand to select it, tap again to discard"
                g.state.phase == Phase.HAND_END || g.state.phase == Phase.GAME_END -> ""
                else -> "Waiting for the other players…"
            }
            Text(text, color = Palette.InkDim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        }
        if (canRiichi) {
            BigButton(if (vm.riichiMode) "Cancel" else "Riichi", { vm.riichiMode = !vm.riichiMode; vm.selectedTile = -1 },
                Modifier.weight(1f), color = Color(0xFFFF9F1C), starred = shown?.recommended is Action.Riichi && !vm.riichiMode)
        }
        for ((label, a, color) in buttons) {
            val text = if (timed && a == Action.Pass) "Pass ($left)" else label
            BigButton(text, { vm.humanAct(a) }, Modifier.weight(1f), color = color, textColor = Color.White, starred = shown?.recommended == a)
        }
        // A small pill, so it doesn't take over the screen.
        if (needHint) Button(
            onClick = { vm.hintShown = true }, modifier = Modifier.height(38.dp).testTag("hint"),
            shape = RoundedCornerShape(19.dp), colors = ButtonDefaults.buttonColors(containerColor = Palette.Good, contentColor = Palette.OnGold),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
        ) { Text("💡 Hint", fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}

// ------------------------------------------------------------------ tutor panel

@Composable
private fun TutorPanel(vm: GameViewModel, g: Game, v: Int, advice: Advice?, shown: Advice?, modifier: Modifier) {
    val st = g.state
    val scroll = rememberScrollState()
    val info = vm.coach
    LaunchedEffect(v, vm.selectedTile, vm.hintShown, vm.tutorTab) { scroll.scrollTo(0) }
    val lines = remember(v, vm.eventMark) {
        val out = ArrayList<Pair<String, Boolean>>()
        val from = vm.eventMark.coerceAtMost(st.events.size)
        for (i in from until st.events.size) {
            if (vm.tutorLevel == TutorLevel.FULL) for ((idx, note) in vm.aiNotes) if (idx == i) out.add(note to true)
            for (l in Tutor.narrate(listOf(st.events[i]), HUMAN, PLAYER_NAMES, st)) out.add(l to false)
        }
        if (vm.tutorLevel == TutorLevel.FULL) for ((idx, note) in vm.aiNotes) if (idx >= st.events.size) out.add(note to true)
        out.takeLast(6)
    }
    val tabs = buildList {
        add(0 to "Move")
        if (vm.tutorLevel != TutorLevel.OFF) vm.handNow?.let { hn ->
            add(6 to when { hn.shanten < 0 -> "My hand · complete"; hn.shanten == 0 && hn.tiles == 13 -> "My hand · READY"; hn.tiles == 14 && hn.readyDiscards.isNotEmpty() -> "My hand · can be ready"; else -> "My hand · ${hn.shanten} away" })
        }
        if (shown != null && info != null && info.plans.isNotEmpty()) add(1 to "Hand plan")
        if (shown != null && info != null && info.rows.isNotEmpty()) add(2 to "Compare")
        if (shown != null && info != null && info.safety.isNotEmpty()) add(3 to "Safety")
        if (vm.tutorLevel != TutorLevel.OFF) { add(4 to "Read opponents"); add(5 to "Tiles left") }
    }
    val visibleTabs = tabs.filter { "t${it.first}" !in vm.barHidden }
    val tab = if (visibleTabs.any { it.first == vm.tutorTab }) vm.tutorTab else visibleTabs.firstOrNull()?.first ?: 0
    Column(
        modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp)).background(Palette.Panel),
    ) {
        run {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // In the order chosen in Settings, without the hidden ones.
                for (id in vm.barOrder) {
                    if (id in vm.barHidden) continue
                    when (id) {
                        // Greyed out when there is nothing to undo yet.
                        "undo" -> Text(
                            "↶ Undo", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = if (vm.undoCount > 0) Palette.Ink else Palette.InkDim.copy(alpha = .5f),
                            modifier = Modifier.testTag("undo").clip(RoundedCornerShape(16.dp)).background(Palette.FeltLight)
                                .clickable(enabled = vm.undoCount > 0) { vm.undo() }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                        // One tap: full guidance, hints only when asked, or no hints at all.
                        "level" -> Text(
                            when (vm.tutorLevel) { TutorLevel.FULL -> "🎓 Full"; TutorLevel.FIRST -> "✋ You first"; TutorLevel.HINTS -> "💡 Hints"; TutorLevel.OFF -> "🔕 No hints" },
                            fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink,
                            modifier = Modifier.testTag("level-chip").clip(RoundedCornerShape(16.dp)).background(Palette.FeltLight)
                                .clickable { vm.cycleTutor() }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                        "hide" -> Text(
                            "▲ Hide", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Ink,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(Palette.FeltLight)
                                .clickable { vm.setTutorCollapsedPref(true) }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                        "auto" -> Text(
                            if (vm.autoPlay) "Auto ■" else "Auto ▶", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = if (vm.autoPlay) Color.White else Palette.Ink,
                            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (vm.autoPlay) Palette.Bad else Palette.FeltLight)
                                .clickable { vm.setAuto(!vm.autoPlay) }.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                        else -> tabs.firstOrNull { "t${it.first}" == id }?.let { (tid, label) ->
                            val on = tid == tab
                            Text(
                                label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                color = if (on) Palette.OnGold else Palette.Ink,
                                modifier = Modifier.testTag("tab-$tid").clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Gold else Palette.FeltDark)
                                    .clickable { vm.tutorTab = tid }.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (tab == 4) { ReadTab(vm, g, v); return@Column }
            if (tab == 6) { MyHandTab(vm); return@Column }
            if (tab == 5) { TilesLeftTab(vm, g, v, advice); return@Column }
            if (vm.autoPlay) {
                NoteBox("Auto-play is on: the computer is playing your hand with the tutor's best moves. Tap \"Auto ■\" to take over again." +
                    (vm.autoNote?.let { "\nLast move: $it" } ?: ""), Palette.Bad)
            }
            if (tab == 0 || shown == null) {
                for ((l, strategy) in lines) {
                    Text(l, color = if (strategy) Palette.Blue else Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp,
                        fontWeight = if (strategy) FontWeight.Bold else FontWeight.Normal)
                }
            }
            if (advice == null) {
                FocusBox(vm, g, vm.version)
    TargetBox(vm, info)
                if (st.phase == Phase.DISCARD || st.phase == Phase.RESPOND) {
                    val who = when {
                        vm.paused -> "Paused after undo: tap ↶ Undo to go further back, or ▶ Resume to carry on."
                        st.turn == HUMAN -> "Discarding your drawn tile (you are in riichi)…"
                        else -> "${PLAYER_NAMES[st.turn]} is thinking…"
                    }
                    Text(who, color = Palette.Ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (vm.tutorLevel != TutorLevel.OFF && (st.phase == Phase.DISCARD || st.phase == Phase.RESPOND)) HandNowSection(vm, null)
                return@Column
            }
            if (shown == null) {
                Text(
                    when {
                        vm.tutorLevel == TutorLevel.HINTS -> "Your move. Tap Hint if you would like advice."
                        vm.tutorLevel == TutorLevel.FIRST && st.phase == Phase.DISCARD -> "Your move. Which tile would you throw? Tap it, and the tutor will show its own pick next to yours."
                        vm.tutorLevel == TutorLevel.FIRST -> "Your move. Tap Hint if you would like advice."
                        else -> "Your move."
                    },
                    color = Palette.Ink, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp),
                )
                return@Column
            }
            when (tab) {
                1 -> PlanTab(vm, info)
                2 -> CompareTab(vm, info)
                3 -> SafetyTab(vm, info)
                else -> MoveTab(vm, g, st, shown, info)
            }
        }
    }
}

@Composable
private fun NoteBox(text: String, color: Color) {
    Text(
        text, color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp,
        modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = .16f)).border(1.dp, color, RoundedCornerShape(8.dp)).padding(8.dp),
    )
}

@Composable
private fun Note(text: String, color: Color) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun MoveTab(vm: GameViewModel, g: Game, st: GameState, shown: Advice, info: CoachInfo?) {
    KanChance(g, vm.version)
    vm.undoneLabel?.let { NoteBox("You went back: took back $it. Choose again, or tap ↶ Undo to go back to your decision before that.", Palette.Blue) }
    FocusBox(vm, g, vm.version)
    TargetBox(vm, info)
    for (n in vm.planNotes) NoteBox(n, Palette.Blue)
    val events = st.events.drop(vm.eventMark.coerceAtMost(st.events.size))
    for (m in Tutor.missedWins(g, HUMAN, events, PLAYER_NAMES)) Note(m, Palette.Warn)
    val riichiPick = vm.riichiMode
    // "You pick first": first say whether you matched the tutor, then its reasons.
    if (vm.tutorLevel == TutorLevel.FIRST && vm.selectedTile >= 0 && !riichiPick) {
        val pick = when (val r = shown.recommended) { is Action.Discard -> r.tile; is Action.Riichi -> r.tile; else -> -1 }
        if (pick == vm.selectedTile) NoteBox("✓ Same as the tutor! ${Tiles.name(pick)} is its pick too. Tap it again to discard.", Palette.Good)
        else if (pick >= 0) NoteBox("You picked ${Tiles.name(vm.selectedTile)}. The tutor would throw ${Tiles.name(pick)} (lit up in your hand). Tap ${Tiles.name(vm.selectedTile)} again to keep your choice, or tap ${Tiles.name(pick)}.", Palette.Blue)
    }
    Text(
        if (riichiPick) "Riichi: tap the tile to discard, then tap it again to confirm." else shown.headline,
        color = Palette.Good, fontSize = 17.sp, fontWeight = FontWeight.Bold, lineHeight = 21.sp, modifier = Modifier.padding(top = 4.dp),
    )
    Text(shown.reason, color = Palette.Ink, fontSize = 14.sp, lineHeight = 19.sp)
    if (info != null && info.summary.isNotEmpty()) Text(info.summary, color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
    if (vm.selectedTile >= 0 && !riichiPick) {
        val note = Tutor.discardNote(g, HUMAN, vm.selectedTile, PLAYER_NAMES)
        if (note != null) Note("You picked ${Tiles.name(vm.selectedTile)}. $note Tap it again to discard it anyway.", Palette.Warn)
        else Note("Tap ${Tiles.name(vm.selectedTile)} again to discard it.", Palette.Good)
        info?.rows?.firstOrNull { it.tile == vm.selectedTile }?.let { r ->
            Text("${Tiles.name(r.tile)} ranks #${r.rank} of ${info.rows.size} · ${r.ukeire} useful tiles · next draw helps ${"%.0f".format(r.chance * 100)}%. See \"Compare\" for every tile.",
                color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
    if (shown.status.isNotEmpty()) Text(shown.status, color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
    if (shown.improving.isNotEmpty() && shown.improving.size <= 12) {
        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tiles you want: ", color = Palette.InkDim, fontSize = 13.sp)
            for (k in shown.improving) TileView(k, 18.dp, labels = vm.labels)
        }
    }
    HandNowSection(vm, info)
    if (info != null) DrawChance(g, shown.improving, info.shanten)
    if (info != null && info.values.isNotEmpty()) {
        Text("If you win, your hand is worth:", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        for (wv in info.values) {
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                TileView(wv.tile, 18.dp, labels = vm.labels)
                Text(
                    "  " + listOfNotNull(wv.ron?.let { "ron ${fmt(it)}" }, wv.tsumo?.let { "tsumo ${fmt(it)} total" }).joinToString(" · ").ifEmpty { "cannot win" } +
                        " — ${wv.desc}" + if (wv.withRiichi) " (after declaring riichi)" else "",
                    color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
        Text("Riichi sticks and repeat counters on the table are added on top. Open \"Scores\" to see how this compares with the others.", color = Palette.InkDim, fontSize = 11.sp, lineHeight = 14.sp)
    }
    for (wn in shown.warnings) Note(wn, Palette.Warn)
    for (o in shown.options) {
        val c = when (o.verdict) { Verdict.RECOMMENDED -> Palette.Good; Verdict.FINE -> Palette.Blue; Verdict.AVOID -> Palette.Bad }
        val tag = when (o.verdict) { Verdict.RECOMMENDED -> "recommended"; Verdict.FINE -> "possible"; Verdict.AVOID -> "not now" }
        Column(Modifier.padding(top = 6.dp)) {
            Row {
                Text(o.label, color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text("  $tag", color = c, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Text("${o.what} ${o.why}", color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
    for (id in shown.terms.filter { vm.isNewTerm(it) }.take(3)) {
        val t = Glossary[id]
        Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Palette.FeltDark).padding(8.dp)) {
            Text("New word: ${t.word}", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(t.definition, color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp)
        }
    }
}

/** A planned hand: tiles you hold are solid, tiles you still need are faded with a green outline. */
@Composable
private fun PlanTiles(plan: HandPlan, labels: Boolean, w: Dp) {
    Row(Modifier.padding(top = 3.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
        for (grp in plan.groups) {
            Row(Modifier.padding(end = 4.dp)) {
                for (t in grp) TileView(t.kind, w, labels = labels, outline = if (t.have) null else Palette.Good, tint = if (t.have) null else Color(0xFFDDF3E2))
            }
        }
        for (m in plan.melds) MeldView(m, HUMAN, w * .9f, labels, Modifier.padding(end = 4.dp))
    }
}

@Composable
private fun PlanTab(vm: GameViewModel, info: CoachInfo?) {
    val plans = info?.plans ?: return
    ChooseGoalButton(vm)
    TargetBox(vm, info)
    Text("Finished hands you can build from your tiles", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
    Text("Tiles with a green outline are the ones you still need. The closest and most valuable hands come first.", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    plans.forEachIndexed { i, plan ->
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(8.dp)) {
            Text("${i + 1}. ${plan.label}", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            val needs = plan.needed.distinct().joinToString(", ") { Tiles.name(it) }
            Text(
                "Needs ${plan.needed.size} more tile${if (plan.needed.size == 1) "" else "s"}: $needs (${plan.chances} unseen) · worth about ${plan.han} han",
                color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp,
            )
            PlanTiles(plan, vm.labels, 20.dp)
            TargetChip(vm, plan)
            val why = when {
                plan.needsRiichi -> "No scoring pattern of its own: keep it closed and declare riichi when it is ready."
                else -> plan.yaku.joinToString(" ") { "${it.english}: ${it.desc}" }
            }
            Text(why, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun CompareRow(vm: GameViewModel, r: mahjong.engine.Coach.DiscardRow, selected: Boolean, best: mahjong.engine.Coach.DiscardRow?) {
    val border = when { selected -> Palette.Gold; r.recommended -> Palette.Good; else -> Color.Transparent }
    Row(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark)
        .border(2.dp, border, RoundedCornerShape(10.dp)).clickable { vm.selectedTile = r.tile }.padding(8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("#${r.rank}", color = if (r.rank == 1) Palette.Good else Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            TileView(r.tile, 26.dp, labels = vm.labels)
        }
        Column(Modifier.padding(start = 8.dp)) {
            Text(
                "${if (selected) "Your pick: " else ""}${Tiles.name(r.tile)} · ${if (r.shanten <= 0) "ready" else "${r.shanten} away"} · ${r.ukeire} useful tiles · next draw helps ${"%.0f".format(r.chance * 100)}%",
                color = if (r.recommended) Palette.Good else Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
            Text(r.text, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
            if (selected && best != null && best.tile != r.tile) {
                Text(
                    "Compared with ${Tiles.name(best.tile)} (#1): " + when {
                        r.shanten > best.shanten -> "it puts you ${r.shanten - best.shanten} step${if (r.shanten - best.shanten == 1) "" else "s"} further from ready."
                        r.ukeire < best.ukeire -> "${best.ukeire - r.ukeire} fewer tiles would help you (${"%.0f".format(r.chance * 100)}% vs ${"%.0f".format(best.chance * 100)}% on the next draw)."
                        r.danger > best.danger -> "it is riskier against the riichi."
                        else -> "almost the same; either is fine."
                    },
                    color = Palette.Warn, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun CompareTab(vm: GameViewModel, info: CoachInfo?) {
    val i = info ?: return
    val best = i.rows.minByOrNull { it.rank }
    Text("Every possible discard, best first", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text("\"Useful tiles\" counts only copies you cannot see; tiles already in the discard piles can never come. Tap a row, or a tile in your hand, to compare it with the best one.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    Text(i.summary, color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
    val sel = i.rows.firstOrNull { it.tile == vm.selectedTile }
    if (sel != null) CompareRow(vm, sel, true, best)
    for (r in i.rows.sortedBy { it.rank }) if (r !== sel) CompareRow(vm, r, false, best)
}

@Composable
private fun SafetyTab(vm: GameViewModel, info: CoachInfo?) {
    val rows = info?.safety ?: return
    Text("How safe is each tile against the riichi?", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text("A player in riichi wins on one specific set of tiles. Tiles they have thrown away can never be among them, and some others are unlikely. The coloured bars under your hand show the same thing.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    for (r in rows) {
        Row(Modifier.padding(top = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.Top) {
            TileView(r.tile, 24.dp, labels = vm.labels)
            Box(Modifier.padding(start = 6.dp, top = 6.dp).size(10.dp).clip(RoundedCornerShape(5.dp)).background(dangerColor(r.danger)))
            Text(r.why, color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(start = 6.dp))
        }
    }
}

@Composable
private fun GameMenu(vm: GameViewModel, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text("Back to the game") } },
        dismissButton = { TextButton({ onClose(); vm.quitToHome() }) { Text("Save and quit") } },
        title = { Text("Options") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SettingsBlock(vm)
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Auto-play my hand", color = Palette.Ink, fontSize = 15.sp)
                        Text("The computer plays your seat with the best moves and explains each one, so you can watch and learn.", color = Palette.InkDim, fontSize = 13.sp)
                    }
                    androidx.compose.material3.Switch(vm.autoPlay, { vm.setAuto(it) })
                }
                TextButton({ onClose(); vm.openGlossary() }) { Text("Open the word list and yaku list") }
                TextButton({ onClose(); vm.openScoring() }) { Text("How scoring works") }
            }
        },
    )
}

/** "Chance your next draw helps" — teaches that tiles already visible cannot be drawn. */
@Composable
private fun DrawChance(g: Game, improving: List<Int>, shanten: Int) {
    val st = g.state
    if (improving.isEmpty() || st.players[HUMAN].riichi && shanten != 0) return
    val unseen = Analysis.unseen(st, HUMAN)
    val hidden = unseen.sum()
    val good = improving.distinct().sumOf { unseen[it] }
    if (hidden == 0) return
    val p = good.toDouble() / hidden
    val draws = (st.wall.size + 3) / 4
    val atLeastOnce = 1 - Math.pow(1 - p, draws.toDouble())
    val what = if (shanten == 0) "a winning tile" else "a tile that helps"
    Text(
        "Chance your next draw is $what: ${(p * 100).toInt()}% ($good of the $hidden tiles you cannot see). " +
            "Over your ~$draws remaining draws: about ${(atLeastOnce * 100).toInt()}%. Copies already in the discard piles or in your hand can never be drawn, so they don't count.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun ReadTab(vm: GameViewModel, g: Game, v: Int) {
    val reads = remember(v) { (1..3).filter { g.state.isActive(it) }.map { Reader.read(g, HUMAN, it, PLAYER_NAMES) } }
    Text("Reading the other players", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text("You cannot see their tiles, but their discards and called sets give clues: what they don't need, what they are collecting, and which tiles are safe to give them.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    for (r in reads.sortedByDescending { it.threat }) {
        val c = when (r.threat) { 2 -> Palette.Bad; 1 -> Palette.Warn; else -> Palette.FeltLight }
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark)
            .border(1.5.dp, c, RoundedCornerShape(10.dp)).padding(8.dp)) {
            Text("${PLAYER_NAMES[r.seat]}${when (r.threat) { 2 -> " · DANGER"; 1 -> " · watch"; else -> "" }}", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(r.status, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
            for (cl in r.clues) Text("• $cl", color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            if (r.careful.isNotEmpty()) {
                Text(if (g.state.players[r.seat].riichi) "Could be what they are waiting for:" else "Tiles they may want:", color = Palette.Bad, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) { for (t in r.careful) TileView(t, 20.dp, labels = vm.labels) }
            }
            if (r.safe.isNotEmpty()) {
                Text("Safe against them (already in their discards):", color = Palette.Good, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) { for (t in r.safe) TileView(t, 20.dp, labels = vm.labels) }
            }
        }
    }
}

@Composable
private fun TilesLeftTab(vm: GameViewModel, g: Game, v: Int, advice: Advice?) {
    val st = g.state
    val unseen = remember(v) { Analysis.unseen(st, HUMAN) }
    val want = advice?.improving?.toSet() ?: emptySet()
    Text("How many of each tile could still come", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text("There are 4 of every tile. The number under each tile counts the copies you cannot see (in the wall or other hands). Tiles in the discard piles, in called sets or in your own hand are already used up. Green outlines are tiles your hand wants.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
    Text("Why it matters: waiting on a tile whose copies are mostly visible is hopeless, and a tile with all 4 copies visible can't be anyone's winning tile.",
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
    for (row in listOf(0 until 9, 9 until 18, 18 until 27, 27 until 34)) {
        Row(Modifier.padding(top = 6.dp)) {
            for (k in row) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TileView(k, 30.dp, labels = vm.labels, dim = unseen[k] == 0, outline = if (k in want) Palette.Good else null)
                    Text("${unseen[k]}", color = when (unseen[k]) { 0 -> Palette.Bad; 1 -> Palette.Warn; else -> Palette.Ink }, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** The tutor folded into one line, so the table gets the space. */
@Composable
private fun HintBar(vm: GameViewModel, g: Game, v: Int, advice: Advice?, shown: Advice?, modifier: Modifier) {
    val st = g.state
    val text = when {
        vm.autoPlay -> "Auto-play is playing your hand."
        shown != null -> if (vm.riichiMode) "Riichi: tap the tile to discard, then tap it again." else shown.headline
        advice != null && vm.tutorLevel == TutorLevel.FIRST && st.phase == Phase.DISCARD -> "Your move. Tap the tile you'd throw first."
        advice != null && vm.tutorLevel != TutorLevel.FULL -> "Your move. Tap Hint for advice."
        advice != null -> "Your move."
        st.phase == Phase.DISCARD || st.phase == Phase.RESPOND -> "${PLAYER_NAMES[st.turn]} is thinking…"
        else -> ""
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.Top) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
                .clickable { vm.setTutorCollapsedPref(false) }.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = if (shown != null) Palette.Good else Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("↶ Undo", color = if (vm.undoCount > 0) Palette.Ink else Palette.InkDim.copy(alpha = .5f), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(12.dp)).background(Palette.FeltLight).clickable(enabled = vm.undoCount > 0) { vm.undo() }.padding(horizontal = 8.dp, vertical = 3.dp))
            Text("▼ Hints", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
        }
        val plan = vm.coach?.plans?.firstOrNull() ?: vm.handNow?.plans?.firstOrNull()
        if (plan != null && vm.tutorLevel != TutorLevel.OFF) {
            Text("Aim for: ${plan.label} · still need ${plan.needed.distinct().joinToString(", ") { Tiles.name(it) }}",
                color = Palette.InkDim, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 18.dp))
        }
    }
}

/** "Your hand right now": its finished sets, pair, almost-sets and loose tiles, and the hands it can become. */
@Composable
private fun HandNowSection(vm: GameViewModel, info: CoachInfo?) {
    val hn = vm.handNow ?: return
    val b = hn.breakdown
    val w = 17.dp
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(8.dp)) {
        Text(
            "Your hand right now · " + when { hn.shanten < 0 -> "complete!"; hn.shanten == 0 -> "ready (tenpai)"; else -> "${hn.shanten} tile${if (hn.shanten == 1) "" else "s"} from ready" },
            color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        )
        @Composable fun Line(label: String, color: Color, content: @Composable () -> Unit) {
            Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(62.dp))
                content()
            }
        }
        val meldCount = vm.game?.state?.players?.get(HUMAN)?.melds?.size ?: 0
        if (b.sets.isNotEmpty() || meldCount > 0) Line("Sets ✓", Palette.Good) {
            for (g in b.sets) Row(Modifier.padding(end = 5.dp)) { for (t in g) TileView(t, w, labels = vm.labels) }
            if (meldCount > 0) Text(" + $meldCount called", color = Palette.InkDim, fontSize = 12.sp)
        }
        b.pair?.let { p -> Line("Pair", Palette.Blue) { for (t in p) TileView(t, w, labels = vm.labels) } }
        if (b.partials.isNotEmpty()) Line("Almost", Palette.Warn) {
            for ((tiles, want) in b.partials) {
                Row(Modifier.padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (t in tiles) TileView(t, w, labels = vm.labels)
                    Text(" needs ", color = Palette.InkDim, fontSize = 11.sp)
                    for (t in want) TileView(t, w * .85f, labels = vm.labels, outline = Palette.Good)
                    Spacer(Modifier.width(8.dp))
                }
            }
        }
        if (b.loose.isNotEmpty()) Line("Loose", Palette.InkDim) { for (t in b.loose) TileView(t, w, labels = vm.labels, dim = true) }
        val plans = info?.plans?.takeIf { it.isNotEmpty() } ?: hn.plans
        if (plans.isNotEmpty()) {
            Text("Hands you can aim for", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            for (plan in plans) {
                Text("${plan.label} · need ${plan.needed.size}: ${plan.needed.distinct().joinToString(", ") { Tiles.name(it) }} · ~${plan.han} han",
                    color = Palette.Ink, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                PlanTiles(plan, vm.labels, 15.dp)
                TargetChip(vm, plan)
            }
            Text("This updates every time you draw, discard or call a tile.", color = Palette.InkDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** Shows the player's chosen goal and how to keep heading for it. */
@Composable
private fun TargetBox(vm: GameViewModel, info: CoachInfo?) {
    val t = vm.target ?: return
    val ta = info?.target
    Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Blue.copy(alpha = .14f))
        .border(1.dp, Palette.Blue, RoundedCornerShape(10.dp)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Your goal: $t", color = Palette.Blue, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Change", color = Palette.Ink, fontSize = 12.sp, modifier = Modifier.clickable { vm.goalPicker = true }.padding(4.dp))
            Text("Clear", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.clickable { vm.chooseTarget(null) }.padding(4.dp))
        }
        when {
            info == null -> Text("Thinking…", color = Palette.InkDim, fontSize = 12.sp)
            ta != null -> {
                Text(ta.text, color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp)
                ta.bestOverall?.let { b ->
                    Text("Tip: ${b.label} looks easier right now (needs ${b.needed.size}, about ${b.han} han). You can keep your goal, or switch.",
                        color = Palette.Warn, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
                    Text("Switch to ${b.family}", color = Palette.OnGold, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Gold).clickable { vm.chooseTarget(b.family) }.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
    }
}

/** A button that opens the list of goals. */
@Composable
fun ChooseGoalButton(vm: GameViewModel) {
    Text(if (vm.target == null) "🎯 Choose a goal (any hand)" else "🎯 Goal: ${vm.target} · change", color = Palette.OnGold, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag("choose-goal").padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Gold)
            .clickable { vm.goalPicker = true }.padding(horizontal = 12.dp, vertical = 6.dp))
}

/** Every goal you can pick, with the ones that suit your tiles marked. */
@Composable
fun GoalPickerDialog(vm: GameViewModel) {
    val recommended = (vm.coach?.plans.orEmpty() + vm.handNow?.plans.orEmpty()).map { it.family }.toSet()
    val goals = mahjong.engine.Goals.all.sortedByDescending { it in recommended }
    AlertDialog(
        onDismissRequest = { vm.goalPicker = false },
        confirmButton = { TextButton({ vm.goalPicker = false }) { Text("Close") } },
        dismissButton = { if (vm.target != null) TextButton({ vm.chooseTarget(null); vm.goalPicker = false }) { Text("No goal") } },
        title = { Text("Choose your goal") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Pick any hand, even if it isn't the easiest. ★ = suits your tiles right now. The tutor will steer toward your goal and say if another one looks easier.",
                    fontSize = 12.sp, color = Palette.InkDim, lineHeight = 16.sp)
                for (gName in goals) {
                    val on = gName == vm.target
                    Column(Modifier.testTag("goal-$gName").padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .background(if (on) Palette.Blue.copy(alpha = .2f) else Palette.FeltDark).clickable { vm.chooseTarget(gName); vm.goalPicker = false }.padding(8.dp)) {
                        Text((if (gName in recommended) "★ " else "") + gName + if (on) "  ✓" else "", fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            color = if (gName in recommended) Palette.Gold else Palette.Ink)
                        Text(mahjong.engine.Goals.describe(gName), fontSize = 12.sp, color = Palette.InkDim, lineHeight = 16.sp)
                    }
                }
            }
        },
    )
}

/** "Aim for this" / "✓ Target" chip for a planned hand. */
@Composable
fun TargetChip(vm: GameViewModel, plan: HandPlan) {
    val on = vm.target == plan.family
    Text(if (on) "✓ Target" else "Aim for this", color = if (on) Color.White else Palette.OnGold, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(12.dp)).background(if (on) Palette.Blue else Palette.Gold)
            .clickable { vm.chooseTarget(if (on) null else plan.family) }.padding(horizontal = 10.dp, vertical = 4.dp))
}

/** Are you ready? How far away? Which tiles win, and which discards would make you ready? */
@Composable
private fun MyHandTab(vm: GameViewModel) {
    val hn = vm.handNow ?: return
    val ready = hn.shanten == 0 && hn.tiles == 13
    val (title, color) = when {
        hn.shanten < 0 -> "Your hand is complete!" to Palette.Good
        ready -> "You are READY (tenpai)" to Palette.Good
        hn.tiles == 14 && hn.readyDiscards.isNotEmpty() -> "One discard away from ready" to Palette.Gold
        hn.shanten == 1 -> "1 tile away from ready" to Palette.Warn
        else -> "${hn.shanten} tiles away from ready" to Palette.Warn
    }
    Text(title, color = color, fontSize = 20.sp, fontWeight = FontWeight.Black)
    // a simple progress bar: ready is full
    val steps = 6f
    val progress = ((steps - hn.shanten.coerceIn(0, 6)) / steps).coerceIn(0.05f, 1f)
    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Palette.FeltDark)) {
        Box(Modifier.fillMaxWidth(if (hn.shanten < 0) 1f else progress).height(10.dp).background(color))
    }
    Text(
        when {
            ready -> "One more tile wins. Watch for it in every discard, and press Ron or Tsumo when it comes."
            hn.shanten < 0 -> "Press Tsumo or Ron if the button is showing."
            else -> "\"Tiles away\" counts how many more useful tiles you need before you are one tile from winning."
        },
        color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
    )
    if (ready) {
        Text("Your winning tiles", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (w in hn.waits) {
                Column(Modifier.padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TileView(w, 30.dp, labels = vm.labels, outline = Palette.Good, dim = hn.unseen.getOrElse(w) { 1 } == 0)
                    val left = hn.unseen.getOrElse(w) { 0 }
                    Text("$left left", color = if (left == 0) Palette.Bad else Palette.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val total = hn.waits.sumOf { hn.unseen.getOrElse(it) { 0 } }
        Text("$total winning tile${if (total == 1) "" else "s"} still hidden in the wall or other hands.", color = Palette.Ink, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        if (hn.furiten) Text("Furiten: one of these tiles is in your own discards (or you let one go), so you can only win by drawing it yourself (tsumo).",
            color = Palette.Warn, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
    }
    if (hn.tiles == 14 && hn.readyDiscards.isNotEmpty()) {
        Text("Discard one of these to be ready:", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        for ((d, w) in hn.readyDiscards.entries.sortedByDescending { e -> e.value.sumOf { hn.unseen.getOrElse(it) { 0 } } }) {
            Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                TileView(d, 24.dp, labels = vm.labels, outline = Palette.Gold)
                Text("  →  wait on  ", color = Palette.InkDim, fontSize = 12.sp)
                for (t in w) TileView(t, 20.dp, labels = vm.labels)
                Text("  (${w.sumOf { hn.unseen.getOrElse(it) { 0 } }} left)", color = Palette.Ink, fontSize = 12.sp)
            }
        }
    }
    HandNowSection(vm, vm.coach)
}

/** Explains the dora: what the indicator means, which tiles are bonus tiles, and how many you hold. */
@Composable
private fun DoraDialog(vm: GameViewModel, g: Game, onClose: () -> Unit) {
    val st = g.state
    val me = st.players[HUMAN]
    val unseen = Analysis.unseen(st, HUMAN)
    val doras = st.revealedDora.map { Tiles.doraFor(it) }
    val held = me.hand.count { it in doras } + me.melds.sumOf { m -> m.tiles.count { it in doras } }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClose) { Text("Got it") } },
        title = { Text("Dora: bonus tiles") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (ind in st.revealedDora) {
                    val d = Tiles.doraFor(ind)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            TileView(ind, 30.dp, labels = vm.labels)
                            Text("indicator", fontSize = 10.sp, color = Palette.InkDim)
                        }
                        Text("  →  ", fontSize = 18.sp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            TileView(d, 30.dp, labels = vm.labels, outline = Palette.Gold, tint = Color(0xFFFFF1C4))
                            Text("dora", fontSize = 10.sp, color = Palette.Gold, fontWeight = FontWeight.Bold)
                        }
                        Text("  ${unseen[d]} more still hidden", fontSize = 12.sp, color = Palette.InkDim)
                    }
                    Text(
                        "The face-up ${Tiles.name(ind)} is one of its 4 copies, so only 3 other ${Tiles.name(ind)} can still turn up. " +
                            "The bonus tile ${Tiles.name(d)} is not used up: all 4 copies of it are still in play (${unseen[d]} of them not seen yet by you).",
                        fontSize = 12.sp, lineHeight = 16.sp, color = Palette.InkDim, modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text("The tile turned over in the dead wall is only the indicator. The dora is the NEXT tile after it: 3 → 4, 9 → 1, East → South → West → North → East, White → Green → Red → White.",
                    fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 10.dp))
                Text("Every dora in your winning hand adds 1 han. A pair of dora adds 2, a triplet 3. That can turn a cheap hand into a big one.",
                    fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
                Text(if (held == 0) "You hold no dora right now." else "You hold $held dora right now: +$held han if you win. They are tinted gold in your hand.",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Gold, modifier = Modifier.padding(top = 6.dp))
                Text("What to aim for: keep dora when they fit your hand, and use them in sets. But dora are not a yaku: you still need a yaku (like riichi) to win.",
                    fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
                Text("More dora appear when someone makes a kan (a new indicator is turned over each time). If you win after riichi, the tiles under the indicators are turned over too: ura dora, an extra surprise bonus.",
                    fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
                Text("Where are they? The last 14 tiles of the wall are the dead wall: replacement tiles for kans plus the indicators. Nobody draws from it normally. It's the lighter tile in the ring in the middle of the table.",
                    fontSize = 12.sp, lineHeight = 16.sp, color = Palette.InkDim, modifier = Modifier.padding(top = 6.dp))
            }
        },
    )
}

/** When you can make a kan: the chance that the replacement tile from the dead wall wins straight away (Rinshan Kaihou). */
@Composable
private fun KanChance(g: Game, v: Int) {
    if (v < 0) return
    val st = g.state
    if (!(st.phase == Phase.DISCARD && st.turn == HUMAN)) return
    val acts = g.legalActions(HUMAN)
    val kan = acts.firstOrNull { it is Action.ClosedKan || it is Action.AddedKan } ?: return
    val pl = st.players[HUMAN]
    val k = if (kan is Action.ClosedKan) kan.tile else (kan as Action.AddedKan).tile
    val c = pl.counts()
    val meldsAfter = pl.melds.size + if (kan is Action.ClosedKan) 1 else 0
    if (kan is Action.ClosedKan) c[k] -= 4 else c[k] -= 1
    val waits = mahjong.engine.Shanten.waits(c, meldsAfter)
    val unseen = Analysis.unseen(st, HUMAN)
    val hidden = unseen.sum().coerceAtLeast(1)
    val text = if (waits.isEmpty()) {
        "If you kan now, you draw a replacement tile from the dead wall. Your hand would not be ready yet, so it can't win straight away (no Rinshan Kaihou this time)."
    } else {
        val good = waits.sumOf { unseen[it] }
        "If you kan now, the replacement tile wins straight away (Rinshan Kaihou) about ${"%.0f".format(good * 100.0 / hidden)}% of the time: $good of your winning tiles (${Tiles.names(waits)}) are among the $hidden tiles you can't see." +
            if (st.focus == mahjong.engine.Focus.RINSHAN) " In focus training the replacement tile has been set up for you; in a normal game this is your real chance." else ""
    }
    Text(text, color = Palette.Gold, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 6.dp))
}


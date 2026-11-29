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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Action
import mahjong.engine.Advice
import mahjong.engine.Analysis
import mahjong.engine.Coach
import mahjong.engine.Game
import mahjong.engine.GameState
import mahjong.engine.Glossary
import mahjong.engine.HandPlan
import mahjong.engine.Phase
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
    val anim = remember(g) { TableAnimator() }
    vm.animator = anim
    anim.density = LocalDensity.current.density
    LaunchedEffect(g) { anim.run(g) { vm.animations } }
    val advice = remember(v) { vm.advice() }
    val shown = if (vm.tutorLevel == TutorLevel.FULL || (vm.tutorLevel == TutorLevel.HINTS && vm.hintShown)) advice else null

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { anim.rootOrigin = it.positionInRoot() }) {
        val w = maxWidth.value
        val h = maxHeight.value
        val handTile = minOf((w - 16f) / 14.6f, 44f)
        val meldTile = handTile * .7f
        val fixed = 38f + 54f + (meldTile * 1.36f + 12f) + (handTile * 1.36f + 26f)
        val geo = remember(w, h) { TableGeometry.fit(w - 4f, h - fixed - 190f) }
        anim.geo = geo
        Column(Modifier.fillMaxSize()) {
            key(v) { Header(st, vm.labels) { menu = true } }
            TutorPanel(vm, g, v, advice, shown, Modifier.weight(1f))
            key(v) { ActionBar(vm, g, advice, shown) }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                key(v, anim.shown) {
                    TableView(g, v, geo, vm.labels, anim, Modifier.onGloballyPositioned { anim.tableOrigin = it.positionInRoot() })
                }
            }
            key(v, anim.shown) {
                MyMelds(vm, g, meldTile.dp, anim)
                MyHand(vm, g, handTile.dp, shown, anim)
            }
        }
        FlightLayer(anim, vm.labels)
        key(v) {
            if (st.phase == Phase.HAND_END && anim.endShown) HandResultOverlay(vm, g, maxWidth)
            if (st.phase == Phase.GAME_END && anim.endShown) GameOverOverlay(vm, g)
        }
    }
    if (menu) GameMenu(vm) { menu = false }
}

@Composable
private fun Header(st: GameState, labels: Boolean, onMenu: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(38.dp).background(Palette.FeltDark).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Dora", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(4.dp))
        for (ind in st.revealedDora) TileView(Tiles.doraFor(ind), 22.dp, labels = labels)
        Spacer(Modifier.width(10.dp))
        Text("Repeats ${st.honba} · Riichi bets ${st.riichiSticks}", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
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
    val pending = pendingFor(st, anim.shown)
    val hand = pl.hand
    val hasDrawn = pl.drawn >= 0 && hand.isNotEmpty()
    val recIndex = hand.lastIndexOf(recTile)
    Column(Modifier.fillMaxWidth().background(Palette.FeltDark).padding(top = 4.dp, bottom = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val wind = st.seatWind(HUMAN) - Tiles.EAST
            Text(
                "Your hand · ${Tiles.WIND_NAMES[wind]}${if (wind == 0) " (dealer)" else ""}",
                color = if (acts.isNotEmpty()) Palette.Gold else Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
            if (pl.riichi) Text("  RIICHI", color = Palette.Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (danger != null) {
                Spacer(Modifier.weight(1f))
                Text("bars = danger vs riichi", color = Palette.InkDim, fontSize = 11.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
            hand.forEachIndexed { i, t ->
                val isDrawn = hasDrawn && i == hand.size - 1
                if (isDrawn) Spacer(Modifier.width(tileW * .3f))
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
                        t, tileW, labels = vm.labels,
                        dim = acts.isNotEmpty() && !canTap,
                        outline = when { selected -> Palette.Gold; i == recIndex -> Palette.Good; else -> null },
                    )
                    val d = danger?.get(t)
                    Box(Modifier.padding(top = 2.dp).size(tileW * .7f, 4.dp).clip(RoundedCornerShape(2.dp))
                        .background(if (d == null) Color.Transparent else dangerColor(d)))
                }
            }
        }
    }
}

@Composable
private fun ActionBar(vm: GameViewModel, g: Game, advice: Advice?, shown: Advice?) {
    val acts = if (HUMAN in g.actors()) g.legalActions(HUMAN) else emptyList()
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
    val needHint = vm.tutorLevel == TutorLevel.HINTS && advice != null && !vm.hintShown
    Row(
        Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (buttons.isEmpty() && !canRiichi && !needHint) {
            val text = when {
                acts.isNotEmpty() -> "Tap a tile in your hand to select it, tap again to discard"
                g.state.phase == Phase.HAND_END || g.state.phase == Phase.GAME_END -> ""
                else -> "Waiting for the other players…"
            }
            Text(text, color = Palette.InkDim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
        if (canRiichi) {
            BigButton(if (vm.riichiMode) "Cancel" else "Riichi", { vm.riichiMode = !vm.riichiMode; vm.selectedTile = -1 },
                Modifier.weight(1f), color = Color(0xFFFF9F1C), starred = shown?.recommended is Action.Riichi && !vm.riichiMode)
        }
        for ((label, a, color) in buttons) {
            BigButton(label, { vm.humanAct(a) }, Modifier.weight(1f), color = color, textColor = Color.White, starred = shown?.recommended == a)
        }
        if (needHint) BigButton("Hint", { vm.hintShown = true }, Modifier.weight(1f), color = Palette.Good)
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
        if (info != null && info.plans.isNotEmpty()) add(1 to "Hand plan")
        if (info != null && info.rows.isNotEmpty()) add(2 to "Compare")
        if (info != null && info.safety.isNotEmpty()) add(3 to "Safety")
    }
    val tab = if (tabs.any { it.first == vm.tutorTab }) vm.tutorTab else 0
    Column(
        modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp)).background(Palette.Panel),
    ) {
        if (shown != null && tabs.size > 1) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((id, label) in tabs) {
                    val on = id == tab
                    Text(
                        label, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = if (on) Color(0xFF2A2000) else Palette.Ink,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Palette.Gold else Palette.FeltDark)
                            .clickable { vm.tutorTab = id }.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (tab == 0 || shown == null) {
                for ((l, strategy) in lines) {
                    Text(l, color = if (strategy) Palette.Blue else Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp,
                        fontWeight = if (strategy) FontWeight.Bold else FontWeight.Normal)
                }
            }
            if (advice == null) {
                if (st.phase == Phase.DISCARD || st.phase == Phase.RESPOND) {
                    val who = if (st.turn == HUMAN) "Discarding your drawn tile (you are in riichi)…" else "${PLAYER_NAMES[st.turn]} is thinking…"
                    Text(who, color = Palette.Ink, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
                }
                return@Column
            }
            if (shown == null) {
                Text(
                    if (vm.tutorLevel == TutorLevel.HINTS) "Your move. Tap Hint if you would like advice." else "Your move.",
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
    for (n in vm.planNotes) NoteBox(n, Palette.Blue)
    val events = st.events.drop(vm.eventMark.coerceAtMost(st.events.size))
    for (m in Tutor.missedWins(g, HUMAN, events, PLAYER_NAMES)) Note(m, Palette.Warn)
    val riichiPick = vm.riichiMode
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
    }
    if (shown.status.isNotEmpty()) Text(shown.status, color = Palette.InkDim, fontSize = 13.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 3.dp))
    if (shown.improving.isNotEmpty() && shown.improving.size <= 12) {
        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tiles you want: ", color = Palette.InkDim, fontSize = 13.sp)
            for (k in shown.improving) TileView(k, 18.dp, labels = vm.labels)
        }
    }
    info?.plans?.firstOrNull()?.let { plan ->
        Text("Hand to aim for: ${plan.label}", color = Palette.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        PlanTiles(plan, vm.labels, 17.dp)
        if (info.plans.size > 1) Text("Open \"Hand plan\" to see ${info.plans.size - 1} other possible hand${if (info.plans.size > 2) "s" else ""}.", color = Palette.InkDim, fontSize = 12.sp)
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
    Text("Finished hands you can build from your tiles", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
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
            val why = when {
                plan.needsRiichi -> "No scoring pattern of its own: keep it closed and declare riichi when it is ready."
                else -> plan.yaku.joinToString(" ") { "${it.english}: ${it.desc}" }
            }
            Text(why, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun CompareTab(vm: GameViewModel, info: CoachInfo?) {
    val i = info ?: return
    Text("Why this discard and not another?", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text(i.summary, color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))
    for (r in i.rows) {
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(8.dp)) {
            TileView(r.tile, 26.dp, labels = vm.labels, outline = if (r.recommended) Palette.Good else null)
            Column(Modifier.padding(start = 8.dp)) {
                Text(
                    "${if (r.recommended) "Discard ${Tiles.name(r.tile)}" else "If you discard ${Tiles.name(r.tile)}"} · ${if (r.shanten <= 0) "ready" else "${r.shanten} away"} · ${r.ukeire} useful tiles",
                    color = if (r.recommended) Palette.Good else Palette.Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
                Text(r.text, color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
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
                TextButton({ onClose(); vm.openGlossary() }) { Text("Open the word list and yaku list") }
            }
        },
    )
}

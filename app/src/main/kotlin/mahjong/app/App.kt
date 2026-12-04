package mahjong.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Difficulty
import mahjong.engine.Phase

@Composable
fun App(vm: GameViewModel) {
    val view = androidx.compose.ui.platform.LocalView.current
    val light = Palette.current.light
    androidx.compose.runtime.SideEffect {
        (view.context as? android.app.Activity)?.window?.let { w ->
            androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }
    AppTheme {
        Surface(Modifier.fillMaxSize(), color = Palette.Felt) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when (vm.screen) {
                    Screen.HOME -> HomeScreen(vm)
                    Screen.LESSON -> LessonScreen(vm)
                    Screen.GAME -> GameScreen(vm)
                    Screen.GLOSSARY -> GlossaryScreen(vm)
                    Screen.SCORING -> ScoringScreen(vm)
                    Screen.REPLAY -> ReplayScreen(vm)
                    Screen.COLLECTION -> CollectionScreen(vm)
                    Screen.QUIZ -> QuizScreen(vm)
                    Screen.DRILL -> DrillScreen(vm)
                    Screen.FOCUS -> FocusScreen(vm)
                    Screen.PROGRESS -> ProgressScreen(vm)
                    Screen.RECORDS -> RecordsScreen(vm)
                    Screen.REVIEW -> ReviewScreen(vm)
                }
                if (vm.splashTip != null) SplashScreen(vm)
            }
        }
    }
    BackHandler(vm.screen != Screen.HOME) {
        when (vm.screen) {
            Screen.GAME -> vm.quitToHome()
            Screen.GLOSSARY -> vm.screen = vm.glossaryFrom
            Screen.SCORING -> vm.screen = vm.scoringFrom
            Screen.REPLAY -> vm.screen = Screen.GAME
            Screen.COLLECTION -> vm.screen = vm.collectionFrom
            Screen.QUIZ -> vm.screen = Screen.HOME
            Screen.DRILL -> vm.screen = Screen.HOME
            Screen.FOCUS -> vm.screen = Screen.HOME
            Screen.REVIEW -> vm.screen = vm.reviewFrom
            else -> vm.screen = Screen.HOME
        }
    }
}

/** Home: streak, today's wins and the next roadmap step, opening "My progress". */
@Composable
fun ProgressButton(vm: GameViewModel) {
    val p = vm.progress
    @Suppress("UNUSED_VARIABLE") val rev = p.rev
    val streak = p.streak()
    val today = p.day(java.time.LocalDate.now()) ?: DayStat()
    val next = roadmap(vm).firstOrNull { !it.done }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel).border(1.dp, Palette.Gold, RoundedCornerShape(12.dp))
            .clickable { vm.screen = Screen.PROGRESS }.testTag("open-progress").padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📈 My progress", color = Palette.Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("🔥 $streak · 🏆 ${p.handsWon}", color = Palette.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text("Today: ${today.won} ${if (today.won == 1) "win" else "wins"} from ${today.hands} hands · ${today.seconds / 60} of ${ProgressStore.DAILY_MINUTES} min",
            color = Palette.InkDim, fontSize = 12.sp)
        next?.let { Text("Next step: ${it.title.substringAfter(". ")}", color = Palette.Good, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Reorder (▲ ▼) and show or hide the buttons along the top of the game. */
@Composable
fun TopBarSettings(vm: GameViewModel) {
    Text("Put the buttons you use most first. Switch off the ones you don't need. \"💡 Hints on / off\" switches the tutor between full guidance, hints when asked, and no hints.",
        color = Palette.InkDim, fontSize = 13.sp)
    vm.barOrder.forEachIndexed { i, id ->
        val label = BAR_ITEMS.firstOrNull { it.first == id }?.second ?: id
        val shown = id !in vm.barHidden
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("bar-$id"), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}. $label", color = if (shown) Palette.Ink else Palette.InkDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
            TextButton({ vm.moveBarItem(id, -1) }, enabled = i > 0, modifier = Modifier.testTag("bar-up-$id")) { Text("▲") }
            TextButton({ vm.moveBarItem(id, 1) }, enabled = i < vm.barOrder.size - 1, modifier = Modifier.testTag("bar-down-$id")) { Text("▼") }
            Switch(shown, { vm.setBarShown(id, it) }, modifier = Modifier.testTag("bar-show-$id"))
        }
    }
    TextButton(vm::resetBar) { Text("Reset to the usual order") }
}

/** A row of mutually exclusive choices. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.FeltDark).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for ((value, label) in options) {
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                    .background(if (on) Palette.Gold else Color.Transparent)
                    .clickable { onSelect(value) }.padding(vertical = 10.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) Palette.OnGold else Palette.Ink, fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(text, color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
}

@Composable
fun SettingsBlock(vm: GameViewModel) {
    SectionLabel("THEME")
    ThemePicker(vm.themeName, vm::setThemePref)
    SectionLabel("OPPONENT SPEED")
    Choice(Speed.entries.map { it to it.title }, vm.speed, vm::setSpeedPref)
    Text("Slow gives you more time to look at each discard.", color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    SectionLabel("TIME TO DECIDE ON CHI / PON / KAN")
    Choice(listOf(0 to "No limit", 10 to "10 s", 20 to "20 s", 30 to "30 s"), vm.callSeconds, vm::setCallSecondsPref)
    Text(
        "With a limit, the game passes for you when time runs out, as in a real game. It never passes on a winning tile, and there is no limit while the tutor is on Full guidance.",
        color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp),
    )
    SectionLabel("TOP BAR IN THE GAME")
    TopBarSettings(vm)
    SectionLabel("EXTRAS")
    Text("Off by default, so the game plays the classic way. Switch on everything at once, or just the extras you want.", color = Palette.InkDim, fontSize = 13.sp)
    @Composable fun extra(title: String, desc: String, on: Boolean, tag: String, enabled: Boolean = true, set: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = if (enabled) Palette.Ink else Palette.InkDim, fontSize = 15.sp)
                Text(desc, color = Palette.InkDim, fontSize = 13.sp)
            }
            Switch(on, set, enabled = enabled, modifier = Modifier.testTag(tag))
        }
    }
    extra("All extras", "Turn every extra below on or off.", vm.allExtras, "extras-all") { vm.setAllExtras(it) }
    extra("💰 Points under my hand", "What your hand is worth, and what each discard does to it. 🧮 shows how the points are formed.", vm.showWorth, "extra-worth", set = vm::setShowWorthPref)
    extra("Tiles from ready", "\"Your hand · 2 tiles from ready\" above your tiles, updated every move.", vm.showReady, "extra-ready", set = vm::setShowReadyPref)
    extra("🔀 Shuffle tools", "The 🔀 Reshuffle button is always on the starting panel. This adds going back to earlier deals (first, previous, next) and shuffling toward your goal.", vm.shuffleTools, "extra-shuffle", set = vm::setShuffleToolsPref)
    extra("New bonus tile notice", "A notice each time a kan opens a new dora indicator.", vm.doraNotice, "extra-dora", set = vm::setDoraNoticePref)
    extra("🦉 Guided tutor", "On your turn the tutor selects a tile (following your goal), says why and where to look. Pick another tile and it explains the difference. Tap a tile twice to discard.", vm.guided, "guided-switch", set = vm::setGuidedPref)
    extra("Tutor speaks out loud", "Reads the guided tutor's speech bubble aloud. Tap 🔊 on the bubble to mute it any time.", vm.guideSpeaks, "extra-voice", enabled = vm.guided, set = vm::setGuideSpeaksPref)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Show my possible hands at the start", color = Palette.Ink, fontSize = 15.sp)
            Text("When a hand is dealt, see which winning hands your tiles can make and pick one to aim for.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.dealTips, vm::setDealTipsPref)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Wait for me before each hand starts", color = Palette.Ink, fontSize = 15.sp)
            Text("On: the game waits until you tap \"Start the hand\". Off: it starts by itself after a few seconds.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.startWaits, vm::setStartWaitsPref, enabled = vm.dealTips)
    }
    SectionLabel("WHEN SOMEONE DECLARES RIICHI OR CALLS")
    Choice(NoticeMode.entries.map { it to it.title }, vm.noticeMode, vm::setNoticeModePref)
    Text("A notice explains what happened. The game waits a few seconds (tap it to carry on sooner), waits for your tap, or keeps going.",
        color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Discard automatically after riichi", color = Palette.Ink, fontSize = 15.sp)
            Text("Off: after riichi you tap each drawn tile yourself (one tap), and decide on tsumo and kan. On: the game discards for you.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.autoRiichiDiscard, vm::setAutoRiichiDiscardPref)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Group my hand into sets", color = Palette.Ink, fontSize = 15.sp)
            Text("Show your tiles split into sets, pair, almost-sets and loose tiles. You can also switch with the ▦ button by your hand.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.groupHand, vm::setGroupHandPref)
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Show everyone's tiles (study mode)", color = Palette.Ink, fontSize = 15.sp)
            Text("Turn the other players' hidden tiles face up to see the whole game. Great for learning, not for a fair game.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.showAll, vm::setShowAllPref)
    }
    SectionLabel("TUTOR")
    Choice(TutorLevel.entries.map { it to it.title }, vm.tutorLevel, vm::setTutorPref)
    Text(vm.tutorLevel.blurb, color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Corner numbers and letters", color = Palette.Ink, fontSize = 15.sp)
            Text("A small 1-9, E S W N or Wh G R in each tile's corner, until you can read the tiles.", color = Palette.InkDim, fontSize = 13.sp)
        }
        Switch(vm.labels, vm::setLabelsPref)
    }
}

@Composable
fun HomeScreen(vm: GameViewModel) {
    val inProgress = vm.game?.let { it.state.phase != Phase.GAME_END } == true || vm.hasSave
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Text("Riichi Tutor", color = Palette.Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("Japanese mahjong against three computer players, with a coach who explains every move.",
            color = Palette.InkDim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        Row(Modifier.padding(bottom = 16.dp)) {
            for (k in listOf(0, 13, 26, 27, 31, 32, 33)) TileView(k, 40.dp, labels = vm.labels)
        }
        if (inProgress) {
            Button(onClick = vm::resume, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(12.dp)) {
                Text("Continue game", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
        }
        val primaryNew = !inProgress
        val startNew = { if (vm.lessonDone) vm.newGame() else vm.screen = Screen.LESSON }
        if (primaryNew) {
            Button(onClick = startNew, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(12.dp)) {
                Text(if (vm.lessonDone) "New game" else "Start: learn the basics, then play", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        } else {
            OutlinedButton(onClick = startNew, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
                Text("New game", fontSize = 16.sp, color = Palette.Ink)
            }
        }
        Spacer(Modifier.height(10.dp))
        ProgressButton(vm)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { vm.screen = Screen.LESSON }, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(12.dp)) {
                Text("Lesson", fontSize = 15.sp, color = Palette.Ink)
            }
            OutlinedButton(onClick = vm::openGlossary, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(12.dp)) {
                Text("Words & yaku", fontSize = 15.sp, color = Palette.Ink)
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { vm.screen = Screen.FOCUS }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
            Text("Focus training: practise one hand (Rinshan, kan, any yaku)", fontSize = 15.sp, color = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { vm.screen = Screen.DRILL }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
            Text("Discard practice: just you and the wall", fontSize = 15.sp, color = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { vm.screen = Screen.QUIZ }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
            Text("Quick quiz: winning tile, yaku, best discard", fontSize = 15.sp, color = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = vm::openScoring, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
            Text("How scoring works (with calculator)", fontSize = 15.sp, color = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = vm::openCollection, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp)) {
            Text("My winning hands collection (${vm.winStore.items.size})", fontSize = 15.sp, color = Palette.Ink)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = { vm.screen = Screen.RECORDS }, modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open-records"), shape = RoundedCornerShape(12.dp)) {
            Text("📒 Record book: hands I saved to study (${vm.records.items.size})", fontSize = 15.sp, color = Palette.Ink)
        }
        HandOfTheHour(vm, 22.dp)
        SectionLabel("PLAYERS AT THE TABLE (NEXT NEW GAME)")
        Choice(listOf(2 to "2 (easiest)", 3 to "3", 4 to "4 (real game)"), vm.players, vm::setPlayersPref)
        Text("Start with just one opponent, then add more as you get comfortable. 2 and 3 players use the same rules on a smaller table.",
            color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        SectionLabel("OPPONENTS (NEXT NEW GAME)")
        Choice(listOf(Difficulty.EASY to "Easy", Difficulty.NORMAL to "Normal"), vm.difficulty, vm::setDifficultyPref)
        SectionLabel("GAME LENGTH (NEXT NEW GAME)")
        Choice(listOf(true to "East only (short)", false to "East + South"), vm.eastOnly, vm::setEastOnlyPref)
        SettingsBlock(vm)
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Palette.Gold, textColor: Color = Palette.OnGold, starred: Boolean = false) {
    Button(
        onClick = onClick,
        modifier = modifier.height(52.dp).then(if (starred) Modifier.border(3.dp, Palette.Good, RoundedCornerShape(12.dp)) else Modifier),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
    ) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

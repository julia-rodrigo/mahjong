package mahjong.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureRoboImage
import mahjong.engine.Action
import mahjong.engine.Phase
import mahjong.engine.Tiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertCountEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Plays a whole game through the real UI state and saves pictures of the main screens to build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test fun playThrough() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.setShowWorthPref(true); vm.setShowReadyPref(true); vm.setShuffleToolsPref(true); vm.setDoraNoticePref(true) }
        vm.aiDelay = 0
        vm.animations = false
        shot("00-splash")
        rule.runOnUiThread { vm.splashTip = null }
        shot("01-home")
        for ((i, name) in listOf("Sakura", "Midnight blue", "Sand").withIndex()) {
            rule.runOnUiThread { vm.setThemePref(THEMES.first { it.name == name }) }
            shot("45-theme-$i")
        }
        rule.runOnUiThread { vm.setThemePref(THEMES[0]) }
        rule.runOnUiThread { vm.screen = Screen.LESSON }
        shot("02-lesson")
        repeat(8) { rule.onNodeWithText("Next").performClick() }
        shot("02b-slide-not-sequence")
        repeat(5) { rule.onNodeWithText("Next").performClick() }
        shot("02c-slide-swap")
        rule.onNodeWithTag("swap").performClick()
        shot("02d-slide-swapped")
        rule.onNodeWithText("Next").performClick()
        shot("02e-slide-ready")
        repeat(12) { rule.onNodeWithText("Next").performClick() }
        shot("02f-slide-seats")
        repeat(3) { rule.onNodeWithText("Next").performClick() }
        shot("02g-slide-which-winds")
        rule.runOnUiThread { vm.openGlossary() }
        shot("03-glossary")
        rule.onNodeWithText("Yaku (scoring patterns)").performClick()
        shot("03b-yaku-list")
        rule.runOnUiThread { vm.openScoring() }
        shot("20-scoring")
        rule.runOnUiThread { vm.screen = Screen.DRILL }
        shot("41a-level-intro")
        rule.onNodeWithTag("start-level").performClick()
        shot("41-drill")
        rule.onAllNodesWithTag("drill-tile")[0].performClick()
        rule.onAllNodesWithTag("drill-tile")[0].performClick()
        shot("42-drill-feedback")
        rule.onNodeWithTag("players-2").performClick()
        shot("49-level-2-intro")
        rule.onNodeWithTag("players-3").performClick()
        rule.onNodeWithTag("start-level").performClick()
        var discards = 0
        var guard = 0
        while (discards < 2 && guard++ < 200) {
            rule.mainClock.advanceTimeBy(700)
            rule.waitForIdle()
            if (rule.onAllNodesWithText("Hint").fetchSemanticsNodes().isNotEmpty()) {
                val tiles = rule.onAllNodesWithTag("table-tile")
                tiles[0].performClick(); tiles[0].performClick()
                discards++
            }
            if (rule.onAllNodesWithText("New practice hand").fetchSemanticsNodes().isNotEmpty()) break
        }
        shot("48-table-practice")
        // play the practice hand to the end to reach the "What next?" card
        guard = 0
        while (rule.onAllNodesWithTag("add-player").fetchSemanticsNodes().isEmpty() && guard++ < 600) {
            rule.mainClock.advanceTimeBy(700)
            rule.waitForIdle()
            when {
                rule.onAllNodesWithText("Ron!").fetchSemanticsNodes().isNotEmpty() -> rule.onNodeWithText("Ron!").performClick()
                rule.onAllNodesWithText("Tsumo!").fetchSemanticsNodes().isNotEmpty() -> rule.onNodeWithText("Tsumo!").performClick()
                rule.onAllNodesWithText("Hint").fetchSemanticsNodes().isNotEmpty() -> {
                    val tiles = rule.onAllNodesWithTag("table-tile")
                    val n = tiles.fetchSemanticsNodes().size
                    tiles[n - 1].performClick(); tiles[n - 1].performClick()
                }
                rule.onAllNodesWithText("Cancel riichi").fetchSemanticsNodes().isEmpty() && rule.onAllNodesWithTag("table-tile").fetchSemanticsNodes().isNotEmpty() &&
                    rule.onAllNodesWithText("Waiting for the other players…").fetchSemanticsNodes().isEmpty() -> {
                    val tiles = rule.onAllNodesWithTag("table-tile")
                    val n = tiles.fetchSemanticsNodes().size
                    tiles[n - 1].performClick()
                }
            }
        }
        rule.onNodeWithTag("add-player").performScrollTo()
        shot("50-what-next")
        assertTrue("practice table reached our turn", discards > 0 || rule.onAllNodesWithText("New practice hand").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("players-1").performClick()
        rule.runOnUiThread { vm.screen = Screen.QUIZ }
        for ((chip, name) in listOf("Winning tile" to "32-quiz-wait", "Name the yaku" to "33-quiz-yaku", "Best discard" to "34-quiz-discard")) {
            rule.onNodeWithText(chip).performClick()
            shot(name)
            rule.onAllNodesWithTag("option")[0].performClick()
            shot(name + "-answered")
        }
        rule.runOnUiThread { vm.finishLesson(); vm.newGame() }
        var wh = 0
        while (vm.handNow == null && wh++ < 200) { Thread.sleep(5); rule.waitForIdle() }
        shot("24-start-panel")
        rule.onNodeWithTag("hand-worth").assertExists()
        println("WORTH ${vm.handNow?.value?.title} ${vm.handNow?.value?.points} ${vm.handNow?.value?.detail}")
        // reshuffle until we like the hand: the hand changes, the round stays
        val firstHand = vm.game!!.state.players[HUMAN].hand.toList()
        val hn = vm.game!!.state.handName
        rule.onNodeWithTag("reshuffle").performClick()
        rule.onNodeWithTag("reshuffle").performClick()
        assertTrue("reshuffled", vm.game!!.state.players[HUMAN].hand.toList() != firstHand)
        // ◀ goes back a deal, ▶ forward again
        val third = vm.game!!.state.players[HUMAN].hand.toList()
        rule.onNodeWithTag("deal-back").performClick()
        assertTrue("back a deal", vm.dealIndex == vm.dealCount - 2)
        shot("84-deal-back-forward")
        rule.onNodeWithTag("deal-forward").performClick()
        assertEquals(third, vm.game!!.state.players[HUMAN].hand.toList())
        assertEquals(hn, vm.game!!.state.handName)
        assertEquals(2, vm.reshuffles)
        assertEquals(3, vm.dealCount)
        assertEquals("each deal shows how far from ready it is", 3, vm.dealAway.size)
        rule.onNodeWithTag("deal-ready").assertExists()
        shot("60-reshuffled")
        // back to the first deal, then forward again
        rule.onNodeWithTag("deal-first").performScrollTo().performClick()
        assertEquals("first deal is back", firstHand, vm.game!!.state.players[HUMAN].hand.toList())
        rule.onNodeWithTag("deal-next").performScrollTo().performClick()
        assertEquals(1, vm.dealIndex)
        // shuffle toward a goal: kan wants pairs and triplets
        rule.runOnUiThread { vm.chooseTarget(mahjong.engine.Focus.KAN) }
        rule.onNodeWithTag("shuffle-goal").performScrollTo().performClick()
        rule.onNodeWithTag("reshuffle").performClick()
        val c = vm.game!!.state.players[HUMAN].counts()
        println("TOWARD KAN pairs+=${c.count { it >= 2 }} triplets+=${c.count { it >= 3 }}")
        assertTrue("a kan-friendly deal has pairs or triplets", c.count { it >= 2 } >= 2)
        shot("62-shuffle-toward-goal")
        rule.onNodeWithTag("shuffle-neutral").performScrollTo().performClick()
        rule.runOnUiThread { vm.chooseTarget(null) }
        // the game must wait at the start panel until we tap Start
        val evStart = vm.game!!.state.events.size
        repeat(30) { Thread.sleep(20); rule.waitForIdle() }
        val dealerIsBot = vm.game!!.state.dealer != HUMAN
        if (dealerIsBot) assertEquals("waits at the start panel", evStart, vm.game!!.state.events.size)
        rule.onNodeWithTag("choose-goal").performClick()
        shot("56-goal-picker")
        rule.onNodeWithTag("goal-${mahjong.engine.Focus.RINSHAN}").performScrollTo().performClick()
        assertEquals(mahjong.engine.Focus.RINSHAN, vm.target)
        rule.onNodeWithTag("start-hand").performClick()
        rule.runOnUiThread { vm.setDealTipsPref(false) }
        val taken = HashSet<String>()
        fun once(name: String) { if (taken.add(name)) shot(name) }
        var steps = 0
        var humanRiichi = false
        while (steps++ < 20000) {
            if (vm.game!!.state.players[HUMAN].riichi && vm.game!!.state.phase == Phase.DISCARD) humanRiichi = true
            if (vm.notice != null) {
                if (taken.add("notice")) shot("18-notice")
                rule.runOnUiThread { vm.dismissNotice() }
            }
            rule.waitForIdle()
            val g = vm.game!!
            val st = g.state
            if (st.phase == Phase.GAME_END) break
            if (st.phase == Phase.HAND_END) {
                once(if (st.result!!.isDraw) "08-draw" else "07-win")
                if (taken.add("peek")) {
                    rule.runOnUiThread { vm.peekTable = true }; shot("28-peek")
                    rule.runOnUiThread { vm.peekTable = false }
                }
                if (taken.add("replay")) {
                    if (st.result!!.wins.isNotEmpty()) assertTrue("replay ends with the win", vm.frames.last().text.any { it.contains(" won by ") })
                    rule.runOnUiThread { vm.screen = Screen.REPLAY }; shot("19-replay")
                    rule.onNodeWithText("▶").performClick(); rule.onNodeWithText("▶").performClick(); shot("19b-replay-step")
                    rule.runOnUiThread { vm.screen = Screen.GAME }
                }
                rule.runOnUiThread { vm.nextHand() }
                continue
            }
            val adv = vm.advice()
            if (adv == null) {
                if (vm.handNow != null && st.phase == Phase.DISCARD && st.turn != HUMAN && st.players[HUMAN].discards.size >= 2 && taken.add("waiting")) shot("35-hand-now")
                // a computer player is "thinking": let the clock run
                rule.mainClock.advanceTimeBy(100)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
                continue
            }
            // the deeper analysis is computed in the background
            var waits = 0
            while (vm.coach == null && waits++ < 200) { Thread.sleep(5); rule.waitForIdle() }
            val rec = adv.recommended!!
            if (st.phase == Phase.DISCARD && st.players[HUMAN].riichi && taken.add("riichi-waits-for-me")) {
                shot("29-riichi-tap")
                rule.runOnUiThread { vm.tutorTab = 6 }; shot("39-my-hand-ready"); rule.runOnUiThread { vm.tutorTab = 0 }
            }
            when {
                st.phase == Phase.RESPOND -> once("05-call")
                rec is Action.Riichi -> once("06-riichi")
                st.players[1].riichi || st.players[2].riichi || st.players[3].riichi -> once("09-defence")
                st.players[HUMAN].discards.size == 3 -> once("04-turn")
            }
            if (vm.target != null && st.phase == Phase.DISCARD && vm.coach?.target != null && taken.add("goal")) {
                assertTrue(vm.coach!!.target!!.text.isNotBlank())
                shot("57-goal-advice")
                rule.runOnUiThread { vm.chooseTarget(null) }
                continue
            }
            if (st.phase == Phase.DISCARD && st.players[HUMAN].discards.size == 3 && rec is Action.Discard && !st.players[HUMAN].riichi && taken.add("undo")) {
                // undo: act, then go back to this very decision
                val before = st.players[HUMAN].hand.toList()
                rule.runOnUiThread { vm.humanAct(rec) }
                rule.waitForIdle()
                // undo one move at a time until we are back at this decision
                var u = 0
                while (u++ < 60 && !(vm.game!!.state.phase == Phase.DISCARD && vm.game!!.state.turn == HUMAN && vm.game!!.state.players[HUMAN].hand.toList() == before)) {
                    rule.runOnUiThread { vm.undo() }
                    rule.waitForIdle()
                    if (u == 1 && taken.add("paused")) shot("59-paused-after-undo")
                }
                val now = vm.game!!.state
                assertEquals("undo restores the hand", before, now.players[HUMAN].hand.toList())
                assertTrue("undo returns to our decision", now.phase == Phase.DISCARD && now.turn == HUMAN)
                assertTrue("one undo goes straight back to our decision", u <= 2)
                continue
            }
            if (st.phase == Phase.DISCARD && st.players[HUMAN].discards.size == 4 && rec is Action.Discard && taken.add("tabs")) {
                // pick a target hand and select a tile to compare
                val plan = vm.coach?.plans?.firstOrNull()
                if (plan != null) {
                    rule.runOnUiThread { vm.chooseTarget(plan.family) }
                    var tw = 0
                    while (vm.coach?.target == null && tw++ < 300) { Thread.sleep(5); rule.waitForIdle() }
                    shot("36-target")
                }
                val other = g.legalActions(HUMAN).filterIsInstance<Action.Discard>().last().tile
                rule.runOnUiThread { vm.selectedTile = other; vm.tutorTab = 2 }
                shot("37-compare-all")
                rule.runOnUiThread { vm.selectedTile = -1; vm.chooseTarget(null) }
                rule.runOnUiThread { vm.tutorTab = 1 }; shot("12-plan")
                rule.runOnUiThread { vm.tutorTab = 2 }; shot("13-compare")
                rule.runOnUiThread { vm.setTutorCollapsedPref(true) }; shot("27-collapsed")
                rule.runOnUiThread { vm.setTutorCollapsedPref(false) }
                rule.onNodeWithTag("dora").performClick(); shot("58-dora-help")
                rule.onNodeWithText("Got it").performClick()
                rule.runOnUiThread { vm.tutorTab = 6 }; shot("38-my-hand")
                rule.onNodeWithTag("group-toggle").performClick(); shot("40-grouped-hand")
                assertTrue(vm.groupHand)
                rule.onNodeWithTag("group-toggle").performClick()
                rule.runOnUiThread { vm.tutorTab = 4 }; shot("21-read")
                rule.runOnUiThread { vm.tutorTab = 5 }; shot("22-tiles-left")
                rule.runOnUiThread { vm.tutorTab = 0 }
                rule.onNodeWithText("Scores").performClick(); shot("23-standings")
                rule.onNodeWithText("Close").performClick()
            }
            if (st.phase == Phase.DISCARD && vm.coach?.safety?.isNotEmpty() == true && taken.add("safety")) {
                rule.runOnUiThread { vm.tutorTab = 3 }; shot("14-safety")
                rule.runOnUiThread { vm.tutorTab = 0 }
            }
            if (st.players.any { it.melds.size >= 2 }) once("15-melds")
            if (rec is Action.Discard && taken.add("select")) {
                val other = g.legalActions(HUMAN).filterIsInstance<Action.Discard>().last { it.tile != rec.tile }
                rule.runOnUiThread { vm.tapTile(other.tile) }
                shot("04b-selected")
                rule.runOnUiThread { vm.selectedTile = -1 }
            }
            rule.runOnUiThread { vm.humanAct(rec) }
        }
        val g = vm.game!!
        assertEquals("steps=$steps turn=${g.state.turn} actors=${g.actors()} acts=${g.legalActions(HUMAN)} rec=${vm.advice()?.recommended} hand=${g.state.handName} wall=${g.state.wall.size}", Phase.GAME_END, g.state.phase)
        // undo works as many times as we like, back through earlier hands
        val serialAtEnd = g.state.handSerial
        var undos = 0
        var asks = 0
        while (vm.undoCount > 0 && undos < 3000) {
            rule.runOnUiThread { vm.undo() }; undos++
            if (vm.askUndoPrevious) {
                // undo stops at the deal of the hand and asks before going into the previous one
                val st0 = vm.game!!.state
                assertTrue("stopped at the deal", st0.players.all { it.discards.isEmpty() })
                assertTrue("can reshuffle at the deal", vm.canReshuffle)
                if (asks++ == 0) { rule.waitForIdle(); shot("61-undo-previous-hand") }
                rule.runOnUiThread { vm.answerUndoPrevious(true) }
            }
        }
        assertTrue("asked before leaving a hand", asks > 0)
        rule.waitForIdle()
        println("UNDO steps=$undos serial $serialAtEnd -> ${vm.game!!.state.handSerial}")
        assertTrue("undo goes back into earlier hands", vm.game!!.state.handSerial < serialAtEnd)
        assertTrue("many undos", undos > 20)
        // play to the end again
        rule.runOnUiThread { vm.resumePlay(); vm.setAuto(true) }
        var back = 0
        while (vm.game!!.state.phase != Phase.GAME_END && back++ < 20000) {
            rule.mainClock.advanceTimeBy(200)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(200, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (vm.game!!.state.phase == Phase.HAND_END) rule.runOnUiThread { vm.nextHand() }
            vm.notice?.let { rule.runOnUiThread { vm.dismissNotice() } }
            if (vm.startPanel) rule.runOnUiThread { vm.startPanel = false }
        }
        rule.runOnUiThread { vm.setAuto(false) }
        assertEquals(Phase.GAME_END, vm.game!!.state.phase)
        // after riichi the game waited for the player to discard (auto-discard is off by default)
        if (humanRiichi) assertTrue("game should wait for the player after riichi", taken.contains("riichi-waits-for-me"))
        // every win was saved
        val wins = vm.winStore.items.size
        assertTrue("wins saved: $wins", wins > 0)
        rule.runOnUiThread { vm.openCollection() }
        shot("26-collection")
        rule.onAllNodesWithText("Tap to see the yaku and how it was scored")[0].performClick()
        shot("26b-collection-open")
        rule.runOnUiThread { vm.screen = Screen.GAME }
        shot("10-gameover")
        assertTrue(taken.contains("04-turn"))
        assertTrue(taken.contains("12-plan") || taken.contains("tabs"))
        // focus training: Rinshan Kaihou
        rule.runOnUiThread { vm.screen = Screen.FOCUS }
        shot("51-focus-picker")
        rule.runOnUiThread { vm.startFocus(mahjong.engine.Focus.RINSHAN); vm.startPanel = false; vm.setShowAllPref(true) }
        shot("54-study-mode")
        rule.runOnUiThread { vm.setShowAllPref(false) }
        var fsteps = 0
        var sawKan = false
        var rinshanWin = false
        val kanTile = mahjong.engine.Focus.kanTile(mahjong.engine.Focus.RINSHAN)!!
        while (fsteps++ < 3000) {
            rule.waitForIdle()
            val fg = vm.game!!
            val fst = fg.state
            if (fst.phase == Phase.HAND_END) {
                rinshanWin = fst.result!!.wins.any { w -> w.winner == HUMAN && w.score.yaku.any { it.yaku == mahjong.engine.Yaku.RINSHAN } }
                shot("55-focus-end")
                break
            }
            if (HUMAN !in fg.actors()) { rule.mainClock.advanceTimeBy(100); org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS); continue }
            val acts = fg.legalActions(HUMAN)
            val a = when {
                Action.Tsumo in acts -> { if (fst.afterKan) shot("53-focus-tsumo"); Action.Tsumo }
                acts.any { it is Action.ClosedKan } -> { if (!sawKan) shot("52-focus-press-kan"); sawKan = true; acts.first { it is Action.ClosedKan } }
                Action.Ron in acts -> Action.Ron
                Action.Pass in acts -> Action.Pass
                else -> acts.filterIsInstance<Action.Discard>().map { it.tile }.let { tiles ->
                    val best = mahjong.engine.Analysis.discardOptions(fg, HUMAN).map { it.tile }.firstOrNull { it != kanTile && it in tiles } ?: tiles.first()
                    Action.Discard(best)
                }
            }
            rule.runOnUiThread { vm.humanAct(a) }
        }
        println("FOCUS sawKan=$sawKan rinshanWin=$rinshanWin")
        rule.runOnUiThread { vm.stopFocus() }

        // a 2-player practice table
        rule.runOnUiThread { vm.setPlayersPref(2); vm.newGame() }
        rule.runOnUiThread { vm.startPanel = false }
        shot("43-two-players")
        rule.runOnUiThread { vm.setThemePref(THEMES.first { it.name == "Matcha cream" }) }
        shot("46-game-light-theme")
        rule.runOnUiThread { vm.setThemePref(THEMES.first { it.name == "Lavender" }) }
        shot("47-game-lavender")
        rule.runOnUiThread { vm.setThemePref(THEMES[0]) }
        rule.runOnUiThread { vm.setPlayersPref(4) }
        // traditional tile faces
        rule.runOnUiThread { vm.setLabelsPref(false); vm.newGame() }
        shot("11-traditional")
        rule.runOnUiThread { vm.setLabelsPref(true) }
    }

    @Test fun undoSurvivesRestart() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame() }
        // make a few moves of our own
        var moves = 0
        var guard = 0
        while (moves < 3 && guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val g = vm.game!!
            if (g.state.phase == Phase.HAND_END) { rule.runOnUiThread { vm.nextHand() }; continue }
            if (HUMAN in g.actors()) {
                val acts = g.legalActions(HUMAN)
                val a = acts.firstOrNull { it == Action.Pass } ?: acts.filterIsInstance<Action.Discard>().firstOrNull() ?: acts.first()
                rule.runOnUiThread { vm.humanAct(a) }
                moves++
            }
        }
        rule.runOnUiThread { vm.saveNow(sync = true) }
        // (the view model factory may hand us an earlier test's Application, so use the view model's own)
        val app = vm.getApplication<android.app.Application>()
        // wait for the background writes to finish
        val undoBin = java.io.File(app.filesDir, "undo.bin")
        var last = -1L
        var stable = 0
        var waited = 0
        while (stable < 5 && waited++ < 300) { Thread.sleep(100); val l = undoBin.length(); if (l == last && l > 0) stable++ else { stable = 0; last = l } }
        rule.waitForIdle()
        val before = vm.undoCount
        assertTrue("each of our moves was recorded: $before", before >= 3)
        val dir = app.filesDir
        println("RESTART undo.bin=${java.io.File(dir, "undo.bin").length()} save=${java.io.File(dir, "save.json").length()}")
        val saveF = java.io.File(app.filesDir, "save.json")
        var sw = 0
        while (saveF.length() == 0L && sw++ < 300) Thread.sleep(100)
        // a brand new view model, as after Android closed the app
        lateinit var fresh: GameViewModel
        rule.runOnUiThread { fresh = GameViewModel(app); fresh.splashTip = null; fresh.resume() }
        rule.waitForIdle()
        println("RESTART2 freshGame=${fresh.game != null} undo=${fresh.undoCount} file=${undoBin.length()} save=${java.io.File(app.filesDir, "save.json").length()}")
        assertTrue("undo history is back after a restart: ${fresh.undoCount} of $before", fresh.undoCount >= before - 2)
        rule.runOnUiThread { fresh.undo() }
        rule.waitForIdle()
        assertTrue("undo lands on one of our decisions", HUMAN in fresh.game!!.actors())
    }

    @Test fun newBonusTileNotice() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.setShowWorthPref(true); vm.setShowReadyPref(true); vm.setShuffleToolsPref(true); vm.setDoraNoticePref(true) }
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame(); vm.startPanel = false }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        // give ourselves four of a kind and declare a concealed kan
        rule.runOnUiThread {
            val pl = vm.game!!.state.players[HUMAN]
            val tiles = Tiles.parse("1111m234p567s789s5z")
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last()
            vm.humanAct(Action.ClosedKan(0))
        }
        rule.waitForIdle()
        val n = vm.notice
        println("DORA NOTICE ${n?.title}")
        assertTrue("a notice for the new bonus tile", n != null && n.title.contains("bonus tile"))
        assertEquals(2, vm.game!!.state.doraRevealed)
        shot("63-new-bonus-tile")
    }

    @Test fun startPanelTight() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.setShowWorthPref(true); vm.setShowReadyPref(true); vm.setShuffleToolsPref(true); vm.setDoraNoticePref(true) }
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(true); vm.setStartWaitsPref(true); vm.setTutorCollapsedPref(true); vm.setGroupHandPref(true); vm.newGame() }
        var wh = 0
        while (vm.handNow == null && wh++ < 200) { Thread.sleep(5); rule.waitForIdle() }
        shot("64-start-tight")
        rule.onNodeWithTag("reshuffle").performClick()
        rule.onNodeWithTag("reshuffle").performClick()
        shot("65-start-tight-reshuffled")
        // Rinshan Kaihou as the goal, shuffling toward it
        rule.runOnUiThread { vm.chooseTarget(mahjong.engine.Focus.RINSHAN); vm.setShuffleTowardGoalPref(true) }
        repeat(4) { rule.onNodeWithTag("reshuffle").performClick() }
        shot("66-rinshan-tight")
        rule.runOnUiThread { vm.setTutorCollapsedPref(false) }
        repeat(2) { rule.onNodeWithTag("reshuffle").performClick() }
        shot("67-rinshan-full")
        // focus practice for rinshan kaihou
        rule.runOnUiThread { vm.startFocus(mahjong.engine.Focus.RINSHAN); vm.startPanel = true }
        rule.waitForIdle()
        repeat(2) { rule.onNodeWithTag("reshuffle").performClick() }
        shot("68-rinshan-focus")
        rule.runOnUiThread { vm.setTutorCollapsedPref(true) }
        shot("69-rinshan-focus-tight")
        rule.runOnUiThread { vm.stopFocus(); vm.chooseTarget(null); vm.setShuffleTowardGoalPref(false); vm.setTutorCollapsedPref(false); vm.setGroupHandPref(false) }
    }

    @Test fun guidedTutor() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.setShowWorthPref(true); vm.setShowReadyPref(true); vm.setShuffleToolsPref(true); vm.setDoraNoticePref(true) }
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.setGuidedPref(true); vm.setGuideSpeaksPref(false); vm.newGame(); vm.startPanel = false }
        fun waitForPick(): Boolean {
            var guard = 0
            while (guard++ < 3000) {
                rule.waitForIdle()
                org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS)
                Thread.sleep(5)
                val st = vm.game!!.state
                if (st.phase == Phase.DISCARD && st.turn == HUMAN && vm.guideSay?.kind == GuideSay.Kind.PICK) return true
                if (st.phase == Phase.HAND_END) { rule.runOnUiThread { vm.nextHand(); vm.startPanel = false } }
                else if (HUMAN in vm.game!!.actors() && st.phase == Phase.RESPOND && vm.guideSay != null) rule.runOnUiThread { vm.humanAct(Action.Pass) }
            }
            return false
        }
        assertTrue("the guide speaks on our turn", waitForPick())
        assertEquals("the guide selected its tile", vm.guidePick, vm.selectedTile)
        println("GUIDE PICK ${vm.guideSay?.text} | ${vm.guideSay?.look}")
        rule.onNodeWithTag("guide-bubble").assertExists()
        shot("70-guide-pick")
        // choose something else: the guide compares
        val other = vm.game!!.state.players[HUMAN].hand.first { it != vm.guidePick }
        rule.runOnUiThread { vm.tapTile(other) }
        assertEquals(GuideSay.Kind.COMPARE, vm.guideSay?.kind)
        rule.waitForIdle()
        rule.onNodeWithTag("discard-worth").assertExists()
        // 🔮 every discard and its points; tapping a row selects that tile
        rule.onNodeWithTag("what-if").performClick()
        shot("79-what-if")
        val alt = vm.coach!!.worths.keys.first { it != other }
        rule.onNodeWithTag("what-if-$alt").performScrollTo().performClick()
        assertEquals(alt, vm.selectedTile)
        rule.runOnUiThread { vm.tapTile(other) }
        rule.waitForIdle()
        assertTrue("points per discard", vm.coach!!.worths.isNotEmpty())
        println("WORTHS " + vm.coach!!.worths.values.joinToString { "${mahjong.engine.Tiles.name(it.tile)}=${it.text}" })
        for (w in vm.coach!!.worths.values) w.recipe?.let { assertEquals("recipe adds up for ${w.tile}", w.points, it.total) }
        vm.handNow?.value?.let { hv -> hv.recipe?.let { assertEquals("hand recipe adds up", hv.points, it.total) } }
        // 🧮 shows how the points are formed
        rule.onAllNodesWithTag("points-recipe")[0].performClick()
        rule.waitForIdle()
        shot("73-points-recipe")
        rule.onNodeWithTag("recipe-close").performClick()
        println("GUIDE COMPARE ${vm.guideSay?.text}")
        shot("71-guide-compare")
        // tap it again: discarded, the bubble goes away
        val before = vm.game!!.state.players[HUMAN].discards.size
        rule.runOnUiThread { vm.tapTile(other) }
        assertEquals(before + 1, vm.game!!.state.players[HUMAN].discards.size)
        // with a goal, the guide follows it
        rule.runOnUiThread { vm.chooseTarget(mahjong.engine.Yaku.TANYAO.english) }
        assertTrue("the guide speaks again", waitForPick())
        println("GUIDE GOAL ${vm.guideSay?.text}")
        shot("72-guide-goal")
        rule.runOnUiThread { vm.chooseTarget(null); vm.setGuidedPref(false) }
    }

    @Test fun extrasOffIsClassic() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setAllExtras(false); vm.setDealTipsPref(true); vm.setStartWaitsPref(true); vm.newGame() }
        var wh = 0
        while (vm.handNow == null && wh++ < 200) { Thread.sleep(5); rule.waitForIdle() }
        rule.waitForIdle()
        assertFalse(vm.allExtras)
        assertTrue("the plain reshuffle is always there", vm.canReshuffle)
        rule.onAllNodesWithTag("reshuffle").assertCountEquals(1)
        rule.onAllNodesWithTag("shuffle-goal").assertCountEquals(0)
        rule.onAllNodesWithTag("hand-worth").assertCountEquals(0)
        shot("74-classic-start")
        rule.runOnUiThread { vm.startPanel = false }
        shot("75-classic-game")
        // one switch turns everything on
        rule.runOnUiThread { vm.setAllExtras(true); vm.setGuideSpeaksPref(false) }
        assertTrue(vm.allExtras && vm.showWorth && vm.showReady && vm.shuffleTools && vm.doraNotice && vm.guided)
        rule.runOnUiThread { vm.setAllExtras(false) }
    }

    @Test fun uraDoraReveal() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame(); vm.startPanel = false }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            val st = vm.game!!.state
            val pl = st.players[HUMAN]
            val tiles = Tiles.parse("234m567m345p678s5z5z")
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last(); pl.riichi = true; st.callsMade = true  // not the first draw (that would be a yakuman)
            st.uraIndicators[0] = Tiles.parse("3m")[0]   // ura indicator 3-man: 4-man is ura-dora, and we hold one
            vm.animations = true
            vm.humanAct(Action.Tsumo)
        }
        assertEquals(Phase.HAND_END, vm.game!!.state.phase)
        val r = vm.game!!.state.result!!
        println("URA ${r.uraIndicators} score=${r.wins.firstOrNull()?.score}")
        assertTrue("ura-dora counted", r.wins[0].score.uraDora >= 1)
        // the hand ending plays out before the results: "Tsumo!" with the tile
        var e = 0
        while (rule.onAllNodesWithTag("end-stage").fetchSemanticsNodes().isEmpty() && e++ < 100) rule.mainClock.advanceTimeBy(50)
        repeat(12) { rule.mainClock.advanceTimeBy(50) }
        rule.onNodeWithTag("end-stage").assertExists()
        rule.onRoot().captureRoboImage("build/shots/83-tsumo-stage.png")
        // watch the reveal frame by frame
        var t = 0
        while (rule.onAllNodesWithTag("dora-reveal").fetchSemanticsNodes().isEmpty() && t++ < 200) rule.mainClock.advanceTimeBy(50)
        println("URA reveal visible after ${t * 50} ms")
        java.io.File("build/shots/ura-frames").mkdirs()
        for (f in 0 until 12) {
            rule.onNodeWithTag("dora-reveal").captureRoboImage("build/shots/ura-frames/f$f.png")
            rule.mainClock.advanceTimeBy(250)
        }
        repeat(40) { rule.mainClock.advanceTimeBy(100) }
        // your win shows the hand types you made, "unlocked"
        assertTrue("unlocks after a win", vm.unlocks.isNotEmpty())
        rule.onNodeWithTag("unlock").assertExists()
        rule.onRoot().captureRoboImage("build/shots/93-unlocked.png")
        // bring the scores into view (the count waits while the card covers them)
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("score-0", useUnmergedTree = true).performScrollTo()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { vm.unlocks = emptyList() }
        // once the card is closed, the scores count from the old totals to the new ones
        for (f in 0 until 8) {
            rule.onRoot().captureRoboImage("build/shots/ura-frames/score$f.png")
            rule.mainClock.advanceTimeBy(300)
        }
        repeat(15) { rule.mainClock.advanceTimeBy(100) }
        rule.onRoot().captureRoboImage("build/shots/77-ura-revealed.png")
        // the scores have finished counting up to the new totals
        val me = vm.game!!.state.players[0].score
        rule.onNodeWithTag("score-0", useUnmergedTree = true).assertExists()
        assertTrue("score counted to $me", rule.onAllNodesWithText(fmt(me), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("old score shown", rule.onAllNodesWithText("was ${fmt(r.scoresBefore[0])}", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        rule.mainClock.autoAdvance = true
        // untick a yaku: the hand is re-scored without it
        fun tick(tag: String) = rule.onNodeWithTag(tag).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        fun showWhatIf() = rule.onNode(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasTestTag("yaku-what-if")), useUnmergedTree = true)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("yaku-what-if"))
        tick("yaku-check-RIICHI")
        rule.waitForIdle()
        rule.onNodeWithTag("yaku-what-if", useUnmergedTree = true).assertExists()
        showWhatIf()
        shot("99-without-riichi")
        // take away every yaku: no win at all
        for (y in r.wins[0].score.yaku) if (y.yaku != mahjong.engine.Yaku.RIICHI) tick("yaku-check-${y.yaku.name}")
        rule.waitForIdle()
        rule.onNodeWithText("No yaku left", substring = true, useUnmergedTree = true).assertExists()
        showWhatIf()
        shot("99b-no-yaku-left")
        rule.runOnUiThread { vm.animations = false }
        // the win counts once in "My progress", even if the screen updates again
        val won = vm.progress.handsWon
        assertTrue("win recorded", won >= 1)
        rule.runOnUiThread { vm.peekTable = !vm.peekTable; vm.peekTable = !vm.peekTable }
        rule.waitForIdle()
        assertEquals(won, vm.progress.handsWon)
        assertTrue(vm.progress.streak() >= 1)
        assertTrue(vm.progress.data.riichiWins >= 1)
    }

    @Test fun handReviewAndRecordBook() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame(); vm.startPanel = false }
        var guard = 0
        // play the hand out: discard the drawn tile (or the tutor's pick), pass on calls
        while (guard++ < 3000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val g = vm.game!!
            val st = g.state
            if (st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) break
            if (vm.notice != null) rule.runOnUiThread { vm.dismissNotice() }
            if (HUMAN in g.actors()) rule.runOnUiThread {
                val acts = g.legalActions(HUMAN)
                val a = acts.firstOrNull { it is Action.Tsumo || it is Action.Ron }
                    ?: if (st.phase == Phase.DISCARD) (vm.advice()?.recommended?.takeIf { it is Action.Discard } ?: acts.first { it is Action.Discard }) else Action.Pass
                vm.humanAct(a)
            }
        }
        assertTrue("hand ended", vm.game!!.state.phase == Phase.HAND_END || vm.game!!.state.phase == Phase.GAME_END)
        rule.runOnUiThread { vm.notice = null }
        val rec = vm.handReview()!!
        println("REVIEW ${rec.title} | ${rec.verdict} | mine=${rec.myDiscards.size} | " + rec.players.joinToString { "${it.name}: ${it.outcome}, ${it.plan}, waits=${it.waits.map { w -> Tiles.name(w.tile) + "x" + w.left }}" })
        assertEquals(4, rec.players.size)
        assertTrue("my discards reviewed", rec.myDiscards.isNotEmpty())
        assertEquals(rec.players.first { it.name == "You" }.discards.size, rec.myDiscards.size)
        rule.runOnUiThread { vm.openReview(rec) }
        rule.waitForIdle()
        shot("90-review")
        rule.onNodeWithTag("my-discards").performScrollTo()
        shot("91-review-discards")
        rule.onNodeWithTag("save-record").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.records.items.any { it.id == rec.id })
        rule.runOnUiThread { vm.records.setNote(rec, "Kept a pair too long; the tutor broke it earlier.", vm.viewModelScopePublic); vm.screen = Screen.RECORDS }
        rule.waitForIdle()
        rule.onAllNodesWithTag("record-row")[0].assertExists()
        shot("92-record-book")
        // reopen from the record book
        rule.onAllNodesWithTag("record-row")[0].performClick()
        rule.onNodeWithTag("verdict").assertExists()
        rule.runOnUiThread { vm.records.remove(rec, vm.viewModelScopePublic); vm.screen = Screen.HOME }
    }

    @Test fun topBarOrderAndHints() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread {
            vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false
            vm.resetBar()
            // hints chip first, Auto hidden
            repeat(3) { vm.moveBarItem("level", -1) }
            vm.setBarShown("auto", false)
            vm.newGame(); vm.startPanel = false
        }
        assertEquals("level", vm.barOrder.first())
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        rule.onNodeWithTag("level-chip").assertExists()
        rule.onAllNodesWithText("Auto ▶").assertCountEquals(0)
        shot("94-top-bar")
        // tap an opponent's hidden tiles: their hand turns face up, with a card to read it
        rule.onNodeWithTag("peek-1").performClick()
        rule.waitForIdle()
        assertEquals(1, vm.peekSeat)
        rule.onNodeWithTag("peek-card").assertExists()
        rule.onNodeWithText("Aki (right)'s hand", substring = true, useUnmergedTree = true).assertExists()
        shot("101-peek-opponent")
        rule.onNodeWithTag("peek-card").performClick()
        rule.waitForIdle()
        assertEquals(-1, vm.peekSeat)
        rule.onNodeWithTag("peek-card").assertDoesNotExist()
        // one tap per level: full → hints → off
        val before = vm.tutorLevel
        rule.onNodeWithTag("level-chip").performClick()
        assertTrue(vm.tutorLevel != before)
        // "You pick first": nothing is shown until you select a tile, then the tutor's pick appears next to yours
        rule.runOnUiThread { vm.setTutorPref(TutorLevel.FIRST); vm.selectedTile = -1 }
        rule.waitForIdle()
        assertTrue("tutor waits for your pick", !vm.tutorShows(vm.game!!))
        rule.onNodeWithText("Which tile would you throw?", substring = true).assertExists()
        shot("97-you-first-before")
        rule.runOnUiThread {
            val adv = vm.advice()!!.recommended
            val pick = when (adv) { is Action.Discard -> adv.tile; is Action.Riichi -> adv.tile; else -> -1 }
            val other = vm.game!!.legalActions(HUMAN).filterIsInstance<Action.Discard>().map { it.tile }.firstOrNull { it != pick } ?: pick
            vm.tapTile(other)
        }
        rule.waitForIdle()
        assertTrue("tutor answers once you pick", vm.tutorShows(vm.game!!))
        assertTrue(vm.selectedTile >= 0)
        shot("98-you-first-after")
        rule.runOnUiThread { vm.setTutorPref(TutorLevel.OFF) }
        rule.waitForIdle()
        rule.onAllNodesWithText("💡 Hint").assertCountEquals(0)
        // a notice clears as soon as you put your tile down
        rule.runOnUiThread {
            vm.setTutorPref(TutorLevel.FULL)
            vm.notice = Banner(999, 1, "Aki declared riichi", "test", "", emptyList(), Palette.Warn)
            val t = vm.game!!.legalActions(HUMAN).first { it is Action.Discard }
            vm.humanAct(t)
        }
        assertEquals(null, vm.notice)
        // settings: the list to reorder and hide
        rule.runOnUiThread { vm.screen = Screen.HOME }
        rule.waitForIdle()
        rule.onNodeWithTag("bar-level").performScrollTo()
        shot("95-top-bar-settings")
        rule.runOnUiThread { vm.resetBar() }
    }

    @Test fun kanExplainsWorthAndDiscardStartsHand() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread {
            vm.splashTip = null; vm.setDealTipsPref(true); vm.setStartWaitsPref(true); vm.aiDelay = 0; vm.animations = false
            vm.setShowWorthPref(true); vm.setTutorPref(TutorLevel.FULL)
            vm.newGame()
        }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (vm.startPanel && st.turn != HUMAN) rule.runOnUiThread { vm.startPanel = false }
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        // the hand from the question: four 6-pins, a kan on the first turn
        rule.runOnUiThread {
            val pl = vm.game!!.state.players[HUMAN]
            val tiles = Tiles.parse("666p89m46p2m8p4s7s4p") + listOf(Tiles.WEST, Tiles.NORTH)
            pl.hand.clear(); pl.hand.addAll(tiles.sorted()); pl.drawn = pl.hand.last()
            vm.startPanel = true
            vm.refreshForTest()
        }
        var w = 0
        while (vm.handNow?.value == null && w++ < 300) { Thread.sleep(5); rule.waitForIdle() }
        val sixPin = Tiles.parse("6p")[0]
        rule.runOnUiThread { vm.humanAct(Action.ClosedKan(sixPin)) }
        assertFalse("acting starts the hand", vm.startPanel)
        w = 0
        while (vm.worthNote == null && w++ < 400) { Thread.sleep(5); rule.waitForIdle() }
        println("WORTH NOTE ${vm.worthNote} | ${vm.handNow?.value?.title} ${vm.handNow?.value?.points}")
        rule.waitForIdle()
        shot("96-kan-worth-note")
        // the 💰 line shows the base value; a tap opens the full potential
        rule.runOnUiThread { vm.notice = null }
        val hw = vm.handNow!!.value!!
        println("BASE ${hw.points} ${hw.detail} | FULL ${hw.full} ${hw.fullDetail} | ${hw.extras}")
        hw.full?.let { f -> assertTrue("full is more than base", f > (hw.points ?: 0)) }
        rule.onNodeWithTag("worth-full", useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("hand-worth").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("worth-full", useUnmergedTree = true).assertExists()
        shot("100-full-potential")
        rule.onNodeWithTag("hand-worth").performClick()
        rule.waitForIdle()
        // and a discard right after works with no Start press
        rule.runOnUiThread { vm.game!!.legalActions(HUMAN).firstOrNull { it is Action.Discard }?.let { vm.humanAct(it) } }
        assertFalse(vm.startPanel)
    }

    @Test fun progressScreen() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread {
            vm.splashTip = null
            vm.progress.update(vm.viewModelScopePublic) {
                val today = java.time.LocalDate.now()
                for (i in 1..4) days[today.minusDays(i.toLong()).toString()] = DayStat(hands = 3 + i, won = i % 3, points = 3900 * (i % 3), seconds = 900)
                days[today.toString()] = DayStat(hands = 5, won = 2, points = 9600, seconds = 720, games = 1)
                quiz["wait"] = 6; drills = 1; quiz["discard"] = 2
            }
            vm.screen = Screen.HOME
        }
        rule.waitForIdle()
        rule.onNodeWithTag("open-progress").assertExists()
        shot("86-home-progress")
        rule.onNodeWithTag("open-progress").performClick()
        rule.waitForIdle()
        assertEquals(5, vm.progress.streak())
        shot("87-progress")
        rule.onNodeWithTag("step-2").performScrollTo()
        shot("88-roadmap")
        rule.onNodeWithTag("step-6").performScrollTo().performClick()
        rule.onNodeWithTag("step-go-6").performScrollTo()
        shot("89-roadmap-reading")
        rule.runOnUiThread { vm.screen = Screen.HOME }
    }

    /** The hand from a player's screenshot: 111m 345m 33m + pon 222m + chi 678p. Complete shape, no yaku. */
    @Test fun completeButNoYaku() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame(); vm.startPanel = false }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        rule.runOnUiThread {
            val st = vm.game!!.state
            val pl = st.players[HUMAN]
            val tiles = Tiles.parse("1113453m3m")
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last()
            pl.melds.clear()
            pl.melds.add(mahjong.engine.Meld(mahjong.engine.MeldType.PON, Tiles.parse("222m"), Tiles.parse("2m")[0], 1))
            pl.melds.add(mahjong.engine.Meld(mahjong.engine.MeldType.CHI, Tiles.parse("678p"), Tiles.parse("8p")[0], 3))
            st.callsMade = true
            vm.dismissNotice()
            vm.refreshForTest()
        }
        rule.waitForIdle()
        val acts = vm.game!!.legalActions(HUMAN)
        assertFalse("no Tsumo: the hand has no yaku", Action.Tsumo in acts)
        println("NOYAKU ${vm.notice?.title}: ${vm.notice?.body}")
        assertEquals("Complete shape, but no yaku", vm.notice?.title)
        shot("78-no-yaku")
    }

    @Test fun otherWaysToGroup() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.newGame(); vm.startPanel = false }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        rule.runOnUiThread {
            val pl = vm.game!!.state.players[HUMAN]
            // the hand from the question: 333m 345p 567p 678s + 1m, plus a drawn 9-sou
            val tiles = Tiles.parse("1333m345567p678s9s")
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last()
            pl.melds.clear()
            vm.setGroupHandPref(true)
            vm.dismissNotice()
            vm.refreshForTest()
        }
        rule.waitForIdle()
        rule.onNodeWithTag("way-label").assertExists()
        shot("81-grouping-1")
        rule.onNodeWithTag("next-way").performClick()
        rule.waitForIdle()
        shot("82-grouping-2")
        // five pairs: offer Seven Pairs, shown with every pair finished
        rule.runOnUiThread {
            val pl = vm.game!!.state.players[HUMAN]
            val tiles = Tiles.parse("1155m3399p226s47z8s")
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last()
            vm.setGroupHandPref(false)
            vm.refreshForTest()
        }
        rule.waitForIdle()
        rule.onNodeWithTag("aim-seven-pairs").performClick()
        rule.waitForIdle()
        assertEquals(mahjong.engine.Yaku.CHIITOITSU.english, vm.target)
        val label = rule.onNodeWithTag("way-label").fetchSemanticsNode().config.toString()
        println("SEVEN $label")
        assertTrue("grouped as Seven Pairs", label.contains("Seven Pairs"))
        shot("85-seven-pairs")
        // like with like: triplets together, runs together, every pair together, then almost-runs and loose tiles
        rule.runOnUiThread {
            vm.chooseTarget(null)
            val pl = vm.game!!.state.players[HUMAN]
            val tiles = Tiles.parse("555m234p77p99s46s1z2z3s")   // triplet, run, 2 pairs, almost, loose, + drawn
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = tiles.last()
            vm.setGroupHandPref(true)
            vm.refreshForTest()
        }
        rule.waitForIdle()
        for (k in listOf("triplet", "run", "pair", "loose")) rule.onNodeWithTag("group-$k").assertExists()
        rule.onNodeWithText("2 pairs", useUnmergedTree = true).assertExists()
        shot("102-grouped-by-kind")
        rule.runOnUiThread { vm.setGroupHandPref(false) }
    }

    @Test fun furitenLabelAndSmallHint() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.aiDelay = 0; vm.animations = false; vm.tutorLevel = TutorLevel.HINTS; vm.newGame(); vm.startPanel = false }
        var guard = 0
        while (guard++ < 2000) {
            rule.waitForIdle()
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val st = vm.game!!.state
            if (st.phase == Phase.DISCARD && st.turn == HUMAN) break
            if (HUMAN in vm.game!!.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        rule.runOnUiThread {
            val pl = vm.game!!.state.players[HUMAN]
            // waiting on 1-pin or 4-pin, with 1-pin in our own discards
            val tiles = Tiles.parse("678m789p66s23p2p") + listOf(Tiles.NORTH, Tiles.NORTH, Tiles.NORTH)
            pl.hand.clear(); pl.hand.addAll(tiles); pl.drawn = Tiles.parse("2p")[0]
            pl.melds.clear()
            pl.discards.add(0, mahjong.engine.DiscardInfo(Tiles.parse("1p")[0], false, false))
            vm.dismissNotice()
            vm.refreshForTest()
        }
        rule.waitForIdle()
        rule.onNodeWithText("FURITEN", substring = true).assertExists()
        rule.onNodeWithTag("hint").assertExists()
        shot("80-furiten-small-hint")
        rule.runOnUiThread { vm.tutorLevel = TutorLevel.FULL }
    }

    @Test fun widget() {
        val ctx = rule.activity
        val parent = android.widget.FrameLayout(ctx)
        val view = HandWidget.views(ctx).apply(ctx, parent)
        val d = ctx.resources.displayMetrics.density
        val w = (380 * d).toInt(); val h = (200 * d).toInt()
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(bmp).also { it.drawColor(0xFF444444.toInt()); view.draw(it) }
        java.io.File("build/shots").mkdirs()
        java.io.FileOutputStream("build/shots/25-widget.png").use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun animationFrames() {
        val vm = ViewModelProvider(rule.activity)[GameViewModel::class.java]
        rule.runOnUiThread { vm.splashTip = null; vm.setDealTipsPref(false); vm.startPanel = false }
        vm.aiDelay = 850
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { vm.finishLesson(); vm.newGame() }
        rule.mainClock.advanceTimeBy(500)
        // play until it is our turn to discard, then discard and catch the tile in flight
        var steps = 0
        while (steps++ < 400) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            val g = vm.game!!
            if (g.state.phase == Phase.DISCARD && g.state.turn == HUMAN && vm.advice() != null) break
            if (g.state.phase == Phase.RESPOND && HUMAN in g.actors()) rule.runOnUiThread { vm.humanAct(Action.Pass) }
        }
        val g = vm.game!!
        val tile = g.legalActions(HUMAN).filterIsInstance<Action.Discard>().first().tile
        var w = 0
        while (vm.animator == null && w++ < 50) { rule.mainClock.advanceTimeBy(16); rule.waitForIdle() }
        val anim = checkNotNull(vm.animator) { "screen=${vm.screen} phase=${g.state.phase}" }
        // let the animations catch up with the game first
        w = 0
        while (anim.shown < g.state.events.size && w++ < 200) rule.mainClock.advanceTimeBy(16)
        val before = anim.flightsPlayed
        rule.runOnUiThread { vm.humanAct(Action.Discard(tile)) }
        // step the clock until the discarded tile is caught in the air
        var t = 0
        while (anim.flight == null && t++ < 50) rule.mainClock.advanceTimeBy(16)
        rule.mainClock.advanceTimeBy(120)
        org.junit.Assert.assertNotNull("discard should be flying", anim.flight)
        rule.onRoot().captureRoboImage("build/shots/16-discard-flight.png")
        // then the next player's draw from the wall
        t = 0
        while (!(anim.flight?.faceDown == true) && t++ < 300) {
            rule.mainClock.advanceTimeBy(16)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(16, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        rule.mainClock.advanceTimeBy(110)
        org.junit.Assert.assertTrue("draw should be flying: shown=${anim.shown} played=${anim.flightsPlayed} flight=${anim.flight?.kind} events=${vm.game!!.state.events.takeLast(6)} phase=${vm.game!!.state.phase} actors=${vm.game!!.actors()}", anim.flight?.faceDown == true)
        rule.onRoot().captureRoboImage("build/shots/17-draw-flight.png")
        assertTrue(anim.flightsPlayed >= before + 2)
        // let auto-play run until an opponent's riichi or call raises a notification
        rule.runOnUiThread { vm.setNoticeModePref(NoticeMode.TAP); vm.setAuto(true) }
        var n = 0
        while (vm.notice == null && n++ < 3000) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (vm.game!!.state.phase == Phase.HAND_END) rule.runOnUiThread { vm.nextHand() }
            if (vm.game!!.state.phase == Phase.GAME_END) break
        }
        org.junit.Assert.assertNotNull("a riichi or call should raise a notification", vm.notice)
        rule.mainClock.advanceTimeBy(50)
        rule.onRoot().captureRoboImage("build/shots/18b-notice-paused.png")
        // the game must not move on while the notice is showing
        val frozen = vm.game!!.state.events.size
        repeat(40) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        assertEquals("game paused while notice shows", frozen, vm.game!!.state.events.size)
        rule.onNodeWithText("Continue ▶").performClick()
        repeat(60) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        assertTrue("game resumes after Continue", vm.game!!.state.events.size > frozen || vm.game!!.state.phase != Phase.DISCARD || vm.notice != null)
        // the default short pause carries on by itself
        rule.runOnUiThread { vm.dismissNotice(); vm.setNoticeModePref(NoticeMode.SHORT) }
        var m = 0
        while (vm.notice == null && m++ < 3000 && vm.game!!.state.phase != Phase.GAME_END) {
            rule.mainClock.advanceTimeBy(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (vm.game!!.state.phase == Phase.HAND_END) rule.runOnUiThread { vm.nextHand() }
        }
        if (vm.notice != null) {
            rule.onRoot().captureRoboImage("build/shots/18c-notice-countdown.png")
            val shownId = vm.notice!!.id
            repeat(50) {
                rule.mainClock.advanceTimeBy(100)
                org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
            assertTrue("short notices close by themselves", vm.notice?.id != shownId)
        }
    }
}

package mahjong.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuizTest {
    @Test fun waitQuestionsAreSound() {
        val rng = Random(1)
        repeat(300) {
            val q = QuizMaker.waits(rng)
            assertEquals(13, q.hand.size)
            assertEquals(4, q.options.distinct().size)
            assertTrue(q.answer in q.waits && q.options.count { it in q.waits } == 1)
            for (w in q.waits) assertEquals(14, q.completions[w]!!.flatten().size)
        }
    }

    @Test fun yakuQuestionsHaveExactlyOneRightAnswer() {
        val rng = Random(2)
        repeat(200) {
            val q = QuizMaker.yaku(rng)
            assertEquals(1, q.options.count { it in q.correct })
            assertEquals(4, q.options.distinct().size)
        }
    }

    @Test fun discardQuestionsHaveAClearBest() {
        val rng = Random(3)
        repeat(60) {
            val q = QuizMaker.discard(rng)
            assertEquals(4, q.options.distinct().size)
            assertTrue(q.answer in q.options && q.summary.isNotBlank())
            assertEquals(13, q.hand.size)
        }
    }
}

class DrillTest {
    @Test fun drillPlaysThroughWithBestDiscards() {
        var wins = 0
        repeat(80) { seed ->
            val d = SoloDrill(seed.toLong())
            while (!d.over) {
                assertEquals(14, d.hand.size)
                val opts = d.options()
                assertTrue(opts.first().rank == 1)
                val ready = d.riichiTiles()
                if (ready.isNotEmpty()) d.discard(ready.first(), declareRiichi = true)
                else d.discard(if (d.riichi) d.drawn else opts.first().tile)
            }
            if (d.won != null) wins++
            assertTrue(d.graded == 0 || d.bestCount == d.graded)
        }
        assertTrue(wins > 10, "best play should finish hands sometimes: $wins of 80")
    }
}

class FocusTest {
    @Test fun rinshanFocusDealsTheKanAndTheWinningReplacement() {
        repeat(20) { seed ->
            val g = Game.create(GameConfig(), Random(seed))
            g.state.focus = Focus.RINSHAN
            g.startHand()
            val st = g.state
            // tile counts are still four of each
            val all = st.players.flatMap { it.hand } + st.wall + st.rinshan + st.doraIndicators + st.uraIndicators
            assertEquals(136, all.size)
            assertTrue(Tiles.counts(all).all { it == 4 })
            val kan = Focus.kanTile(Focus.RINSHAN)!!
            val me = st.players[0]
            assertTrue(me.hand.count { it == kan } >= 3, "starts with three of the kan tile")
            // the first replacement tile is the winning tile
            assertEquals(Examples.forYaku(Yaku.RINSHAN)!!.winTile, st.rinshan.last())
        }
    }

    @Test fun everyFocusOptionDealsAValidHand() {
        for (name in Focus.options) {
            val g = Game.create(GameConfig(players = 3), Random(name.hashCode()))
            g.state.focus = name
            g.startHand()
            val all = g.state.players.flatMap { it.hand } + g.state.wall + g.state.rinshan + g.state.doraIndicators + g.state.uraIndicators
            assertEquals(136, all.size, name)
            assertTrue(Tiles.counts(all).all { it == 4 }, name)
            val sh = Shanten.shanten(g.state.players[0].counts().also { c -> if (g.state.players[0].drawn >= 0 && g.state.players[0].hand.size == 14) c[g.state.players[0].drawn]-- }, 0)
            assertTrue(sh <= 2, "$name starts close: shanten $sh")
        }
    }

    @Test fun rinshanCanActuallyBeWon() {
        var won = 0
        repeat(20) { seed ->
            val rng = Random(seed + 77)
            val g = Game.create(GameConfig(), rng)
            g.state.focus = Focus.RINSHAN
            g.startHand()
            var steps = 0
            while (g.state.phase != Phase.HAND_END && steps++ < 400) {
                val p = g.actors().first()
                val acts = g.legalActions(p)
                val a = if (p == 0) {
                    acts.firstOrNull { it == Action.Tsumo } ?: acts.firstOrNull { it is Action.ClosedKan } ?: acts.firstOrNull { it == Action.Pass }
                        ?: Action.Discard(Analysis.discardOptions(g, 0).first { it.tile != Focus.kanTile(Focus.RINSHAN) }.tile)
                } else Ai.decide(g, p, Difficulty.NORMAL, rng).let { if (it == Action.Pon || it is Action.Chi || it == Action.OpenKan) Action.Pass else it }
                g.act(p, a)
            }
            if (g.state.result?.wins?.any { w -> w.winner == 0 && w.score.yaku.any { it.yaku == Yaku.RINSHAN } } == true) won++
        }
        assertTrue(won >= 10, "rinshan won $won of 20")
    }
}

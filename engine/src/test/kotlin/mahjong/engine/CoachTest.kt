package mahjong.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoachTest {
    private val names = listOf("You", "Right", "Across", "Left")

    private fun gameWith(hand: String, melds: List<Meld> = emptyList()): Game {
        val g = Game.create(GameConfig(), Random(3))
        val st = g.state
        st.dealer = 0; st.turn = 0; st.phase = Phase.DISCARD; st.callsMade = true
        val pl = st.players[0]
        pl.hand.clear(); pl.hand.addAll(Tiles.parse(hand)); pl.melds.clear(); pl.melds.addAll(melds)
        pl.drawn = pl.hand.last()
        for (q in 1..3) { st.players[q].hand.clear(); st.players[q].hand.addAll(Tiles.parse("147m258p369s1234z").take(13 - 0)) }
        return g
    }

    @Test fun readyHandPlanNeedsOneTile() {
        val g = gameWith("123m456p789s1122z")
        val plans = Planner.plans(g, 0, Tiles.counts(Tiles.parse("123m456p789s1122z")), emptyList())
        assertTrue(plans.isNotEmpty())
        assertEquals(1, plans[0].needed.size)
        assertTrue(plans[0].needed[0] in listOf(Tiles.EAST, Tiles.SOUTH))
    }

    @Test fun plansPreferValuableHands() {
        // 2-8 only: All Simples should be offered as a target
        val hand = "234m456p67s2378s55p"
        val g = gameWith(hand)
        val plans = Planner.plans(g, 0, Tiles.counts(Tiles.parse(hand).take(13)), emptyList())
        assertTrue(plans.any { Yaku.TANYAO in it.yaku }, plans.joinToString { it.label })
        assertTrue(plans.all { it.needed.size <= 3 })
    }

    @Test fun openHandPlansAlwaysHaveAYaku() {
        val chi = Meld(MeldType.CHI, Tiles.parse("123m"), 0, 3)
        val hand = "456p78s11z2299s"
        val g = gameWith(hand + "5z", listOf(chi))
        val plans = Planner.plans(g, 0, Tiles.counts(Tiles.parse(hand)), listOf(chi))
        assertTrue(plans.all { it.yaku.isNotEmpty() && !it.needsRiichi })
    }

    @Test fun sevenPairsOffered() {
        val hand = "1133m5577p2244s6z"
        val g = gameWith(hand + "9s")
        val plans = Planner.plans(g, 0, Tiles.counts(Tiles.parse(hand)), emptyList())
        assertTrue(plans.any { Yaku.CHIITOITSU in it.yaku })
    }

    @Test fun lonelyHonorExplanation() {
        val g = gameWith("234m456p678s19p5s3z4z")
        val (rows, summary) = Coach.compare(g, 0, Tiles.NORTH, names)
        assertTrue(rows[0].recommended && rows[0].tile == Tiles.NORTH)
        assertTrue(summary.contains("never be part of a sequence"), summary)
    }

    @Test fun safetyReasons() {
        val g = gameWith("123m456p789s1122z9m")
        val st = g.state
        st.players[1].riichi = true
        st.players[1].discards.add(DiscardInfo(Tiles.parse("4p")[0], false, true))
        val unseen = Analysis.unseen(st, 0)
        assertTrue(Coach.dangerWhy(st, 0, Tiles.parse("4p")[0], unseen, names).contains("100% safe"))
        assertTrue(Coach.dangerWhy(st, 0, Tiles.parse("1p")[0], unseen, names).startsWith("Suji"))
        val rows = Coach.safety(g, 0, names)
        assertTrue(rows.first().danger <= rows.last().danger)
    }

    @Test fun plannerIsFastOnRealHands() {
        val rng = Random(9)
        var worst = 0L
        var total = 0L
        repeat(150) { i ->
            val g = Game.create(GameConfig(), rng)
            val p = g.state.dealer
            val c = g.state.players[p].counts()
            c[g.state.players[p].drawn]--
            val t0 = System.nanoTime()
            Planner.plans(g, p, c, emptyList())
            val dt = System.nanoTime() - t0
            if (i >= 10) { worst = maxOf(worst, dt); total += dt }
        }
        println("planner after warm-up: worst ${worst / 1_000_000} ms, average ${total / 140 / 1_000_000} ms")
        assertTrue(worst < 1_500_000_000L)
    }
}

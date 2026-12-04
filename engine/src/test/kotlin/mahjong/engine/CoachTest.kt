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

    @Test fun readingARiichiPlayer() {
        val g = gameWith("123m456p789s1122z9m")
        val st = g.state
        st.players[1].riichi = true
        st.players[1].discards.add(DiscardInfo(Tiles.parse("4p")[0], false, false))
        st.players[1].discards.add(DiscardInfo(Tiles.parse("5s")[0], false, true))
        val r = Reader.read(g, 0, 1, names)
        assertEquals(2, r.threat)
        assertTrue(Tiles.parse("4p")[0] in r.safe)
        assertTrue(r.careful.isNotEmpty() && r.careful.none { it in r.safe })
        assertTrue(r.status.startsWith("In riichi"))
    }

    @Test fun readingAnOpenFlush() {
        val g = gameWith("123m456p789s1122z9m")
        val st = g.state
        val pl = st.players[2]
        pl.melds.add(Meld(MeldType.PON, Tiles.parse("555s"), Tiles.parse("5s")[0], 1))
        pl.melds.add(Meld(MeldType.CHI, Tiles.parse("789s"), Tiles.parse("7s")[0], 1))
        val r = Reader.read(g, 0, 2, names)
        assertTrue(r.clues.any { it.contains("flush") }, r.clues.toString())
        assertTrue(r.careful.take(3).all { Tiles.suit(it) == 2 }, r.careful.toString())
    }

    @Test fun waitValuesAndOvertaking() {
        val g = gameWith("234m456p678s34s99p5z")
        val vals = Reader.waitValues(g, 0, Tiles.counts(Tiles.parse("234m456p678s34s99p")), emptyList())
        assertEquals(setOf(Tiles.parse("2s")[0], Tiles.parse("5s")[0]), vals.map { it.tile }.toSet())
        assertTrue(vals.all { it.ron != null && it.tsumo != null })
        val st = g.state
        st.players[1].score = 30000; st.players[0].score = 25000
        val lines = ScoreMath.toOvertake(st, 0, 1, names)
        assertTrue(lines.size == 3 && lines[0].startsWith("Ron on Right"), lines.toString())
        assertEquals(2000, ScoreMath.base(4, 40).base)
    }
}

class BreakdownTest {
    @Test fun splitsAHand() {
        val b = HandBreakdown.of(Tiles.counts(Tiles.parse("234m777z55p68s23p9s1z")), 0)
        assertEquals(setOf(Tiles.parse("234m"), Tiles.parse("777z")), b.sets.toSet())
        assertEquals(Tiles.parse("55p"), b.pair)
        assertTrue(b.partials.any { it.first == Tiles.parse("68s") && it.second == Tiles.parse("7s") })
        assertTrue(b.partials.any { it.first == Tiles.parse("23p") && it.second == Tiles.parse("14p") })
        assertEquals(setOf(Tiles.parse("9s")[0], Tiles.EAST), b.loose.toSet())
        val total = b.sets.flatten().size + (b.pair?.size ?: 0) + b.partials.sumOf { it.first.size } + b.loose.size
        assertEquals(14, total)
    }

    @Test fun readyHandHasSeveralGroupings() {
        // 333m + 1m: a set and a lone 1-man (wins on 1-man), or a 33m pair and 1-3 man (wins on 2-man)
        val ways = HandBreakdown.ways(Tiles.counts(Tiles.parse("1333m345567p678s")), 0)
        val m1 = Tiles.parse("1m")[0]; val m2 = Tiles.parse("2m")[0]
        assertTrue(ways.any { it.wins == listOf(m1) && Tiles.parse("333m") in it.sets })
        assertTrue(ways.any { it.wins == listOf(m2) && it.pair == Tiles.parse("33m") })
        for (w in ways) assertEquals(13, w.sets.flatten().size + (w.pair?.size ?: 0) + w.partials.sumOf { it.first.size } + w.loose.size)
        // a two-sided wait is one grouping winning on both tiles
        val two = HandBreakdown.ways(Tiles.counts(Tiles.parse("678m789p66s23p") + List(3) { Tiles.NORTH }), 0)
        assertEquals(1, two.size)
        assertEquals(Tiles.parse("14p"), two[0].wins)
    }

    @Test fun manyPairsOfferSevenPairs() {
        // six pairs and a single: ready for Seven Pairs, winning on the single
        val ready = HandBreakdown.ways(Tiles.counts(Tiles.parse("1155m3399p2266s7z")), 0)
        val sp = ready.first()
        assertTrue(sp.sevenPairs, "seven pairs first")
        assertEquals(6, sp.pairs7.size)
        assertEquals(listOf(Tiles.parse("7z")[0]), sp.wins)
        // three pairs: not offered
        assertTrue(HandBreakdown.ways(Tiles.counts(Tiles.parse("1155m33p123456s7z")), 0).none { w -> w.sevenPairs })
        // with a call: not offered
        assertEquals(null, HandBreakdown.sevenPairsWay(Tiles.counts(Tiles.parse("1155m3399p2s")), 1))
    }

    @Test fun everyGroupingKeepsAllTiles() {
        val rng = kotlin.random.Random(9)
        repeat(150) {
            val g = Game.create(GameConfig(), rng)
            val c = g.state.players[g.state.dealer].counts()
            for (b in HandBreakdown.ways(c, 0)) assertEquals(14, b.sets.flatten().size + (b.pair?.size ?: 0) + b.partials.sumOf { it.first.size } + b.loose.size + b.pairs7.sumOf { it.size })
        }
    }

    @Test fun neverLosesTiles() {
        val rng = kotlin.random.Random(4)
        repeat(300) {
            val g = Game.create(GameConfig(), rng)
            val c = g.state.players[g.state.dealer].counts()
            val b = HandBreakdown.of(c, 0)
            assertEquals(14, b.sets.flatten().size + (b.pair?.size ?: 0) + b.partials.sumOf { it.first.size } + b.loose.size)
        }
    }

    @Test fun riichiIsOptionalWhenTheHandHasAYaku() {
        val g = Game.create(GameConfig(), kotlin.random.Random(1))
        val st = g.state
        st.dealer = 0; st.turn = 0; st.phase = Phase.DISCARD; st.callsMade = true
        // All Simples hand: ready on 2s/5s after discarding 9m
        st.players[0].hand.clear(); st.players[0].hand.addAll(Tiles.parse("234m456p678s34s66p9m")); st.players[0].drawn = Tiles.parse("9m")[0]
        val adv = Tutor.advise(g, 0, listOf("You", "R", "A", "L"))!!
        val opt = adv.options.first { it.label == "Riichi" }
        assertTrue(opt.why.contains("optional"), opt.why)
    }
}

class TargetTest {
    private fun game(hand: String): Game {
        val g = Game.create(GameConfig(), kotlin.random.Random(5))
        val st = g.state
        st.dealer = 0; st.turn = 0; st.phase = Phase.DISCARD; st.callsMade = true
        st.players[0].hand.clear(); st.players[0].hand.addAll(Tiles.parse(hand)); st.players[0].drawn = st.players[0].hand.last()
        return g
    }

    @Test fun compareCoversEveryTile() {
        val g = game("234m456p678s19p5s3z4z")
        val (rows, _) = Coach.compare(g, 0, Tiles.NORTH, listOf("You", "R", "A", "L"))
        assertEquals(Tiles.parse("234m456p678s19p5s3z4z").distinct().size, rows.size)
        assertEquals((1..rows.size).toList(), rows.map { it.rank }.sorted())
        assertTrue(rows.all { it.chance in 0.0..1.0 })
    }

    @Test fun targetSteersTheDiscard() {
        // Holding a 9-pin: aiming for All Simples should throw the terminal or honors, never a 2-8 tile
        val g = game("234m456p678s9p55s3z4z")
        val t = Coach.targetDiscard(g, 0, "All Simples")
        assertTrue(t != null)
        assertTrue(!Tiles.isSimple(t.tile), "should discard a non-simple, got ${Tiles.name(t.tile)}")
        assertTrue(t.plan.yaku.contains(Yaku.TANYAO))
    }
}

class GoalTest {
    private fun game(hand: String): Game {
        val g = Game.create(GameConfig(), kotlin.random.Random(6))
        val st = g.state
        st.dealer = 0; st.turn = 0; st.phase = Phase.DISCARD; st.callsMade = true
        st.players[0].hand.clear(); st.players[0].hand.addAll(Tiles.parse(hand)); st.players[0].drawn = st.players[0].hand.last()
        return g
    }

    @Test fun kanGoalKeepsTheTriplet() {
        val g = game("999p123m456s78s5p1z2z")
        val a = Goals.advise(g, 0, Focus.RINSHAN)
        assertTrue(a.tile != Tiles.parse("9p")[0], "never throw the triplet")
        assertTrue(a.text.contains("three 9-pin"), a.text)
    }

    @Test fun flushGoalThrowsOtherSuits() {
        val g = game("1234567m9m19p5s1z2z")
        val a = Goals.advise(g, 0, Yaku.CHINITSU.english)
        assertTrue(a.tile != null && (a.tile >= 9), "discard a non-man tile, got ${a.tile}")
    }

    @Test fun everyGoalGivesAdvice() {
        val g = game("234m456p678s19p5s3z4z")
        for (goal in Goals.all) assertTrue(Goals.advise(g, 0, goal).text.isNotBlank(), goal)
    }
}

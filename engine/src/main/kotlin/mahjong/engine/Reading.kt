package mahjong.engine

/** What can be read about one opponent's hand from the outside. */
class OpponentRead(
    val seat: Int,
    /** One line summary, e.g. "In riichi: ready and waiting". */
    val status: String,
    /** Observations and what they suggest, in plain words. */
    val clues: List<String>,
    /** Tiles that could be what they are waiting for or collecting, most dangerous first. */
    val careful: List<Int>,
    /** Tiles that are certainly safe against them (they discarded them, or they were passed after riichi). */
    val safe: List<Int>,
    /** How much attention this player deserves: 0 relaxed, 1 watch, 2 danger. */
    val threat: Int,
)

/** The value of a ready hand if it won on a particular tile. */
class WaitValue(
    val tile: Int,
    /** Points received by ron from a non-dealer (or null if the hand could not win by ron). */
    val ron: Int?,
    /** Points received in total by tsumo (or null). */
    val tsumo: Int?,
    /** "Riichi, Pinfu · 2 han 30 fu" style description of the ron win, or the tsumo win. */
    val desc: String,
    /** True when the value assumes you declare riichi first. */
    val withRiichi: Boolean,
)

object Reader {
    private val SUITS = arrayOf("characters (man)", "circles (pin)", "bamboo (sou)")

    private fun fmt(n: Int) = "%,d".format(n)

    /** Everything visible about seat [q], seen by [viewer]. */
    fun read(game: Game, viewer: Int, q: Int, names: List<String>): OpponentRead {
        val st = game.state
        val pl = st.players[q]
        val who = names[q]
        val unseen = Analysis.unseen(st, viewer)
        val clues = ArrayList<String>()
        val discardTiles = pl.discards.map { it.tile }
        val safe = (discardTiles + if (pl.riichi) pl.safeTiles else emptySet()).distinct().sorted()
        var threat = 0

        // ----- status -----
        val status = when {
            pl.riichi -> {
                threat = 2
                val idx = pl.discards.indexOfFirst { it.riichi }
                val decl = pl.discards.getOrNull(idx)
                "In riichi: ready and waiting${if (decl != null) " (declared on their ${ordinal(idx + 1)} discard, with ${Tiles.name(decl.tile)})" else ""}."
            }
            pl.melds.any { it.isOpen } -> {
                threat = 1
                "Open hand: ${pl.melds.filter { it.isOpen }.joinToString(", ") { meldText(it) }}."
            }
            else -> "Closed hand, no riichi yet."
        }

        // ----- clues from called sets -----
        val open = pl.melds.filter { it.isOpen }
        if (open.isNotEmpty()) {
            val valuePon = open.firstOrNull { it.type != MeldType.CHI && Analysis.isValueTile(st, q, it.kind) }
            val allSimple = open.all { m -> m.tiles.all { Tiles.isSimple(it) } }
            val suits = open.flatMap { m -> m.tiles.filter { it < 27 }.map { Tiles.suit(it) } }.toSet()
            val honorsInMelds = open.any { Tiles.isHonor(it.kind) }
            when {
                valuePon != null -> clues.add("Their ${Tiles.name(valuePon.kind)} triplet is a yaku, so they can win with any shape. Expect a quick, cheap hand.")
                allSimple -> clues.add("Every called set uses only tiles 2-8, so they are probably going for All Simples. 1s, 9s and honors are useless to them, and so are safe to discard.")
                else -> clues.add("Their open hand still needs a yaku, which limits what they can win with.")
            }
            if (suits.size == 1 && open.size >= 2) {
                val s = suits.first()
                clues.add("All their called sets are ${SUITS[s]}${if (honorsInMelds) " and honors" else ""}: they are likely building a flush. Be careful with ${SUITS[s]} tiles.")
                threat = maxOf(threat, 2)
            }
            if (open.count { it.type != MeldType.CHI } >= 2 && open.none { it.type == MeldType.CHI }) {
                clues.add("Two or more triplets and no sequences: they may be going for All Triplets, so pairs you hold are tiles they could pon or win on.")
            }
            if (open.size >= 3) {
                clues.add("With ${open.size} called sets they hold only ${pl.hand.size - (if (pl.drawn >= 0) 1 else 0)} hidden tiles and are very likely ready.")
                threat = 2
            }
        }

        // ----- clues from discards -----
        val counted = pl.discards.size
        if (counted >= 6) {
            val bySuit = IntArray(4)
            for (t in discardTiles) bySuit[Tiles.suit(t)]++
            for (s in 0 until 3) {
                val others = (0 until 3).filter { it != s }.sumOf { bySuit[it] }
                if (bySuit[s] <= 1 && others >= 5 && open.all { m -> m.tiles.all { Tiles.suit(it) == s || Tiles.isHonor(it) } }) {
                    clues.add("They have thrown away almost no ${SUITS[s]} (${bySuit[s]} of $counted discards): they may be collecting that suit for a flush.")
                    threat = maxOf(threat, 1)
                }
            }
            val earlyMiddle = pl.discards.take(5).count { !Tiles.isHonor(it.tile) && Tiles.num(it.tile) in 4..6 }
            if (earlyMiddle >= 2) clues.add("They threw away middle tiles (4-6) early. Players do this when their hand is already well shaped, or when they are aiming for a hand of end tiles and honors.")
        }
        val tail = pl.discards.takeLastWhile { it.tsumogiri }.size
        if (!pl.riichi && tail >= 3 && counted >= 6) {
            clues.add("Their last $tail discards were the tiles they had just drawn. When a player keeps their hand unchanged like this, it may already be ready.")
            threat = maxOf(threat, 1)
        }
        val honorsOut = discardTiles.count { Tiles.isHonor(it) }
        if (counted in 4..8 && honorsOut == 0 && pl.melds.isEmpty()) clues.add("No honor tiles thrown yet: they may be holding pairs of winds or dragons.")

        // ----- what to be careful with -----
        val careful: List<Int> = if (pl.riichi || threat >= 1) {
            val candidates = (0 until Tiles.KINDS).filter { unseen[it] > 0 && it !in safe }
            val flushSuit = if (open.isNotEmpty()) open.flatMap { m -> m.tiles.filter { it < 27 }.map { Tiles.suit(it) } }.toSet().singleOrNull() else null
            val simples = open.isNotEmpty() && open.all { m -> m.tiles.all { Tiles.isSimple(it) } }
            candidates.sortedByDescending { k ->
                var d = Analysis.dangerAgainst(st, q, k, unseen) * 10
                if (flushSuit != null) d += if (k < 27 && Tiles.suit(k) == flushSuit) 40 else -40
                if (simples) d += if (Tiles.isSimple(k)) 20 else -60
                d + unseen[k]
            }.take(6)
        } else emptyList()
        if (pl.riichi) {
            val sujiSafe = (0 until 27).filter { k ->
                k !in safe && unseen[k] > 0 && Analysis.dangerAgainst(st, q, k, unseen) in 1..4 && !Tiles.isHonor(k)
            }
            clues.add(
                "Every tile in their discards is 100% safe against them. " +
                    (if (sujiSafe.isNotEmpty()) "Suji makes ${sujiSafe.take(5).joinToString(", ") { Tiles.name(it) }} fairly safe too. " else "") +
                    "The most dangerous tiles are middle numbers (4, 5, 6) next to nothing they have discarded."
            )
            val d = pl.discards.firstOrNull { it.riichi }
            if (d != null && !Tiles.isHonor(d.tile)) {
                val n = Tiles.num(d.tile)
                val near = listOf(n - 2, n - 1, n + 1, n + 2).filter { it in 1..9 }.map { d.tile - Tiles.num(d.tile) + it }
                clues.add("Tiles close to their riichi discard (${near.joinToString(", ") { Tiles.name(it) }}) are a little more dangerous: the shape they kept often sits next to the tile they let go.")
            }
        }
        return OpponentRead(q, status, clues, careful, safe, threat)
    }

    private fun ordinal(n: Int) = when { n % 100 in 11..13 -> "${n}th"; n % 10 == 1 -> "${n}st"; n % 10 == 2 -> "${n}nd"; n % 10 == 3 -> "${n}rd"; else -> "${n}th" }

    private fun meldText(m: Meld) = when (m.type) {
        MeldType.CHI -> "chi ${m.tiles.joinToString("-") { Tiles.num(it).toString() }} ${Tiles.name(m.tiles[0]).substringAfter('-')}"
        MeldType.PON -> "pon of ${Tiles.name(m.kind)}"
        else -> "kan of ${Tiles.name(m.kind)}"
    }

    /** Values of a 13-tile ready hand for each of its winning tiles. */
    fun waitValues(game: Game, p: Int, counts: IntArray, melds: List<Meld>): List<WaitValue> {
        val st = game.state
        val pl = st.players[p]
        val closed = melds.all { it.type == MeldType.CLOSED_KAN }
        val out = ArrayList<WaitValue>()
        val other = (0 until 4).first { it != p && it != st.dealer }
        for (w in Shanten.waits(counts, melds.size)) {
            val c = counts.copyOf()
            c[w]++
            fun ctx(tsumo: Boolean, riichi: Boolean) = game.context(p, w, tsumo).copy(
                riichi = riichi || pl.riichi, ippatsu = false, haitei = false, houtei = false, rinshan = false,
                chankan = false, tenhou = false, chiihou = false, uraIndicators = emptyList(),
            )
            var riichiNeeded = false
            var ron = Scorer.evaluate(c, melds, ctx(false, false))
            var tsu = Scorer.evaluate(c, melds, ctx(true, false))
            if (closed && !pl.riichi && ron == null) {
                riichiNeeded = true
                ron = Scorer.evaluate(c, melds, ctx(false, true))
                tsu = Scorer.evaluate(c, melds, ctx(true, true))
            }
            val ronPts = ron?.let { Scorer.payments(it.base, p, st.dealer, other, 0)[p] }
            val tsuPts = tsu?.let { Scorer.payments(it.base, p, st.dealer, -1, 0)[p] }
            val s = ron ?: tsu
            val desc = if (s == null) "No yaku: cannot win" else describe(s)
            out.add(WaitValue(w, ronPts, tsuPts, desc, riichiNeeded))
        }
        return out
    }

    /** The full score of winning on [w] (ron, or tsumo when ron is impossible), riichi added when the hand needs it. */
    class WaitScore(val tile: Int, val score: Score, val tsumo: Boolean, val withRiichi: Boolean)

    fun waitScore(game: Game, p: Int, counts: IntArray, melds: List<Meld>, w: Int): WaitScore? {
        val pl = game.state.players[p]
        val closed = melds.all { it.type == MeldType.CLOSED_KAN }
        val c = counts.copyOf().also { it[w]++ }
        fun ctx(tsumo: Boolean, riichi: Boolean) = game.context(p, w, tsumo).copy(
            riichi = riichi || pl.riichi, ippatsu = false, haitei = false, houtei = false, rinshan = false,
            chankan = false, tenhou = false, chiihou = false, uraIndicators = emptyList(),
        )
        for (riichi in listOf(false, true)) {
            if (riichi && (!closed || pl.riichi)) break
            Scorer.evaluate(c, melds, ctx(false, riichi))?.let { return WaitScore(w, it, false, riichi) }
            Scorer.evaluate(c, melds, ctx(true, riichi))?.let { return WaitScore(w, it, true, riichi) }
        }
        return null
    }

    fun describe(s: Score): String {
        val names = s.yaku.map { it.yaku.english }.toMutableList()
        if (s.dora > 0) names.add("Dora ${s.dora}")
        return if (s.yakumanCount > 0) names.joinToString(", ") + " · yakuman"
        else names.joinToString(", ") + " · ${s.han} han ${s.fu} fu" + (if (s.limit.isNotEmpty()) " (${s.limit})" else "")
    }

    // ------------------------------------------------------------------ what a player was thinking

    private fun shortReason(st: GameState, p: Int, t: Int, counts: IntArray): String {
        val n = counts[t]
        return when {
            Tiles.isHonor(t) && n == 1 && Analysis.isValueTile(st, p, t) -> "a lone ${Tiles.name(t)}: a value tile, but with few copies left to pair it"
            Tiles.isHonor(t) && n == 1 -> "a lone ${Tiles.name(t)}, which can never be part of a sequence"
            Tiles.isHonor(t) -> "breaking up their ${Tiles.name(t)} tiles"
            n >= 2 -> "an extra copy they did not need"
            (-2..2).none { d -> d != 0 && Tiles.num(t) + d in 1..9 && counts[t + d] > 0 } ->
                if (Tiles.isTerminal(t)) "an isolated end tile with nothing next to it" else "an isolated tile with nothing next to it"
            else -> "the least useful tile in the hand"
        }
    }

    private fun away(s: Int) = when { s < 0 -> "complete"; s == 0 -> "ready"; s == 1 -> "1 tile from ready"; else -> "$s tiles from ready" }

    /**
     * A short third-person explanation of why seat [p] is about to take action [a].
     * Call it before the action is applied.
     */
    fun thought(game: Game, p: Int, a: Action, names: List<String>): String {
        val st = game.state
        val pl = st.players[p]
        val who = names[p]
        val counts = pl.counts()
        val unseen = Analysis.unseen(st, p)
        return when (a) {
            Action.Tsumo -> "$who drew the winning tile and declared tsumo."
            Action.Ron -> "${Tiles.name(st.lastDiscard)} from ${names[st.lastDiscarder]} completed $who's hand, so they called ron."
            Action.Pass -> {
                val calls = game.legalActions(p).filter { it == Action.Pon || it is Action.Chi || it == Action.OpenKan }
                if (calls.isEmpty()) "$who let the tile go."
                else {
                    val ev = Analysis.evaluateCall(game, p, calls.first())
                    "$who could have called ${callName(calls.first())} on ${Tiles.name(st.lastDiscard)} but passed: " + when {
                        pl.isClosed && ev.shantenBefore == 0 -> "the hand was already ready and closed, and calling would give up riichi."
                        ev.shantenAfter >= ev.shantenBefore -> "it would not have brought the hand closer to ready."
                        Analysis.shouldFold(st, p, ev.shantenAfter) -> "someone is in riichi and the hand is too far from ready to race."
                        else -> "an open hand would have had no yaku."
                    }
                }
            }
            Action.Pon, Action.OpenKan, is Action.Chi -> {
                val ev = Analysis.evaluateCall(game, p, a)
                val tile = st.lastDiscard
                "$who called ${callName(a)} on ${Tiles.name(tile)}: " + when {
                    a != Action.OpenKan && Analysis.isValueTile(st, p, tile) -> "a ${Tiles.name(tile)} triplet is a yaku, so the hand may now be open."
                    ev.pathAfter == YakuPath.ALL_SIMPLES -> "aiming for All Simples (only tiles 2-8), which works with an open hand. That brings the hand to ${away(ev.shantenAfter)}."
                    else -> "it brings the hand to ${away(ev.shantenAfter)}."
                }
            }
            is Action.ClosedKan, is Action.AddedKan -> {
                val k = if (a is Action.ClosedKan) a.tile else (a as Action.AddedKan).tile
                "$who made a kan with four ${Tiles.name(k)}: it costs nothing here and gives an extra draw and a new dora indicator."
            }
            is Action.Riichi -> {
                counts[a.tile]--
                val waits = Shanten.waits(counts, pl.melds.size)
                "$who's closed hand was ready, so they declared riichi with ${Tiles.name(a.tile)}. They win on ${Tiles.names(waits)} (${waits.sumOf { unseen[it] }} tiles still unseen to them)."
            }
            is Action.Discard -> {
                if (pl.riichi) return "$who is in riichi, so they had to discard the tile they drew (${Tiles.name(a.tile)})."
                val options = Analysis.discardOptions(game, p)
                val opt = options.firstOrNull { it.tile == a.tile }
                val best = options.firstOrNull()
                val threats = Analysis.threats(st, p)
                if (best != null && Analysis.shouldFold(st, p, best.shanten) && threats.isNotEmpty()) {
                    val d = Analysis.danger(st, p, a.tile, unseen)
                    val safety = if (d == 0) "a tile that is 100% safe against ${threats.joinToString(" and ") { names[it] }}" else "the safest tile they had"
                    return "$who is ${away(best.shanten)} while ${threats.joinToString(" and ") { names[it] }} is in riichi, so they are defending: ${Tiles.name(a.tile)} is $safety."
                }
                val c13 = counts.copyOf().also { it[a.tile]-- }
                val plan = runCatching { Planner.plans(game, p, c13, pl.melds, 1).firstOrNull() }.getOrNull()
                val sb = StringBuilder("$who discarded ${Tiles.name(a.tile)}, ${shortReason(st, p, a.tile, counts)}. ")
                if (opt != null) sb.append("That leaves the hand ${away(opt.shanten)}")
                if (plan != null && opt != null && opt.shanten >= 0) sb.append(", aiming for ${plan.label}")
                sb.append(".")
                if (best != null && opt != null && (opt.shanten > best.shanten || opt.ukeire < best.ukeire * 0.8)) {
                    sb.append(" (Not the most efficient choice: ${Tiles.name(best.tile)} would have kept more useful tiles.)")
                }
                sb.toString()
            }
        }
    }

    private fun callName(a: Action) = when (a) { Action.Pon -> "pon"; Action.OpenKan -> "kan"; is Action.Chi -> "chi"; else -> "" }
}

/** Plain score arithmetic used by the scoring guide and the standings. */
object ScoreMath {
    class HandValue(val han: Int, val fu: Int, val base: Int, val limit: String)

    fun base(han: Int, fu: Int): HandValue {
        var limit = ""
        val b = when {
            han >= 13 -> { limit = "Yakuman"; 8000 }
            han >= 11 -> { limit = "Sanbaiman"; 6000 }
            han >= 8 -> { limit = "Baiman"; 4000 }
            han >= 6 -> { limit = "Haneman"; 3000 }
            han == 5 -> { limit = "Mangan"; 2000 }
            else -> { val x = fu * (1 shl (han + 2)); if (x >= 2000) { limit = "Mangan"; 2000 } else x }
        }
        return HandValue(han, fu, b, limit)
    }

    private val COMMON = buildList {
        for (han in 1..4) for (fu in listOf(30, 40, 50, 60, 70)) add(base(han, fu))
        for (han in listOf(5, 6, 8, 11, 13)) add(base(han, 30))
    }.distinctBy { it.base }.sortedBy { it.base }

    private fun label(v: HandValue) = if (v.limit.isNotEmpty() && (v.han >= 5 || v.limit != "Mangan")) v.limit + " (${v.han}+ han)" else "${v.han} han ${v.fu} fu"

    /**
     * Smallest common hand with which [me] would pass [target] (gap = target score - my score, > 0).
     * Returns lines like "Ron from Aki: 2 han 40 fu (2,600)".
     */
    fun toOvertake(st: GameState, me: Int, target: Int, names: List<String>): List<String> {
        val gap = st.players[target].score - st.players[me].score
        if (gap < 0) return emptyList()
        val sticks = st.riichiSticks * 1000
        val out = ArrayList<String>()
        fun find(test: (HandValue) -> Int?): Pair<HandValue, Int>? {
            for (v in COMMON) { val gain = test(v) ?: continue; return v to gain }
            return null
        }
        val third = (0 until 4).first { it != me && it != target }
        val direct = find { v ->
            val pay = Scorer.payments(v.base, me, st.dealer, target, st.honba)
            if (pay[me] * 2 + sticks > gap) pay[me] else null
        }
        val indirect = find { v ->
            val pay = Scorer.payments(v.base, me, st.dealer, third, st.honba)
            if (pay[me] + sticks > gap) pay[me] else null
        }
        val tsumo = find { v ->
            val pay = Scorer.payments(v.base, me, st.dealer, -1, st.honba)
            if (pay[me] - pay[target] + sticks > gap) pay[me] else null
        }
        direct?.let { out.add("Ron on ${names[target]}'s discard: ${label(it.first)} (${fmt(it.second)}), because they also lose what they pay you") }
        indirect?.let { out.add("Ron on someone else's discard: ${label(it.first)} (${fmt(it.second)})") }
        tsumo?.let { out.add("Tsumo: ${label(it.first)} (${fmt(it.second)} in total)") }
        if (out.isEmpty()) out.add("Only a yakuman would close a gap this large in one hand.")
        return out
    }

    private fun fmt(n: Int) = "%,d".format(n)
}

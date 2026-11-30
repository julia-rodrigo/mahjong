package mahjong.engine

/** One tile of a planned hand. [have] is false for tiles that still have to be drawn or called. */
class PlanTile(val kind: Int, val have: Boolean)

/** A complete hand the player could build from what they hold now. */
class HandPlan(
    /** Concealed sets and the pair (or the seven pairs). */
    val groups: List<List<PlanTile>>,
    val melds: List<Meld>,
    /** Tiles still needed, with repeats. */
    val needed: List<Int>,
    /** Yaku the finished hand would have without riichi. */
    val yaku: List<Yaku>,
    /** True when the only way to give this closed hand a yaku is to declare riichi. */
    val needsRiichi: Boolean,
    /** Value of the finished hand in han, dora included (riichi counted when it is needed). */
    val han: Int,
    /** Copies of the needed tiles that are still unseen. */
    val chances: Int,
) {
    val label: String
        get() = if (needsRiichi) "Riichi" else yaku.joinToString(" + ") { it.english }

    /** Short family name used to notice when the best plan changes direction. */
    val family: String
        get() = if (needsRiichi) "Riichi" else yaku.maxByOrNull { it.han }?.english ?: "Riichi"
}

/** Finds the finished hands closest to a 13-tile hand. */
object Planner {
    private val SETS: List<IntArray> = buildList {
        for (k in 0 until Tiles.KINDS) add(intArrayOf(k, k, k))
        for (s in 0 until 3) for (n in 0..6) {
            val b = s * 9 + n
            add(intArrayOf(b, b + 1, b + 2))
        }
    }
    private const val NODE_LIMIT = 120_000
    private const val RESULT_LIMIT = 3_000
    private const val BUILD_LIMIT = 400

    private class Cand(val sets: IntArray, val pair: Int, val cost: Int)

    /**
     * Up to [max] different finished hands reachable from [hand] (13 tiles minus 3 per meld),
     * fewest missing tiles first, then highest value.
     */
    fun plans(game: Game, p: Int, hand: IntArray, melds: List<Meld>, max: Int = 3): List<HandPlan> {
        val st = game.state
        val unseen = Analysis.unseen(st, p)
        val meldCount = IntArray(Tiles.KINDS)
        for (m in melds) for (t in m.tiles) meldCount[t]++
        val need = 4 - melds.size
        val shanten = Shanten.regular(hand, melds.size)
        if (shanten < 0) return emptyList()
        val all = ArrayList<HandPlan>()
        for (extra in 0..1) {
            val budget = shanten + 1 + extra
            if (budget > 6) break
            for (c in search(hand, need, budget, unseen, meldCount).sortedBy { it.cost }.take(BUILD_LIMIT)) build(game, p, hand, melds, c, unseen)?.let { all.add(it) }
            if (all.size >= max * 2) break
        }
        if (melds.isEmpty()) sevenPairs(game, p, hand, unseen, shanten)?.let { all.add(it) }
        val ranked = all.sortedWith(compareBy<HandPlan>({ it.needed.size }, { -it.han }, { -it.chances }))
        val out = ArrayList<HandPlan>()
        val seenNeeds = HashSet<String>()
        val seenLabels = HashSet<String>()
        fun key(h: HandPlan) = h.needed.sorted().joinToString(",")
        // First choose plans that differ in kind of hand, then fill up with other tile choices.
        for (h in ranked) {
            if (out.size >= max) break
            if (h.label in seenLabels) continue
            if (!seenNeeds.add(key(h))) continue
            seenLabels.add(h.label)
            out.add(h)
        }
        for (h in ranked) {
            if (out.size >= max) break
            if (h in out) continue
            if (!seenNeeds.add(key(h))) continue
            out.add(h)
        }
        return out.sortedWith(compareBy<HandPlan>({ it.needed.size }, { -it.han }, { -it.chances }))
    }

    private fun search(hand: IntArray, need: Int, budget: Int, unseen: IntArray, meldCount: IntArray): List<Cand> {
        // Try the sets that use the most of the hand first, so the node limit never cuts off the best answers.
        val order = SETS.indices.sortedBy { si -> SETS[si].let { s ->
            val c = hand.copyOf(); var cost = 0
            for (k in s) if (c[k] > 0) c[k]-- else cost++
            cost
        } }
        val rem = hand.copyOf()
        val def = IntArray(Tiles.KINDS)
        val chosen = IntArray(need)
        val res = ArrayList<Cand>()
        var nodes = 0
        fun ok(k: Int) = def[k] <= unseen[k] && (hand[k] - rem[k]) + def[k] + meldCount[k] <= 4
        fun take(k: Int): Boolean = if (rem[k] > 0) { rem[k]--; true } else { def[k]++; false }
        fun undo(k: Int, had: Boolean) { if (had) rem[k]++ else def[k]-- }
        fun dfs(start: Int, depth: Int, cost: Int) {
            if (++nodes > NODE_LIMIT || res.size >= RESULT_LIMIT) return
            if (depth == need) {
                for (pk in 0 until Tiles.KINDS) {
                    val h1 = take(pk)
                    val h2 = take(pk)
                    val c = cost + (if (h1) 0 else 1) + (if (h2) 0 else 1)
                    if (c <= budget && ok(pk)) res.add(Cand(IntArray(need) { order[chosen[it]] }, pk, c))
                    undo(pk, h2); undo(pk, h1)
                }
                return
            }
            for (oi in start until order.size) {
                val s = SETS[order[oi]]
                val h0 = take(s[0]); val h1 = take(s[1]); val h2 = take(s[2])
                val c = cost + (if (h0) 0 else 1) + (if (h1) 0 else 1) + (if (h2) 0 else 1)
                if (c <= budget && ok(s[0]) && ok(s[1]) && ok(s[2])) {
                    chosen[depth] = oi
                    dfs(oi, depth + 1, c)
                }
                undo(s[2], h2); undo(s[1], h1); undo(s[0], h0)
            }
        }
        dfs(0, 0, 0)
        return res
    }

    private fun planContext(game: Game, p: Int, w: Int, riichi: Boolean): WinContext =
        game.context(p, w, false).copy(
            riichi = riichi, doubleRiichi = false, ippatsu = false, haitei = false, houtei = false,
            rinshan = false, chankan = false, tenhou = false, chiihou = false, uraIndicators = emptyList(),
        )

    private fun finish(game: Game, p: Int, groups: List<List<PlanTile>>, melds: List<Meld>, unseen: IntArray): HandPlan? {
        val needed = groups.flatten().filter { !it.have }.map { it.kind }
        if (needed.isEmpty()) return null
        val counts = IntArray(Tiles.KINDS)
        for (g in groups) for (t in g) counts[t.kind]++
        val closed = melds.all { it.type == MeldType.CLOSED_KAN }
        var best: Score? = null
        for (w in needed.distinct()) {
            val s = Scorer.evaluate(counts, melds, planContext(game, p, w, false)) ?: continue
            if (best == null || s.han > best.han) best = s
        }
        val chances = needed.distinct().sumOf { unseen[it] }
        if (best != null) {
            val yaku = best.yaku.map { it.yaku }
            return HandPlan(groups, melds, needed, yaku, false, best.han + if (closed) 1 else 0, chances)
        }
        if (!closed) return null
        var withRiichi: Score? = null
        for (w in needed.distinct()) {
            val s = Scorer.evaluate(counts, melds, planContext(game, p, w, true)) ?: continue
            if (withRiichi == null || s.han > withRiichi.han) withRiichi = s
        }
        val r = withRiichi ?: return null
        return HandPlan(groups, melds, needed, emptyList(), true, r.han, chances)
    }

    private fun build(game: Game, p: Int, hand: IntArray, melds: List<Meld>, c: Cand, unseen: IntArray): HandPlan? {
        val rem = hand.copyOf()
        fun tile(k: Int): PlanTile = if (rem[k] > 0) { rem[k]--; PlanTile(k, true) } else PlanTile(k, false)
        val groups = ArrayList<List<PlanTile>>()
        for (si in c.sets.sortedBy { SETS[it][0] * 2 + (if (SETS[it][0] == SETS[it][1]) 1 else 0) }) {
            groups.add(SETS[si].map { tile(it) })
        }
        groups.add(listOf(tile(c.pair), tile(c.pair)))
        return finish(game, p, groups, melds, unseen)
    }

    private fun sevenPairs(game: Game, p: Int, hand: IntArray, unseen: IntArray, shanten: Int): HandPlan? {
        val cs = Shanten.chiitoi(hand)
        if (cs > shanten + 1 || cs > 3) return null
        val pairs = (0 until Tiles.KINDS).filter { hand[it] >= 2 }.take(7)
        val singles = (0 until Tiles.KINDS).filter { hand[it] == 1 && unseen[it] > 0 }.sortedByDescending { unseen[it] }
        val missing = 7 - pairs.size
        if (singles.size < missing) return null
        val groups = ArrayList<List<PlanTile>>()
        for (k in (pairs + singles.take(missing)).sorted()) {
            groups.add(if (k in pairs) listOf(PlanTile(k, true), PlanTile(k, true)) else listOf(PlanTile(k, true), PlanTile(k, false)))
        }
        return finish(game, p, groups, emptyList(), unseen)
    }
}

/** Deeper explanations for the tutor: comparing discards, safety, and changes of plan. */
object Coach {
    enum class Mode { ATTACK, DEFEND, RIICHI }

    class DiscardRow(
        val tile: Int,
        val shanten: Int,
        val ukeire: Int,
        val reach: Int,
        val danger: Int,
        val recommended: Boolean,
        val text: String,
        /** Chance (0..1) that the very next draw improves the hand after this discard. */
        val chance: Double = 0.0,
        /** 1 = best discard. */
        val rank: Int = 0,
    )

    /** What to discard to keep heading for a chosen kind of hand. */
    class TargetAdvice(val tile: Int, val plan: HandPlan, val bestOverall: HandPlan?)

    /**
     * The discard that keeps the hand closest to a plan of the chosen [family] (e.g. "All Simples").
     * Null when no discard leads to such a hand any more.
     */
    fun targetDiscard(game: Game, p: Int, family: String): TargetAdvice? {
        val st = game.state
        val pl = st.players[p]
        var best: Pair<Int, HandPlan>? = null
        var overall: HandPlan? = null
        for (o in Analysis.discardOptions(game, p)) {
            val c = pl.counts().also { it[o.tile]-- }
            val plans = Planner.plans(game, p, c, pl.melds, max = 6)
            plans.firstOrNull()?.let { top ->
                val ov = overall
                if (ov == null || top.needed.size < ov.needed.size || (top.needed.size == ov.needed.size && top.han > ov.han)) overall = top
            }
            val m = plans.filter { it.family == family || family in it.label }
                .minWithOrNull(compareBy<HandPlan>({ it.needed.size }, { -it.chances }, { -it.han })) ?: continue
            val b = best?.second
            if (b == null || m.needed.size < b.needed.size || (m.needed.size == b.needed.size && (m.chances > b.chances || (m.chances == b.chances && m.han > b.han)))) best = o.tile to m
        }
        val (tile, plan) = best ?: return null
        val ov = overall
        val better = ov != null && ov.family != family && (ov.needed.size < plan.needed.size || (ov.needed.size == plan.needed.size && ov.han > plan.han + 1))
        return TargetAdvice(tile, plan, if (better) ov else null)
    }

    class SafetyRow(val tile: Int, val danger: Int, val why: String)

    private fun plural(n: Int, one: String, many: String = one + "s") = if (n == 1) "1 $one" else "$n $many"
    private fun away(s: Int) = if (s <= 0) "ready" else "${plural(s, "tile")} from ready"

    /** Unseen tiles that could join [k] to form a pair or a partial sequence. */
    fun reach(k: Int, unseen: IntArray): Pair<Int, List<Int>> {
        val tiles = ArrayList<Int>()
        if (Tiles.isHonor(k)) {
            if (unseen[k] > 0) tiles.add(k)
        } else {
            val n = Tiles.num(k)
            for (dn in -2..2) {
                val m = n + dn
                if (m in 1..9 && unseen[k + dn] > 0) tiles.add(k + dn)
            }
        }
        return tiles.sumOf { unseen[it] } to tiles
    }

    private fun numbers(ks: List<Int>): String {
        if (ks.isEmpty()) return ""
        val suit = arrayOf("man", "pin", "sou")
        return ks.groupBy { Tiles.suit(it) }.entries.joinToString(", ") { (s, l) ->
            if (s == 3) l.joinToString(", ") { Tiles.name(it) } else l.joinToString("-") { Tiles.num(it).toString() } + " " + suit[s]
        }
    }

    /** How useful a single tile is in this hand, in plain words. */
    fun tileNote(st: GameState, p: Int, k: Int, counts: IntArray, unseen: IntArray): String {
        val name = Tiles.name(k)
        val (r, tiles) = reach(k, unseen)
        if (Tiles.isHonor(k)) {
            val value = Analysis.isValueTile(st, p, k)
            return when {
                counts[k] >= 3 -> "You hold three $name: a finished set."
                counts[k] == 2 -> "A pair of $name: it can be your pair, or a triplet if one more arrives (${unseen[k]} left)."
                value -> "A lone $name. It is a value tile for you, so three of them would be a yaku, but only ${unseen[k]} more ${if (unseen[k] == 1) "is" else "are"} left to draw."
                else -> "A lone $name. Winds and dragons cannot form sequences, so only another $name helps, and only ${unseen[k]} ${if (unseen[k] == 1) "is" else "are"} left."
            }
        }
        val n = Tiles.num(k)
        val partners = (-2..2).filter { it != 0 && n + it in 1..9 && counts[k + it] > 0 }.map { k + it }
        return when {
            counts[k] >= 3 -> "You hold three $name: a finished set."
            counts[k] == 2 -> "A pair of $name: a possible pair or triplet."
            partners.isNotEmpty() -> "$name already works with your ${partners.joinToString(" and ") { Tiles.name(it) }} toward a sequence."
            Tiles.isTerminal(k) -> "A lone $name. A ${if (n == 1) "1 only connects upward (2, 3)" else "9 only connects downward (7, 8)"}: $r unseen tiles could join it (${numbers(tiles)})."
            else -> "A lone $name, but it connects on both sides: $r unseen tiles could join it (${numbers(tiles)})."
        }
    }

    private fun dangerWord(d: Int) = when {
        d == 0 -> "safe"
        d <= 4 -> "fairly safe"
        d <= 8 -> "risky"
        else -> "dangerous"
    }

    /** Why a tile is safe or dangerous against the players in riichi. Empty if nobody is in riichi. */
    fun dangerWhy(st: GameState, viewer: Int, tile: Int, unseen: IntArray, names: List<String>): String {
        val threats = Analysis.threats(st, viewer)
        if (threats.isEmpty()) return ""
        var worst = -1
        var worstWhy = ""
        for (r in threats) {
            val pl = st.players[r]
            val who = names[r]
            fun own(k: Int) = pl.discards.any { it.tile == k }
            fun safe(k: Int) = own(k) || k in pl.safeTiles
            val (d, why) = when {
                own(tile) -> 0 to "$who discarded it already. You can never win on a tile you threw away yourself (furiten), so it is 100% safe against $who."
                tile in pl.safeTiles -> 0 to "Someone discarded it after $who declared riichi and $who did not win on it, so it is 100% safe against $who."
                Tiles.isHonor(tile) -> when (unseen[tile]) {
                    0 -> 1 to "Every other copy is visible, so $who cannot be waiting on it."
                    1 -> 2 to "Only 1 other copy is hidden. Honors can only be waited on as a pair or triplet, so $who is unlikely to need it."
                    else -> (if (unseen[tile] == 2) 4 else 6) to "Honors can only be waited on as a pair or triplet, which makes them safer than number tiles, but ${unseen[tile]} copies are still hidden."
                }
                else -> {
                    val n = Tiles.num(tile)
                    val lo = n > 3 && safe(tile - 3)
                    val hi = n < 7 && safe(tile + 3)
                    val sn = Tiles.name(tile)
                    when (n) {
                        1, 9, 2, 8, 3, 7 -> {
                            val partner = if (n <= 3) tile + 3 else tile - 3
                            val base = when (n) { 1, 9 -> 6; 2, 8 -> 8; else -> 10 }
                            if (lo || hi) (base - 4) to "Suji: ${Tiles.name(partner)} is safe against $who. A two-sided wait that wins on $sn would also win on ${Tiles.name(partner)}, so $who cannot have it. Other waits are still possible."
                            else base to (if (n == 1 || n == 9) "1s and 9s fit fewer waiting shapes than middle tiles, but nothing proves $sn is safe against $who."
                                else "$sn fits several waiting shapes and nothing proves it is safe against $who.")
                        }
                        else -> when {
                            lo && hi -> 3 to "Double suji: ${Tiles.name(tile - 3)} and ${Tiles.name(tile + 3)} are both safe against $who, so no two-sided wait can win on $sn."
                            lo || hi -> 9 to "Only half protected: ${Tiles.name(if (lo) tile - 3 else tile + 3)} is safe against $who, but ${Tiles.name(if (lo) tile + 3 else tile - 3)} is not, so one two-sided wait is still possible."
                            else -> 12 to "4, 5 and 6 fit the most waiting shapes, so $sn is one of the most dangerous tiles against $who."
                        }
                    }
                }
            }
            if (d > worst) { worst = d; worstWhy = why }
        }
        return worstWhy
    }

    /** Every tile the player may discard now, safest first. */
    fun safety(game: Game, p: Int, names: List<String>): List<SafetyRow> {
        val st = game.state
        if (Analysis.threats(st, p).isEmpty()) return emptyList()
        val unseen = Analysis.unseen(st, p)
        return game.legalActions(p).filterIsInstance<Action.Discard>().map { it.tile }.distinct()
            .map { SafetyRow(it, Analysis.danger(st, p, it, unseen), dangerWhy(st, p, it, unseen, names)) }
            .sortedWith(compareBy({ it.danger }, { it.tile }))
    }

    /**
     * Compares the recommended discard with the next best alternatives.
     * Returns the rows and a one-paragraph summary of why the recommendation wins.
     */
    fun compare(game: Game, p: Int, recommended: Int, names: List<String>): Pair<List<DiscardRow>, String> {
        val st = game.state
        val options = Analysis.discardOptions(game, p)
        if (options.isEmpty()) return emptyList<DiscardRow>() to ""
        val counts = st.players[p].counts()
        val unseen = Analysis.unseen(st, p)
        val threats = Analysis.threats(st, p)
        val folding = Analysis.shouldFold(st, p, options.first().shanten)
        val rec = options.firstOrNull { it.tile == recommended } ?: options.first()
        val alts = options.filter { it.tile != rec.tile }
        val hidden = unseen.sum().coerceAtLeast(1)
        fun row(o: DiscardOption, isRec: Boolean): DiscardRow {
            val parts = ArrayList<String>()
            if (isRec) parts.add("Suggested.")
            else when {
                o.shanten > rec.shanten -> parts.add("Breaks up your hand: you would be ${away(o.shanten)} instead of ${away(rec.shanten)}.")
                o.ukeire < rec.ukeire -> parts.add("Keeps ${o.ukeire} useful tiles instead of ${rec.ukeire}.")
                else -> parts.add("Keeps your hand about as strong.")
            }
            parts.add(tileNote(st, p, o.tile, counts, unseen))
            if (threats.isNotEmpty()) parts.add("Against the riichi it is ${dangerWord(o.danger)}.")
            return DiscardRow(o.tile, o.shanten, o.ukeire, reach(o.tile, unseen).first, o.danger, isRec, parts.joinToString(" "),
                o.ukeire.toDouble() / hidden, options.indexOf(o) + 1)
        }
        val rows = listOf(row(rec, true)) + alts.map { row(it, false) }

        val summary = StringBuilder()
        val rName = Tiles.name(rec.tile)
        val (rReach, _) = reach(rec.tile, unseen)
        if (folding) {
            val worst = alts.maxByOrNull { it.danger }
            summary.append("You are defending, so safety matters more than hand shape. $rName is ${dangerWord(rec.danger)}")
            if (worst != null && worst.danger > rec.danger) summary.append(", while ${Tiles.name(worst.tile)} would be ${dangerWord(worst.danger)}")
            summary.append(". ")
            summary.append(dangerWhy(st, p, rec.tile, unseen, names))
        } else {
            val numberAlt = alts.firstOrNull { !Tiles.isHonor(it.tile) && counts[it.tile] == 1 }
            val honorAlt = alts.firstOrNull { Tiles.isHonor(it.tile) && counts[it.tile] == 1 }
            when {
                Tiles.isHonor(rec.tile) && counts[rec.tile] == 1 && numberAlt != null -> {
                    val (aReach, _) = reach(numberAlt.tile, unseen)
                    summary.append("Why throw the $rName before a far-off number tile like ${Tiles.name(numberAlt.tile)}? ")
                    summary.append("A lone honor can only ever be helped by another copy of itself (${unseen[rec.tile]} left), and it can never be part of a sequence. ")
                    summary.append("${Tiles.name(numberAlt.tile)} can be joined by $aReach unseen tiles, so keeping it gives you more ways to improve.")
                    if (Analysis.isValueTile(st, p, rec.tile)) summary.append(" (The $rName is a value tile for you, so a triplet of it would be a yaku. That is a reason to hold it for a turn or two, but alone it rarely pays off.)")
                }
                Tiles.isTerminal(rec.tile) && numberAlt != null && !Tiles.isTerminal(numberAlt.tile) -> {
                    val (aReach, _) = reach(numberAlt.tile, unseen)
                    summary.append("End tiles connect on one side only: $rName can be joined by $rReach unseen tiles, ${Tiles.name(numberAlt.tile)} by $aReach. Keep the tile with more connections.")
                }
                !Tiles.isHonor(rec.tile) && honorAlt != null && Analysis.isValueTile(st, p, honorAlt.tile) && rec.shanten <= honorAlt.shanten ->
                    summary.append("Usually lone honors go first, but your ${Tiles.name(honorAlt.tile)} is a value tile: three of them would give an open-able yaku, so it is worth holding a little longer than $rName.")
                alts.isNotEmpty() && alts[0].shanten > rec.shanten ->
                    summary.append("Every other choice would break a useful part of your hand. $rName is the only tile your hand does not need.")
                alts.isNotEmpty() && alts[0].ukeire < rec.ukeire ->
                    summary.append("After discarding $rName, ${rec.ukeire} unseen tiles would improve your hand. The next best choice, ${Tiles.name(alts[0].tile)}, leaves ${alts[0].ukeire}. More useful tiles means you improve sooner.")
                else ->
                    summary.append("Several discards are about equally good here; $rName is the least useful tile in your hand.")
            }
            if (threats.isNotEmpty()) summary.append(" Against the riichi, $rName is ${dangerWord(rec.danger)}.")
        }
        return rows to summary.toString()
    }

    /** What a computer player is doing right now. Only meaningful on its own turn. */
    fun aiMode(game: Game, p: Int, level: Difficulty): Mode {
        val st = game.state
        if (st.players[p].riichi) return Mode.RIICHI
        if (level == Difficulty.EASY) return Mode.ATTACK
        val best = Analysis.discardOptions(game, p).firstOrNull()?.shanten ?: return Mode.ATTACK
        return if (Analysis.shouldFold(st, p, best)) Mode.DEFEND else Mode.ATTACK
    }

    /** Line for the log when a computer player changes its approach, or null. */
    fun aiModeNote(prev: Mode, now: Mode, st: GameState, p: Int, names: List<String>): String? {
        val threat = Analysis.threats(st, p).joinToString(" and ") { names[it] }
        return when {
            prev == now || now == Mode.RIICHI -> null
            now == Mode.DEFEND -> "Strategy change: ${names[p]} has given up on this hand and is now discarding tiles that are safe against $threat. Folding like this is normal when a hand is far from ready."
            prev == Mode.DEFEND -> "Strategy change: ${names[p]} is attacking again, so their hand is probably close to ready."
            else -> null
        }
    }

    /** Line for the player when the suggested approach changes between turns, or null. */
    fun modeChangeNote(prev: Mode, now: Mode, st: GameState, p: Int, shanten: Int, names: List<String>): String? {
        val threats = Analysis.threats(st, p)
        val who = threats.joinToString(" and ") { names[it] }
        return when {
            prev == now -> null
            now == Mode.DEFEND -> "Change of plan: stop building your hand and play safe. $who declared riichi while you are still ${away(shanten)}. Your chance of winning first is small, and paying for $who's hand would cost a lot."
            prev == Mode.DEFEND && threats.isEmpty() -> "Change of plan: the danger has passed, so go back to building your hand."
            prev == Mode.DEFEND -> "Change of plan: you are now ${away(shanten)}, close enough to push for the win despite the riichi. Prefer safer tiles when two discards are about equal."
            now == Mode.RIICHI -> null
            else -> null
        }
    }

    fun targetChangeNote(old: String, new: String): String =
        "Change of plan: your best hand is now $new instead of $old. The tiles you drew fit it better."
}

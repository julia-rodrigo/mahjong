package mahjong.engine

/** Advice for heading toward a goal the player picked themselves. */
class GoalAdvice(
    /** The discard that best keeps the goal alive (null when nothing to discard right now). */
    val tile: Int?,
    /** A finished hand of that kind the player could reach, if the planner found one. */
    val plan: HandPlan?,
    /** A clearly easier or better hand, when there is one. */
    val bestOverall: HandPlan?,
    /** What to do and why, in plain words. */
    val text: String,
)

object Goals {
    /** Everything the player can choose as a goal. */
    val all: List<String> by lazy { listOf(Focus.KAN, Focus.RINSHAN) + Yaku.entries.map { it.english } }

    private val luck = mapOf(
        Yaku.HAITEI to "drawing the very last tile of the wall", Yaku.HOUTEI to "winning on the very last discard",
        Yaku.CHANKAN to "someone adding a fourth tile to a pon that you are waiting on", Yaku.TENHOU to "the dealer's first draw completing the hand",
        Yaku.CHIIHOU to "your first draw completing the hand", Yaku.IPPATSU to "winning within one turn of riichi",
        Yaku.DOUBLE_RIICHI to "declaring riichi on your very first discard",
    )

    fun describe(goal: String): String = when (goal) {
        Focus.KAN -> "Make four of a kind and declare kan."
        Focus.RINSHAN -> "Declare a kan, then win on the replacement tile."
        else -> Yaku.entries.firstOrNull { it.english == goal }?.desc ?: ""
    }

    /** Goals that are built from pairs, triplets and quads rather than runs. */
    private val SAME_KIND = setOf(
        Focus.KAN, Focus.RINSHAN, Yaku.TOITOI.english, Yaku.SANANKOU.english, Yaku.SUUANKOU.english,
        Yaku.SANKANTSU.english, Yaku.SUUKANTSU.english, Yaku.RINSHAN.english,
    )

    /**
     * How well a freshly dealt hand suits [goal] (higher is better). Used to shuffle in favour of a goal:
     * for kan and rinshan kaihou it rewards triplets and pairs, for colour hands tiles of one suit, and so on.
     */
    fun dealScore(goal: String, st: GameState, p: Int): Int {
        val c = st.players[p].counts()
        val tiles13 = c.copyOf().also { a -> val d = st.players[p].drawn; if (d >= 0) a[d]-- }
        val far = runCatching { Shanten.shanten(tiles13, 0) }.getOrDefault(6)
        var v = -far * 3
        when {
            goal in SAME_KIND -> for (k in 0 until Tiles.KINDS) v += when {
                c[k] >= 4 -> 14
                c[k] == 3 -> 8
                c[k] == 2 -> 3
                else -> 0
            }
            goal == Yaku.CHIITOITSU.english -> v += 4 * (0 until Tiles.KINDS).count { c[it] >= 2 } - Shanten.chiitoi(tiles13)
            else -> {
                var fit = 0
                for (k in 0 until Tiles.KINDS) if (c[k] > 0 && fits(goal, k, c, st, p) == true) fit += c[k]
                v += fit * 2
            }
        }
        return v
    }

    /** Does tile [k] help toward [goal], given the hand [c]? Null when the goal has no simple tile rule. */
    private fun fits(goal: String, k: Int, c: IntArray, st: GameState, p: Int): Boolean? {
        val suitCounts = IntArray(3).also { a -> for (t in 0 until 27) a[t / 9] += c[t] }
        val main = suitCounts.indices.maxBy { suitCounts[it] }
        fun near19(t: Int) = t < 27 && (Tiles.num(t) <= 3 || Tiles.num(t) >= 7)
        return when (goal) {
            Yaku.TANYAO.english -> Tiles.isSimple(k)
            Yaku.HONITSU.english -> Tiles.isHonor(k) || k / 9 == main
            Yaku.CHINITSU.english, Yaku.CHUUREN.english -> k < 27 && k / 9 == main
            Yaku.CHIITOITSU.english -> c[k] >= 2
            Yaku.TOITOI.english, Yaku.SANANKOU.english, Yaku.SUUANKOU.english, Yaku.SANKANTSU.english -> c[k] >= 2
            Yaku.YAKUHAI_WHITE.english -> k == Tiles.WHITE
            Yaku.YAKUHAI_GREEN.english -> k == Tiles.GREEN
            Yaku.YAKUHAI_RED.english -> k == Tiles.RED
            Yaku.SEAT_WIND.english -> k == st.seatWind(p)
            Yaku.ROUND_WIND.english -> k == st.roundWindTile
            Yaku.SHOUSANGEN.english, Yaku.DAISANGEN.english -> Tiles.isDragon(k)
            Yaku.SHOUSUUSHII.english, Yaku.DAISUUSHII.english -> Tiles.isWind(k)
            Yaku.TSUUIISOU.english -> Tiles.isHonor(k)
            Yaku.CHANTA.english -> Tiles.isHonor(k) || near19(k)
            Yaku.JUNCHAN.english -> near19(k)
            Yaku.HONROUTOU.english -> Tiles.isYaochuu(k)
            Yaku.CHINROUTOU.english -> Tiles.isTerminal(k)
            Yaku.KOKUSHI.english -> Tiles.isYaochuu(k)
            Yaku.RYUUIISOU.english -> k in setOf(19, 20, 21, 23, 25, Tiles.GREEN)
            else -> null
        }
    }

    /** Advice for the player's own goal. Works on the player's turn; otherwise only explains. */
    fun advise(game: Game, p: Int, goal: String): GoalAdvice {
        val a = adviseRaw(game, p, goal)
        val st = game.state
        val myTurn = st.phase == Phase.DISCARD && st.turn == p
        if (!myTurn || a.tile == null || a.text.contains("discard ${Tiles.name(a.tile)}")) return a
        return GoalAdvice(a.tile, a.plan, a.bestOverall, a.text + " Discard ${Tiles.name(a.tile)} (blue outline).")
    }

    private fun adviseRaw(game: Game, p: Int, goal: String): GoalAdvice {
        val st = game.state
        val pl = st.players[p]
        val c = pl.counts()
        val myTurn = st.phase == Phase.DISCARD && st.turn == p
        val options = if (myTurn) Analysis.discardOptions(game, p) else emptyList()
        val unseen = Analysis.unseen(st, p)

        // Kan and Rinshan: keep the tile with the most copies.
        if (goal == Focus.KAN || goal == Focus.RINSHAN) {
            val kanDone = pl.melds.any { it.isKan }
            if (kanDone && goal == Focus.KAN) return GoalAdvice(options.firstOrNull()?.tile, null, null, "Goal reached: you made a kan! Now just play for the best hand.")
            val cand = (0 until Tiles.KINDS).filter { c[it] >= 2 || pl.melds.any { m -> m.type == MeldType.PON && m.kind == it } }
                .maxWithOrNull(compareBy({ c[it] + (if (pl.melds.any { m -> m.type == MeldType.PON && m.kind == it }) 3 else 0) }, { unseen[it] }))
            if (kanDone) return GoalAdvice(options.firstOrNull()?.tile, null, null,
                "Your kan is made. Rinshan Kaihou happens when the replacement tile after a kan wins, so the next chance comes with another kan. Keep building a ready hand.")
            if (cand == null) {
                return GoalAdvice(options.firstOrNull()?.tile, null, null,
                    "You have no pair yet. A kan needs four of one tile, so keep any pair you make. For now, play your best discard.")
            }
            val have = c[cand] + (if (pl.melds.any { it.type == MeldType.PON && it.kind == cand }) 3 else 0)
            val keepTile = options.firstOrNull { it.tile != cand }?.tile
            val text = when {
                have >= 4 -> "You have four ${Tiles.name(cand)}: press Kan!"
                have == 3 -> "Keep your three ${Tiles.name(cand)}. ${unseen[cand]} copy left. When it comes, press Kan" + (if (goal == Focus.RINSHAN) " and hope the replacement tile wins." else ".")
                else -> "Keep your pair of ${Tiles.name(cand)} and hope for two more (${unseen[cand]} left). You could also pon one when someone discards it, then add the fourth for a kan."
            }
            return GoalAdvice(keepTile, null, null, text)
        }

        val y = Yaku.entries.firstOrNull { it.english == goal }
        if (y != null && y in luck) {
            return GoalAdvice(options.firstOrNull()?.tile, null, null,
                "${y.english} depends on luck: ${luck[y]}. You can't build toward it, but you can be ready for it: keep your hand closed, get ready fast and declare riichi.")
        }
        if (y == Yaku.RIICHI || y == Yaku.MENZEN_TSUMO) {
            return GoalAdvice(options.firstOrNull()?.tile, null, null,
                if (pl.isClosed) "Keep your hand closed (don't call chi or pon) and play the most efficient discards. Declare riichi as soon as you are ready."
                else "Your hand is open, so ${y.english} is no longer possible this hand.")
        }
        if (!myTurn) {
            return GoalAdvice(null, null, null, "Goal: $goal. ${describe(goal)} Advice comes on your turn.")
        }
        // A reachable plan of this kind?
        val planned = runCatching { Coach.targetDiscard(game, p, goal) }.getOrNull()
        if (planned != null) {
            val need = planned.plan.needed.distinct().joinToString(", ") { Tiles.name(it) }
            return GoalAdvice(planned.tile, planned.plan, planned.bestOverall,
                "To keep heading for $goal, discard ${Tiles.name(planned.tile)} (blue outline). You would still need $need.")
        }
        // Far away: steer with a simple tile rule.
        val bad = options.filter { fits(goal, it.tile, c, st, p) == false }
        if (bad.isNotEmpty()) {
            val pick = bad.first()
            return GoalAdvice(pick.tile, null, null,
                "$goal is still far away. ${Tiles.name(pick.tile)} doesn't fit it, so discard that first. Keep collecting tiles that do: ${describe(goal)}")
        }
        return GoalAdvice(options.firstOrNull()?.tile, null, null,
            "$goal is still far away, and every tile you hold could still help. Play the most efficient discard and keep an eye out: ${describe(goal)}")
    }
}

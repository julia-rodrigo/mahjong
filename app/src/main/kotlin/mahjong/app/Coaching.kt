package mahjong.app

import mahjong.engine.Action
import mahjong.engine.Analysis
import mahjong.engine.Coach
import mahjong.engine.Game
import mahjong.engine.HandPlan
import mahjong.engine.Phase
import mahjong.engine.Planner
import mahjong.engine.Shanten
import mahjong.engine.Tutor
import mahjong.engine.Reader
import mahjong.engine.WaitValue

/** Everything the tutor panel shows beyond the basic advice. */
class CoachInfo(
    val plans: List<HandPlan>,
    val rows: List<Coach.DiscardRow>,
    val summary: String,
    val safety: List<Coach.SafetyRow>,
    val mode: Coach.Mode,
    val shanten: Int,
    /** Danger of each tile kind in the hand (0..12), or null when nobody is in riichi. */
    val danger: Map<Int, Int>?,
    /** What the hand would be worth on each winning tile, when it is (or will be) ready. */
    val values: List<WaitValue>,
    /** Advice for reaching the hand the player chose, if any. */
    val target: mahjong.engine.GoalAdvice? = null,
) {
    companion object {
        fun compute(g: Game, target: String? = null): CoachInfo {
            val st = g.state
            val pl = st.players[HUMAN]
            val adv = Tutor.advise(g, HUMAN, PLAYER_NAMES)
            val rec = adv?.recommended
            val counts = pl.counts()
            val myTurn = st.phase == Phase.DISCARD && st.turn == HUMAN
            val recTile = when (rec) {
                is Action.Discard -> rec.tile
                is Action.Riichi -> rec.tile
                else -> -1
            }
            if (myTurn && recTile >= 0) counts[recTile]--
            val shanten = Shanten.shanten(counts, pl.melds.size)
            val handOk = counts.sum() + pl.melds.size * 3 == 13
            val plans = if (!pl.riichi && handOk && rec != Action.Tsumo) Planner.plans(g, HUMAN, counts, pl.melds) else emptyList()
            val (rows, summary) = if (myTurn && !pl.riichi && recTile >= 0) Coach.compare(g, HUMAN, recTile, PLAYER_NAMES) else (emptyList<Coach.DiscardRow>() to "")
            val safety = if (myTurn) Coach.safety(g, HUMAN, PLAYER_NAMES) else emptyList()
            val folding = myTurn && Analysis.shouldFold(st, HUMAN, Analysis.discardOptions(g, HUMAN).firstOrNull()?.shanten ?: 0)
            val mode = when {
                pl.riichi || rec is Action.Riichi -> Coach.Mode.RIICHI
                folding -> Coach.Mode.DEFEND
                else -> Coach.Mode.ATTACK
            }
            val danger = if (Analysis.threats(st, HUMAN).isEmpty()) null else {
                val unseen = Analysis.unseen(st, HUMAN)
                pl.hand.distinct().associateWith { Analysis.danger(st, HUMAN, it, unseen) }
            }
            val values = if (shanten == 0 && handOk) Reader.waitValues(g, HUMAN, counts, pl.melds) else emptyList()
            val tAdvice = if (target != null && !pl.riichi) runCatching { mahjong.engine.Goals.advise(g, HUMAN, target) }.getOrNull() else null
            return CoachInfo(plans, rows, summary, safety, mode, shanten, danger, values, tAdvice)
        }
    }
}

/** The player's hand as it is now: its parts, how far from ready, and hands it could become. */
class HandNow(
    val breakdown: mahjong.engine.Breakdown,
    val shanten: Int,
    val plans: List<HandPlan>,
    val tiles: Int,
    /** Winning tiles when the 13-tile hand is ready. */
    val waits: List<Int> = emptyList(),
    /** On your turn (14 tiles): each discard that leaves you ready, with the tiles you would then wait on. */
    val readyDiscards: Map<Int, List<Int>> = emptyMap(),
    /** True when you could not win by ron because of furiten. */
    val furiten: Boolean = false,
    /** Unseen copies of each tile kind, from your point of view. */
    val unseen: IntArray = IntArray(0),
) {
    companion object {
        fun compute(g: Game): HandNow {
            val pl = g.state.players[HUMAN]
            val counts = pl.counts()
            val b = mahjong.engine.HandBreakdown.of(counts, pl.melds.size)
            val sh = Shanten.shanten(counts, pl.melds.size)
            val handSize = pl.hand.size + pl.melds.size * 3
            // With 13 tiles plan from the hand as it is; with 14 the tutor's plans (after the best discard) are used instead.
            val plans = if (handSize == 13 && !pl.riichi) Planner.plans(g, HUMAN, counts, pl.melds) else emptyList()
            val waits = if (handSize == 13 && sh == 0) Shanten.waits(counts, pl.melds.size) else emptyList()
            val readyDiscards = if (handSize == 14) {
                counts.indices.filter { counts[it] > 0 }.mapNotNull { k ->
                    val c = counts.copyOf().also { it[k]-- }
                    val w = Shanten.waits(c, pl.melds.size)
                    if (w.isEmpty()) null else k to w
                }.toMap()
            } else emptyMap()
            val furiten = waits.isNotEmpty() && runCatching { g.isFuriten(HUMAN, waits) }.getOrDefault(false)
            return HandNow(b, sh, plans, handSize, waits, readyDiscards, furiten, Analysis.unseen(g.state, HUMAN))
        }
    }
}

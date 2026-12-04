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
    /** On your turn: what your hand would be worth after each possible discard. */
    val worths: Map<Int, DiscardWorth> = emptyMap(),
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
            val worths = if (myTurn && !pl.riichi) runCatching { DiscardWorth.all(g) }.getOrDefault(emptyMap()) else emptyMap()
            return CoachInfo(plans, rows, summary, safety, mode, shanten, danger, values, tAdvice, worths)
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
    /** What your hand is worth: shown under your tiles, updated after every move. */
    val value: HandWorth? = null,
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
            val worth = runCatching { HandWorth.of(g, counts, sh, handSize, plans, readyDiscards) }.getOrNull()
            return HandNow(b, sh, plans, handSize, waits, readyDiscards, furiten, Analysis.unseen(g.state, HUMAN), worth)
        }
    }
}

/**
 * What the player's hand is worth in points right now.
 * [points] is what you would receive (the most likely way of winning), [detail] says where it comes from.
 */
class HandWorth(
    val title: String,
    /** The base value: what the hand pays the plain way (the cheapest winning tile, or the closest plan). */
    val points: Int?,
    val detail: String,
    val sure: Boolean,
    val recipe: PointsRecipe? = null,
    /** The full potential: the best it could pay (best winning tile, self-draw, a bigger plan). Null when it's the same as the base. */
    val full: Int? = null,
    val fullDetail: String = "",
    val fullRecipe: PointsRecipe? = null,
    /** Extra ways to push the value up, e.g. "Riichi would add 1 han". */
    val extras: List<String> = emptyList(),
) {
    companion object {
        private fun ceil100(x: Int) = (x + 99) / 100 * 100

        /** Rough ron value of a hand of [han] han (30 fu assumed below mangan). */
        fun estimate(han: Int, dealer: Boolean): Int {
            val base = mahjong.engine.ScoreMath.base(han, 30).base
            return ceil100(base * if (dealer) 6 else 4)
        }

        /** Ways to add value on top of the hand itself. */
        private fun extrasFor(pl: mahjong.engine.PlayerState, riichiCounted: Boolean, doraShown: Int): List<String> = buildList {
            val closed = pl.melds.all { it.type == mahjong.engine.MeldType.CLOSED_KAN }
            if (closed && !pl.riichi && !riichiCounted) add("Riichi: +1 han, and a chance at ura dora when you win")
            if (pl.riichi || riichiCounted) add("Ura dora: when a riichi hand wins, extra bonus tiles are turned over (+1 han each one you hold)")
            if (closed) add("Tsumo (self-draw) with a closed hand: +1 han")
            if (doraShown > 0) add("Drawing a dora tile and keeping it: +1 han each")
        }

        fun of(g: Game, counts: IntArray, sh: Int, handSize: Int, plans: List<HandPlan>, readyDiscards: Map<Int, List<Int>>): HandWorth? {
            val st = g.state
            val pl = st.players[HUMAN]
            val dealer = st.dealer == HUMAN
            fun range(xs: List<Int>) = if (xs.isEmpty()) "" else if (xs.min() == xs.max()) fmt(xs.min()) else "${fmt(xs.min())}–${fmt(xs.max())}"
            // A complete hand: what winning right now pays.
            if (handSize == 14 && sh < 0 && pl.drawn >= 0) {
                val c13 = counts.copyOf().also { it[pl.drawn]-- }
                val v = Reader.waitValues(g, HUMAN, c13, pl.melds).firstOrNull { it.tile == pl.drawn }
                if (v?.tsumo != null && !v.withRiichi) {
                    val sc = runCatching { mahjong.engine.Scorer.evaluate(counts, pl.melds, g.context(HUMAN, pl.drawn, true)) }.getOrNull()
                    return HandWorth("Win now (Tsumo)", v.tsumo, v.desc, true, sc?.let { PointsRecipe.exact(it, dealer, true, false) })
                }
                if (v != null) return HandWorth("Complete, but no yaku", null, "This shape has no yaku, so it cannot win (riichi would have given it one).", true)
            }
            // Ready with 13 tiles: the value of each winning tile.
            if (handSize == 13 && sh == 0) {
                val vals = Reader.waitValues(g, HUMAN, counts, pl.melds)
                val rons = vals.mapNotNull { it.ron }
                val tsus = vals.mapNotNull { it.tsumo }
                if (rons.isEmpty() && tsus.isEmpty()) return HandWorth("Ready, but no yaku", null, "You cannot win yet: declare riichi or change the hand to get a yaku.", true)
                val winning = vals.filter { it.ron != null || it.tsumo != null }
                val best = winning.maxBy { it.ron ?: it.tsumo ?: 0 }
                val cheap = winning.minBy { it.ron ?: it.tsumo ?: 0 }
                val needRiichi = vals.any { it.withRiichi } && !pl.riichi
                val bestAll = winning.maxOf { maxOf(it.ron ?: 0, it.tsumo ?: 0) }
                val base = cheap.ron ?: cheap.tsumo
                return HandWorth(
                    "If you win" + if (needRiichi) " (after riichi)" else "",
                    base,
                    (if (cheap.ron != null) "Ron" else "Tsumo") + " on ${mahjong.engine.Tiles.name(cheap.tile)} · " + cheap.desc,
                    true,
                    PointsRecipe.forWait(g, counts, pl.melds, cheap.tile, dealer),
                    full = bestAll.takeIf { base == null || it > base },
                    fullDetail = (if (rons.isNotEmpty()) "Ron ${range(rons)}" else "") + (if (tsus.isNotEmpty()) (if (rons.isNotEmpty()) " · " else "") + "Tsumo ${range(tsus)}" else "") +
                        " · best: ${mahjong.engine.Tiles.name(best.tile)}, " + best.desc,
                    fullRecipe = PointsRecipe.forWait(g, counts, pl.melds, best.tile, dealer),
                    extras = extrasFor(pl, needRiichi, st.revealedDora.size),
                )
            }
            // On your turn, one discard from ready: what the best ready discard is worth.
            if (handSize == 14 && readyDiscards.isNotEmpty()) {
                // Base: the discard whose cheapest winning tile pays most. Full: the best wait of any ready discard.
                var bestTile = -1; var bestVal: WaitValue? = null
                var baseTile = -1; var baseVal: WaitValue? = null
                for (k in readyDiscards.keys) {
                    val c = counts.copyOf().also { it[k]-- }
                    val vs = Reader.waitValues(g, HUMAN, c, pl.melds).filter { (it.ron ?: it.tsumo) != null }
                    for (v in vs) if (v.ron ?: v.tsumo!! > (bestVal?.let { it.ron ?: it.tsumo } ?: -1)) { bestVal = v; bestTile = k }
                    val low = vs.minByOrNull { it.ron ?: it.tsumo!! } ?: continue
                    if (low.ron ?: low.tsumo!! > (baseVal?.let { it.ron ?: it.tsumo } ?: -1)) { baseVal = low; baseTile = k }
                }
                val bv = bestVal ?: return HandWorth("One discard from ready", null, "No discard gives a hand with a yaku yet: riichi would give it one.", false)
                val lv = baseVal ?: bv
                if (baseVal == null) baseTile = bestTile
                val basePts = lv.ron ?: lv.tsumo
                val bestPts = bv.ron ?: bv.tsumo
                return HandWorth("Discard ${mahjong.engine.Tiles.name(baseTile)} → ready, worth", basePts,
                    (if (lv.withRiichi) "with riichi · " else "") + "${if (lv.ron != null) "Ron" else "Tsumo"} on ${mahjong.engine.Tiles.name(lv.tile)} · " + lv.desc, true,
                    PointsRecipe.forWait(g, counts.copyOf().also { it[baseTile]-- }, pl.melds, lv.tile, dealer),
                    full = bestPts.takeIf { basePts == null || (it ?: 0) > basePts },
                    fullDetail = "Discard ${mahjong.engine.Tiles.name(bestTile)}, then win on ${mahjong.engine.Tiles.name(bv.tile)} · " + (if (bv.withRiichi) "with riichi · " else "") + bv.desc,
                    fullRecipe = PointsRecipe.forWait(g, counts.copyOf().also { it[bestTile]-- }, pl.melds, bv.tile, dealer),
                    extras = extrasFor(pl, bv.withRiichi, st.revealedDora.size),
                )
            }
            // Not ready: the closest winning hand, estimated.
            val plan = plans.firstOrNull() ?: run {
                if (handSize != 14) return null
                val k = counts.indices.filter { counts[it] > 0 }.minByOrNull { k ->
                    Shanten.shanten(counts.copyOf().also { it[k]-- }, pl.melds.size)
                } ?: return null
                Planner.plans(g, HUMAN, counts.copyOf().also { it[k]-- }, pl.melds, 1).firstOrNull()
            } ?: return null
            val away = plan.needed.size
            val closed = pl.melds.all { it.type == mahjong.engine.MeldType.CLOSED_KAN }
            // The full potential: the plan worth the most, even if it needs more tiles.
            val big = plans.maxByOrNull { it.han }?.takeIf { it.han > plan.han }
            val top = big ?: plan
            // On top of that: riichi (if not already counted) and a self-draw, for a closed hand.
            val addRiichi = closed && !pl.riichi && !top.needsRiichi
            val fullHan = top.han + (if (addRiichi) 1 else 0) + (if (closed) 1 else 0)
            val fullPts = estimate(fullHan, dealer)
            val fullText = buildString {
                append("${top.label} (${top.han} han)")
                if (addRiichi) append(" + Riichi")
                if (closed) append(" + Tsumo")
                append(" = $fullHan han")
                if (big != null) append(" · ${big.needed.size} more tile${if (big.needed.size == 1) "" else "s"} to win")
            }
            return HandWorth(
                "Closest win worth",
                estimate(plan.han, dealer),
                "${plan.label}${if (plan.needsRiichi) " (with riichi)" else ""} · ${plan.han} han · $away more tile${if (away == 1) "" else "s"} to win",
                false,
                PointsRecipe.estimate(plan, dealer, closed),
                full = fullPts.takeIf { it > estimate(plan.han, dealer) },
                fullDetail = fullText,
                fullRecipe = if (fullHan == top.han) PointsRecipe.estimate(top, dealer, closed) else null,
                extras = extrasFor(pl, plan.needsRiichi, st.revealedDora.size),
            )
        }
    }
}

/** What the hand is worth after discarding [tile]: exact when it leaves you ready, estimated otherwise. */
class DiscardWorth(val tile: Int, val points: Int?, val exact: Boolean, val label: String, val away: Int, val recipe: PointsRecipe? = null) {
    /** "≈ 8,000 pts", "3,900 pts" or "no yaku". */
    val text: String get() = points?.let { (if (exact) "" else "≈ ") + fmt(it) + " pts" } ?: "no yaku"

    companion object {
        /** For each tile you could discard now, what the hand would be worth afterwards. */
        fun all(g: Game): Map<Int, DiscardWorth> {
            val st = g.state
            val pl = st.players[HUMAN]
            val counts = pl.counts()
            if (counts.sum() + pl.melds.size * 3 != 14) return emptyMap()
            val dealer = st.dealer == HUMAN
            val out = LinkedHashMap<Int, DiscardWorth>()
            for (k in counts.indices) {
                if (counts[k] == 0) continue
                val c = counts.copyOf().also { it[k]-- }
                val sh = Shanten.shanten(c, pl.melds.size)
                out[k] = if (sh == 0) {
                    val vals = Reader.waitValues(g, HUMAN, c, pl.melds)
                    val best = vals.filter { (it.ron ?: it.tsumo) != null }.maxByOrNull { it.ron ?: it.tsumo ?: 0 }
                    DiscardWorth(k, best?.let { it.ron ?: it.tsumo }, true, best?.desc ?: "no yaku", 0, best?.let { PointsRecipe.forWait(g, c, pl.melds, it.tile, dealer) })
                } else {
                    val plan = Planner.plans(g, HUMAN, c, pl.melds, 1).firstOrNull()
                    DiscardWorth(k, plan?.let { HandWorth.estimate(it.han, dealer) }, false, plan?.label ?: "", sh,
                        plan?.let { PointsRecipe.estimate(it, dealer, pl.melds.all { m -> m.type == mahjong.engine.MeldType.CLOSED_KAN }) })
                }
            }
            return out
        }
    }
}

/**
 * How a number of points is formed, step by step: han from each yaku and bonus tile, fu,
 * basic points, then the payment for a dealer or non-dealer, rounded up.
 */
class PointsRecipe(
    /** The han: one line per yaku and bonus tile, e.g. "Riichi" to "1 han". */
    val han: List<Pair<String, String>>,
    /** The fu: one line per part, or a note when it is assumed. */
    val fu: List<Pair<String, String>>,
    /** From han and fu to the final points, in plain words. */
    val steps: List<String>,
    val total: Int,
    val exact: Boolean,
    val note: String? = null,
) {
    companion object {
        private fun up100(x: Int) = (x + 99) / 100 * 100

        /** From basic points to what you receive. */
        private fun payment(base: Int, dealer: Boolean, tsumo: Boolean): Pair<List<String>, Int> {
            val out = ArrayList<String>()
            return if (!tsumo) {
                val m = if (dealer) 6 else 4
                val raw = base * m
                out.add("Ron (someone discards your tile): they pay basic × $m${if (dealer) " (you are the dealer)" else ""} = ${fmt(base)} × $m = ${fmt(raw)}")
                if (up100(raw) != raw) out.add("Rounded up to the next 100: ${fmt(up100(raw))}")
                out to up100(raw)
            } else if (dealer) {
                val each = up100(base * 2)
                out.add("Tsumo as the dealer: every other player pays basic × 2 = ${fmt(base * 2)} → ${fmt(each)} each")
                out.add("Three players × ${fmt(each)} = ${fmt(each * 3)}")
                out to each * 3
            } else {
                val d = up100(base * 2); val o = up100(base)
                out.add("Tsumo: the dealer pays basic × 2 = ${fmt(d)}, the other two pay basic × 1 = ${fmt(o)} each (rounded up to 100)")
                out.add("${fmt(d)} + ${fmt(o)} + ${fmt(o)} = ${fmt(d + 2 * o)}")
                out to d + 2 * o
            }
        }

        private fun baseSteps(han: Int, fu: Int, yakuman: Int = 0): Pair<List<String>, Int> {
            val out = ArrayList<String>()
            if (yakuman > 0) { out.add("Yakuman: basic points are fixed at 8,000${if (yakuman > 1) " × $yakuman" else ""}"); return out to 8000 * yakuman }
            val hv = mahjong.engine.ScoreMath.base(han, fu)
            if (hv.limit.isNotEmpty() && (han >= 5 || hv.base == 2000 && fu * (1 shl (han + 2)) >= 2000)) {
                if (han < 5) out.add("fu × 2^(han+2) = $fu × ${1 shl (han + 2)} = ${fmt(fu * (1 shl (han + 2)))}, which is over 2,000")
                out.add("$han han is ${hv.limit}: basic points are fixed at ${fmt(hv.base)}")
            } else out.add("Basic points = fu × 2^(han + 2) = $fu × 2^${han + 2} = $fu × ${1 shl (han + 2)} = ${fmt(hv.base)}")
            return out to hv.base
        }

        /** The exact recipe of a scored hand. */
        fun exact(s: mahjong.engine.Score, dealer: Boolean, tsumo: Boolean, withRiichi: Boolean): PointsRecipe {
            val han = s.yaku.map { it.yaku.english to if (s.yakumanCount > 0 && it.han >= 13) "yakuman" else "${it.han} han" }.toMutableList()
            if (s.dora > 0) han.add("Dora (bonus tiles) × ${s.dora}" to "${s.dora} han")
            if (s.uraDora > 0) han.add("Ura-dora × ${s.uraDora}" to "${s.uraDora} han")
            han.add("Total" to if (s.yakumanCount > 0) "yakuman" else "${s.han} han")
            val fu = s.fuItems.map { it.label to "${it.fu} fu" }.toMutableList()
            if (s.yakumanCount == 0) fu.add("Total, rounded up to 10" to "${s.fu} fu")
            val steps = ArrayList<String>()
            val (b1, base) = baseSteps(s.han, s.fu, s.yakumanCount)
            steps.addAll(b1)
            val (p, total) = payment(base, dealer, tsumo)
            steps.addAll(p)
            return PointsRecipe(han, if (s.han >= 5 || s.yakumanCount > 0) emptyList() else fu, steps, total, true,
                if (withRiichi) "Counts riichi: you need to declare it for this hand to score." else null)
        }

        /** Exact recipe for winning on [w] with the 13 tiles [counts]. */
        fun forWait(g: Game, counts: IntArray, melds: List<mahjong.engine.Meld>, w: Int, dealer: Boolean): PointsRecipe? {
            val ws = Reader.waitScore(g, HUMAN, counts, melds, w) ?: return null
            return exact(ws.score, dealer, ws.tsumo, ws.withRiichi)
        }

        /** Estimated recipe for a hand that is not ready yet: the yaku of the planned hand, 30 fu assumed. */
        fun estimate(plan: HandPlan, dealer: Boolean, closed: Boolean): PointsRecipe {
            val han = ArrayList<Pair<String, String>>()
            var sum = 0
            if (plan.needsRiichi) { han.add("Riichi (declared when ready)" to "1 han"); sum += 1 }
            for (y in plan.yaku) {
                val h = if (closed) y.han else maxOf(y.openHan, 0)
                han.add(y.english to "$h han"); sum += h
            }
            val dora = plan.han - sum
            if (dora > 0) han.add("Dora (bonus tiles) × $dora" to "$dora han")
            han.add("Total" to "${plan.han} han")
            val fu = listOf("Typical hand (the real fu depends on the final shape and how you win)" to "30 fu")
            val (b1, base) = baseSteps(plan.han, 30)
            val (p, total) = payment(base, dealer, false)
            return PointsRecipe(han, if (plan.han >= 5) emptyList() else fu, b1 + p, total, false,
                "An estimate: your hand is not ready yet. It assumes you complete ${plan.label} with the tiles still needed.")
        }
    }
}

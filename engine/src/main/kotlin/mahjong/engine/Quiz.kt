package mahjong.engine

import kotlin.random.Random

/** Quick-quiz questions for practising. */
sealed class QuizQuestion

/** "Which tile completes this hand?" */
class WaitQuestion(
    val hand: List<Int>,
    val options: List<Int>,
    val answer: Int,
    /** Every tile that completes the hand. */
    val waits: List<Int>,
    /** For each winning tile, the finished hand split into sets and the pair. */
    val completions: Map<Int, List<List<Int>>>,
) : QuizQuestion()

/** "Which yaku does this hand have?" */
class YakuQuestion(val example: ExampleHand, val options: List<Yaku>, val correct: Set<Yaku>) : QuizQuestion()

/** "Which tile should you discard?" */
class DiscardQuestion(
    val hand: List<Int>,
    val drawn: Int,
    val options: List<Int>,
    val answer: Int,
    val summary: String,
    val rows: List<Coach.DiscardRow>,
    val status: String,
) : QuizQuestion()

object QuizMaker {
    enum class Kind { MIXED, WAITS, YAKU, DISCARD }

    fun make(kind: Kind, rng: Random): QuizQuestion = when (kind) {
        Kind.WAITS -> waits(rng)
        Kind.YAKU -> yaku(rng)
        Kind.DISCARD -> discard(rng)
        Kind.MIXED -> make(listOf(Kind.WAITS, Kind.YAKU, Kind.DISCARD).random(rng), rng)
    }

    /** A random finished hand of four sets and a pair, sometimes all in one suit to make the waits trickier. */
    private fun randomComplete(rng: Random): IntArray {
        while (true) {
            val c = IntArray(Tiles.KINDS)
            val oneSuit = if (rng.nextInt(100) < 35) rng.nextInt(3) else -1
            var ok = true
            repeat(4) {
                if (rng.nextInt(100) < 70) {
                    val s = if (oneSuit >= 0) oneSuit else rng.nextInt(3)
                    val b = s * 9 + rng.nextInt(7)
                    for (k in b..b + 2) c[k]++
                } else {
                    val k = if (oneSuit >= 0) oneSuit * 9 + rng.nextInt(9) else rng.nextInt(Tiles.KINDS)
                    c[k] += 3
                }
            }
            val pk = if (oneSuit >= 0) oneSuit * 9 + rng.nextInt(9) else rng.nextInt(Tiles.KINDS)
            c[pk] += 2
            for (k in c) if (k > 4) ok = false
            if (ok) return c
        }
    }

    private fun groupsOf(c: IntArray): List<List<Int>> {
        val d = HandDivider.divide(c).firstOrNull() ?: return emptyList()
        return d.groups.map { g -> if (g.seq) listOf(g.kind, g.kind + 1, g.kind + 2) else List(3) { g.kind } } + listOf(listOf(d.pair, d.pair))
    }

    fun waits(rng: Random): WaitQuestion {
        while (true) {
            val full = randomComplete(rng)
            val tiles = (0 until Tiles.KINDS).flatMap { k -> List(full[k]) { k } }
            val c = full.copyOf()
            c[tiles.random(rng)]--
            val waits = Shanten.waits(c, 0)
            if (waits.isEmpty()) continue
            val answer = waits.random(rng)
            // Distractors: tiles near the waits that do not win, so the question needs real thought.
            val near = waits.flatMap { w -> if (w < 27) (-3..3).map { w + it }.filter { it / 9 == w / 9 && it in 0 until 27 } else listOf(w) }
            val pool = (near + c.indices.filter { c[it] > 0 }).distinct().filter { it !in waits && c[it] < 4 }.shuffled(rng)
            val extra = (0 until Tiles.KINDS).filter { it !in waits && it !in pool && c[it] < 4 }.shuffled(rng)
            val distract = (pool + extra).take(3)
            if (distract.size < 3) continue
            val completions = waits.associateWith { w -> groupsOf(c.copyOf().also { it[w]++ }) }
            return WaitQuestion((0 until Tiles.KINDS).flatMap { k -> List(c[k]) { k } }, (distract + answer).shuffled(rng), answer, waits, completions)
        }
    }

    fun yaku(rng: Random): YakuQuestion {
        val e = Examples.everything.random(rng)
        val correct = e.score()!!.yaku.map { it.yaku }.toSet()
        val main = if (e.focus in correct) e.focus else correct.random(rng)
        val wrong = Yaku.entries.filter { it !in correct && it != Yaku.DOUBLE_RIICHI }.shuffled(rng).take(3)
        return YakuQuestion(e, (wrong + main).shuffled(rng), correct)
    }

    fun discard(rng: Random): DiscardQuestion {
        val names = listOf("You", "Right", "Across", "Left")
        while (true) {
            val g = Game.create(GameConfig(), rng)
            val st = g.state
            st.callsMade = true // avoid first-turn special cases
            val p = st.dealer
            val opts = Analysis.discardOptions(g, p)
            if (opts.size < 4) continue
            val best = opts[0]
            if (opts[1].shanten == best.shanten && opts[1].ukeire == best.ukeire) continue // no clear single answer
            val worse = opts.filter { it.shanten > best.shanten || it.ukeire * 10 < best.ukeire * 8 }.shuffled(rng).take(3)
            if (worse.size < 3) continue
            val (rows, summary) = Coach.compare(g, p, best.tile, names)
            val pl = st.players[p]
            val status = if (best.shanten <= 0) "After the best discard the hand is ready." else "After the best discard the hand is ${best.shanten} tile${if (best.shanten == 1) "" else "s"} from ready, with ${best.ukeire} useful tiles."
            return DiscardQuestion(pl.hand.dropLast(1).sorted(), pl.drawn, (worse.map { it.tile } + best.tile).shuffled(rng), best.tile, summary, rows, status)
        }
    }
}

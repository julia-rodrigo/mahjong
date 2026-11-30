package mahjong.engine

import kotlin.random.Random

/** One possible discard in the solo drill, graded. */
class DrillOption(val tile: Int, val shanten: Int, val useful: Int, val improving: List<Int>, val rank: Int)

/** Feedback on a discard the player made. */
class DrillFeedback(val chosen: DrillOption, val best: DrillOption, val all: List<DrillOption>, val isBest: Boolean, val text: String)

/**
 * Solo practice: just you and the wall. Draw, discard, and try to finish a hand within [maxDraws] draws.
 * Every discard is compared with the best one.
 */
class SoloDrill(seed: Long = System.nanoTime(), val maxDraws: Int = 18) {
    private val rng = Random(seed)
    private val wall: MutableList<Int> = (0 until 136).map { it / 4 }.shuffled(rng).toMutableList()
    val hand = mutableListOf<Int>()
    var drawn = -1
        private set
    val discards = mutableListOf<Int>()
    var draws = 0
        private set
    var riichi = false
        private set
    var won: Score? = null
        private set
    var over = false
        private set
    var graded = 0
        private set
    var bestCount = 0
        private set
    var last: DrillFeedback? = null
        private set

    private val state = GameState() // only used for value-tile checks (you sit East, East round)

    init {
        repeat(13) { hand.add(wall.removeAt(wall.size - 1)) }
        hand.sort()
        draw()
    }

    fun counts(): IntArray = Tiles.counts(hand)

    /** Copies of each tile you cannot see (only your hand and your own discards are visible). */
    fun unseen(): IntArray {
        val u = IntArray(Tiles.KINDS) { 4 }
        for (t in hand) u[t]--
        for (t in discards) u[t]--
        return u
    }

    private fun draw() {
        if (draws >= maxDraws || wall.isEmpty()) { over = true; drawn = -1; return }
        val t = wall.removeAt(wall.size - 1)
        hand.sort()
        hand.add(t)
        drawn = t
        draws++
        val c = counts()
        if (Shanten.isComplete(c, 0)) {
            won = Scorer.evaluate(c, emptyList(), WinContext(t, true, Tiles.EAST, Tiles.EAST, riichi = riichi))
            if (won != null) over = true
        }
    }

    /** How far the 13 tiles (without the drawn one) are from ready. */
    fun shantenNow(): Int = Shanten.shanten(counts(), 0)

    /** Every distinct discard, best first. Tiles of equal value share a rank. */
    fun options(): List<DrillOption> {
        val u = unseen()
        val c = counts()
        val raw = hand.distinct().map { t ->
            c[t]--
            val sh = Shanten.shanten(c, 0)
            val imp = ArrayList<Int>()
            for (k in 0 until Tiles.KINDS) {
                if (u[k] == 0 || c[k] >= 4) continue
                c[k]++
                if (Shanten.shanten(c, 0) < sh) imp.add(k)
                c[k]--
            }
            c[t]++
            Triple(t, sh, imp)
        }.sortedWith(compareBy({ it.second }, { -it.third.sumOf { k -> u[k] } }, { it.first }))
        var rank = 0
        var prev: Pair<Int, Int>? = null
        return raw.mapIndexed { i, (t, sh, imp) ->
            val useful = imp.sumOf { u[it] }
            if (prev != sh to useful) { rank = i + 1; prev = sh to useful }
            DrillOption(t, sh, useful, imp, rank)
        }
    }

    /** Discards that would leave you ready (and so could be riichi). */
    fun riichiTiles(): List<Int> = if (riichi) emptyList() else options().filter { it.shanten == 0 }.map { it.tile }

    /** The tiles that would complete the 13-tile hand after discarding [tile]. */
    fun waitsAfter(tile: Int): List<Int> = Shanten.waits(counts().also { it[tile]-- }, 0)

    fun discard(tile: Int, declareRiichi: Boolean = false) {
        if (over || tile !in hand) return
        if (riichi && tile != drawn) return
        val opts = options()
        val chosen = opts.first { it.tile == tile }
        val best = opts.first()
        if (!riichi) {
            graded++
            val isBest = chosen.rank == 1
            if (isBest) bestCount++
            val u = unseen()
            val name = Tiles.name(tile)
            val away = { s: Int -> if (s == 0) "ready" else "$s tile${if (s == 1) "" else "s"} from ready" }
            val text = if (isBest) {
                "Best choice! After discarding $name you are ${away(chosen.shanten)}, and ${chosen.useful} unseen tiles would help you. " +
                    Coach.tileNote(state, 0, tile, counts(), u)
            } else {
                "Ranked #${chosen.rank} of ${opts.size} choices. " + when {
                    chosen.shanten > best.shanten -> "Discarding $name breaks up your hand: you are ${away(chosen.shanten)} instead of ${away(best.shanten)}. "
                    else -> "It keeps ${chosen.useful} useful tiles, but ${Tiles.name(best.tile)} would have kept ${best.useful}. "
                } + "The best discard was ${Tiles.name(best.tile)}: " + Coach.tileNote(state, 0, best.tile, counts(), u)
            }
            last = DrillFeedback(chosen, best, opts, isBest, text)
        }
        if (declareRiichi && chosen.shanten == 0) riichi = true
        hand.remove(tile)
        discards.add(tile)
        drawn = -1
        hand.sort()
        draw()
    }
}

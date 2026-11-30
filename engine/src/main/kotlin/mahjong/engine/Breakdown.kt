package mahjong.engine

/** How a hand looks right now: finished sets, the pair, almost-finished shapes and loose tiles. */
class Breakdown(
    val sets: List<List<Int>>,
    val pair: List<Int>?,
    /** Two-tile shapes and the tiles that would finish them. */
    val partials: List<Pair<List<Int>, List<Int>>>,
    val loose: List<Int>,
)

object HandBreakdown {
    private class Part(val sets: List<List<Int>>, val pairs: List<List<Int>>, val partials: List<Pair<List<Int>, List<Int>>>, val loose: List<Int>)

    /** Every useful way to split one suit (or the honors), keyed by (sets, partials, pairs). */
    private fun group(counts: IntArray, from: Int, to: Int, honors: Boolean): Collection<Part> {
        val c = counts.copyOf()
        val best = LinkedHashMap<String, Part>()
        val sets = ArrayList<List<Int>>()
        val pairs = ArrayList<List<Int>>()
        val partials = ArrayList<Pair<List<Int>, List<Int>>>()
        val loose = ArrayList<Int>()
        var nodes = 0
        fun suitOk(k: Int) = !honors && k < to && (k - from) / 9 == 0
        fun rec(start: Int) {
            if (++nodes > 20000) return
            var k = start
            while (k < to && c[k] == 0) k++
            if (k == to) {
                val key = "${sets.size}/${partials.size}/${minOf(pairs.size, 2)}"
                if (key !in best) best[key] = Part(sets.toList(), pairs.toList(), partials.toList(), loose.toList())
                return
            }
            if (c[k] >= 3) { c[k] -= 3; sets.add(List(3) { k }); rec(k); sets.removeAt(sets.size - 1); c[k] += 3 }
            if (!honors && suitOk(k + 2) && c[k + 1] > 0 && c[k + 2] > 0) {
                c[k]--; c[k + 1]--; c[k + 2]--; sets.add(listOf(k, k + 1, k + 2)); rec(k); sets.removeAt(sets.size - 1); c[k]++; c[k + 1]++; c[k + 2]++
            }
            if (c[k] >= 2) { c[k] -= 2; pairs.add(listOf(k, k)); rec(k); pairs.removeAt(pairs.size - 1); c[k] += 2 }
            if (!honors && suitOk(k + 1) && c[k + 1] > 0) {
                val n = k - from + 1
                val want = listOfNotNull(if (n > 1) k - 1 else null, if (n + 1 < 9) k + 2 else null)
                c[k]--; c[k + 1]--; partials.add(listOf(k, k + 1) to want); rec(k); partials.removeAt(partials.size - 1); c[k]++; c[k + 1]++
            }
            if (!honors && suitOk(k + 2) && c[k + 2] > 0) {
                c[k]--; c[k + 2]--; partials.add(listOf(k, k + 2) to listOf(k + 1)); rec(k); partials.removeAt(partials.size - 1); c[k]++; c[k + 2]++
            }
            c[k]--; loose.add(k); rec(k); loose.removeAt(loose.size - 1); c[k]++
        }
        rec(from)
        return best.values
    }

    fun of(counts: IntArray, meldCount: Int): Breakdown {
        val groups = listOf(group(counts, 0, 9, false), group(counts, 9, 18, false), group(counts, 18, 27, false), group(counts, 27, 34, true))
        var best: Breakdown? = null
        var bestScore = Int.MIN_VALUE
        val slots = 4 - meldCount
        for (a in groups[0]) for (b in groups[1]) for (c in groups[2]) for (d in groups[3]) {
            val parts = listOf(a, b, c, d)
            val sets = parts.flatMap { it.sets }
            val pairs = parts.flatMap { it.pairs }
            val partials = parts.flatMap { it.partials }
            val loose = parts.flatMap { it.loose }
            val head = pairs.firstOrNull()
            // Extra pairs act as partial sets waiting for a third copy.
            val allPartials = partials + pairs.drop(1).map { it to listOf(it[0]) }
            val s = minOf(sets.size, slots)
            val p = minOf(allPartials.size, slots - s)
            val score = (2 * s + p + (if (head != null) 1 else 0)) * 100 + sets.size * 10 - loose.size
            if (score > bestScore) {
                bestScore = score
                best = Breakdown(sets, head, allPartials, loose)
            }
        }
        return best ?: Breakdown(emptyList(), null, emptyList(), (0 until Tiles.KINDS).flatMap { k -> List(counts[k]) { k } })
    }
}

package mahjong.engine

/** How a hand looks right now: finished sets, the pair, almost-finished shapes and loose tiles. */
class Breakdown(
    val sets: List<List<Int>>,
    val pair: List<Int>?,
    /** Two-tile shapes and the tiles that would finish them. */
    val partials: List<Pair<List<Int>, List<Int>>>,
    val loose: List<Int>,
    /** When the hand is one tile from winning: the tiles that win with this way of grouping it. */
    val wins: List<Int> = emptyList(),
    /** Grouped as Seven Pairs: every pair is a finished part (no sets). */
    val pairs7: List<List<Int>> = emptyList(),
) {
    val sevenPairs: Boolean get() = pairs7.isNotEmpty()
    /** Same tiles in the same groups, whatever the order. */
    val signature: String get() = listOf(sets.map { it.sorted().joinToString(",") }.sorted().joinToString("|"), pair?.joinToString(",") ?: "",
        partials.map { it.first.sorted().joinToString(",") }.sorted().joinToString("|"), loose.sorted().joinToString(","), pairs7.size.toString()).joinToString("/")
}

object HandBreakdown {
    private class Part(val sets: List<List<Int>>, val pairs: List<List<Int>>, val partials: List<Pair<List<Int>, List<Int>>>, val loose: List<Int>)

    /** Every useful way to split one suit (or the honors), keyed by (sets, partials, pairs). */
    private fun group(counts: IntArray, from: Int, to: Int, honors: Boolean): Collection<Part> = groupAll(counts, from, to, honors).values.map { it.first() }

    /** Like [group], but up to 4 different splits for each (sets, partials, pairs) count. */
    private fun groupAll(counts: IntArray, from: Int, to: Int, honors: Boolean): Map<String, List<Part>> {
        val c = counts.copyOf()
        val best = LinkedHashMap<String, MutableList<Part>>()
        val seen = HashSet<String>()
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
                val list = best.getOrPut(key) { ArrayList() }
                if (list.size < 4) {
                    val sig = key + ":" + sets.map { it.joinToString(",") }.sorted() + pairs.map { it.joinToString(",") }.sorted() + partials.map { it.first.joinToString(",") }.sorted()
                    if (seen.add(sig)) list.add(Part(sets.toList(), pairs.toList(), partials.toList(), loose.toList()))
                }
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
        return best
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

    /**
     * Every sensible way to group the hand (up to [max]), best first. One tile from winning, each way lists the
     * tiles that win with it: 3-3-3-1 man can be a set + a lone 1 (wins on 1-man) or a pair + 1-3 (wins on 2-man).
     */
    fun ways(counts: IntArray, meldCount: Int, max: Int = 6): List<Breakdown> {
        val std = standardWays(counts, meldCount, max)
        val sp = sevenPairsWay(counts, meldCount) ?: return std
        // Seven Pairs goes first when it is at least as close to winning as the usual shape.
        val first = Shanten.chiitoi(counts) <= Shanten.regular(counts, meldCount)
        return (if (first) listOf(sp) + std else std + sp).take(max + 1)
    }

    /** With 4 or more pairs and no calls: the hand as Seven Pairs, with the pairs as finished parts. */
    fun sevenPairsWay(counts: IntArray, meldCount: Int): Breakdown? {
        if (meldCount > 0) return null
        val kinds = (0 until Tiles.KINDS).filter { counts[it] >= 2 }
        if (kinds.size < 4) return null
        val pairs = kinds.take(7).map { listOf(it, it) }
        val loose = ArrayList<Int>()
        for (k in 0 until Tiles.KINDS) repeat(counts[k] - (if (pairs.any { it[0] == k }) 2 else 0)) { loose.add(k) }
        val ready = counts.sum() == 13 && Shanten.chiitoi(counts) == 0
        val wins = if (ready) loose.distinct().filter { counts[it] == 1 } else emptyList()
        return Breakdown(emptyList(), null, emptyList(), loose, wins, pairs)
    }

    private fun standardWays(counts: IntArray, meldCount: Int, max: Int): List<Breakdown> {
        val total = counts.sum() + meldCount * 3
        if (total == 13 && Shanten.shanten(counts, meldCount) == 0) {
            val r = readyWays(counts, meldCount)
            if (r.isNotEmpty()) return r.take(max)
        }
        val keyed = listOf(groupAll(counts, 0, 9, false), groupAll(counts, 9, 18, false), groupAll(counts, 18, 27, false), groupAll(counts, 27, 34, true))
        val slots = 4 - meldCount
        fun score(parts: List<Part>): Int {
            val sets = parts.sumOf { it.sets.size }
            val pairs = parts.sumOf { it.pairs.size }
            val partials = parts.sumOf { it.partials.size } + maxOf(pairs - 1, 0)
            val loose = parts.sumOf { it.loose.size }
            val s = minOf(sets, slots)
            val p = minOf(partials, slots - s)
            return (2 * s + p + (if (pairs > 0) 1 else 0)) * 100 + sets * 10 - loose
        }
        // Score each combination of counts once (all variants with the same counts score the same).
        val reps = keyed.map { m -> m.entries.map { it.key to it.value.first() } }
        var bestScore = Int.MIN_VALUE
        val bestKeys = ArrayList<List<String>>()
        for (a in reps[0]) for (b in reps[1]) for (c in reps[2]) for (d in reps[3]) {
            val sc = score(listOf(a.second, b.second, c.second, d.second))
            if (sc > bestScore) { bestScore = sc; bestKeys.clear() }
            if (sc == bestScore && bestKeys.size < 12) bestKeys.add(listOf(a.first, b.first, c.first, d.first))
        }
        val out = LinkedHashMap<String, Breakdown>()
        for (keys in bestKeys) {
            val lists = keys.mapIndexed { i, k -> keyed[i].getValue(k) }
            for (a in lists[0]) for (b in lists[1]) for (c in lists[2]) for (d in lists[3]) {
                if (out.size >= max) break
                val parts = listOf(a, b, c, d)
                val pairs = parts.flatMap { it.pairs }
                val bd = Breakdown(parts.flatMap { it.sets }, pairs.firstOrNull(), parts.flatMap { it.partials } + pairs.drop(1).map { it to listOf(it[0]) }, parts.flatMap { it.loose })
                out.putIfAbsent(bd.signature, bd)
            }
        }
        return out.values.toList().ifEmpty { listOf(of(counts, meldCount)) }
    }

    /** One tile from winning: each winning tile, taken back out of each finished arrangement, shows a way to group the hand. */
    private fun readyWays(counts: IntArray, meldCount: Int): List<Breakdown> {
        val byKey = LinkedHashMap<String, Breakdown>()
        val wins = LinkedHashMap<String, MutableSet<Int>>()
        for (w in Shanten.waits(counts.copyOf(), meldCount)) {
            val c = counts.copyOf().also { it[w]++ }
            for (div in HandDivider.divide(c)) {
                if (div.groups.size != 4 - meldCount) continue
                val groups = div.groups.map { g -> if (g.seq) listOf(g.kind, g.kind + 1, g.kind + 2) else List(3) { g.kind } }
                val options = ArrayList<Breakdown>()
                // waiting on the pair: a lone tile
                if (div.pair == w) options.add(Breakdown(groups, null, listOf(listOf(w) to listOf(w)), emptyList()))
                groups.forEachIndexed { i, g ->
                    if (w !in g) return@forEachIndexed
                    val rest = g.toMutableList().also { it.remove(w) }
                    options.add(Breakdown(groups.filterIndexed { j, _ -> j != i }, listOf(div.pair, div.pair), listOf(rest to listOf(w)), emptyList()))
                }
                for (o in options) {
                    byKey.putIfAbsent(o.signature, o)
                    wins.getOrPut(o.signature) { LinkedHashSet() }.add(w)
                }
            }
        }
        return byKey.map { (k, b) ->
            val ws = wins.getValue(k).sorted()
            Breakdown(b.sets, b.pair, b.partials.map { it.first to ws }, b.loose, ws)
        }.sortedByDescending { it.wins.size }
    }
}

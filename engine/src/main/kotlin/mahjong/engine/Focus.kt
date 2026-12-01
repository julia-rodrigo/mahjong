package mahjong.engine

import kotlin.random.Random

/**
 * Focus training: deals hands that are close to a chosen kind of winning hand, with the missing tiles
 * arriving within the player's next few draws, so the player can practise building it.
 */
object Focus {
    const val RINSHAN = "Rinshan Kaihou (win after a kan)"
    const val KAN = "Make a kan"

    /** Everything that can be practised: Rinshan, kan, then the yaku that come from the hand's shape. */
    val options: List<String> by lazy {
        val situational = setOf(
            Yaku.DOUBLE_RIICHI, Yaku.IPPATSU, Yaku.HAITEI, Yaku.HOUTEI, Yaku.CHANKAN, Yaku.TENHOU, Yaku.CHIIHOU,
            Yaku.RINSHAN, Yaku.MENZEN_TSUMO, Yaku.SUUKANTSU,
        )
        listOf(RINSHAN, KAN) + Yaku.entries.filter { it !in situational }.map { it.english }
    }

    fun example(name: String): ExampleHand? = when (name) {
        RINSHAN, KAN -> Examples.forYaku(Yaku.RINSHAN)
        else -> Yaku.entries.firstOrNull { it.english == name }?.let { Examples.forYaku(it) }
    }

    /** The plan family the tutor should steer toward for this focus (a yaku name). */
    fun family(name: String): String? = when (name) {
        RINSHAN, KAN -> null
        else -> name
    }

    /** The tile the player should make a kan with, for the kan focuses. */
    fun kanTile(name: String): Int? = if (name == RINSHAN || name == KAN) example(name)?.meldList?.firstOrNull { it.isKan }?.kind else null

    /** Short coaching steps for the focus. */
    fun steps(name: String): List<String> = when (name) {
        RINSHAN -> listOf(
            "You start with three of a kind. Keep all three!",
            "When the fourth copy arrives, press Kan. A concealed kan keeps your hand closed.",
            "You then draw a replacement tile from the dead wall. If it completes your hand, press Tsumo: that is Rinshan Kaihou.",
        )
        KAN -> listOf(
            "You start with three of a kind. Keep all three!",
            "When the fourth copy arrives, press Kan, then draw your replacement tile.",
            "A kan counts as one set, adds fu (points) and reveals a new dora indicator.",
        )
        else -> listOf(
            "Your starting hand is already close to $name.",
            "Follow the blue outline: it keeps you heading for this hand.",
            "The tiles you still need will arrive in your next few draws.",
        )
    }

    /**
     * A full 136-tile order for [Game.startHand] that sets seat 0 up for the focus, or null.
     * Order: 4 rinshan, 5 dora indicators, 5 ura indicators, then the 122-tile live wall (drawn from the end).
     */
    fun preset(st: GameState, rng: Random): List<Int>? {
        val name = st.focus ?: return null
        val e = example(name) ?: return null
        val kan = kanTile(name)
        // the finished hand, with called sets turned into concealed tiles
        val target = (e.concealed + e.winTile + e.meldList.flatMap { it.tiles }).toMutableList()
        val missing = ArrayList<Int>()
        missing.add(e.winTile); target.remove(e.winTile)
        if (kan != null) { missing.add(kan); target.remove(kan) }
        else {
            val other = target.shuffled(rng).first()
            missing.add(other); target.remove(other)
        }
        // remaining multiset
        val pool = IntArray(Tiles.KINDS) { 4 }
        for (t in target + missing) pool[t]--
        if (pool.any { it < 0 }) return null
        fun take(filter: (Int) -> Boolean = { true }): Int {
            val choices = (0 until Tiles.KINDS).filter { pool[it] > 0 && filter(it) }
            val k = if (choices.isNotEmpty()) choices.random(rng) else (0 until Tiles.KINDS).first { pool[it] > 0 }
            pool[k]--
            return k
        }
        val targetKinds = (target + missing).toSet()
        val start = target.toMutableList()
        while (start.size < 13) start.add(take { it !in targetKinds })
        while (start.size > 13) { val x = start.removeAt(start.size - 1); pool[x]++ }

        val order = run {
            val o = ArrayList<Int>()
            var q = st.dealer
            repeat(st.active.size) { o.add(q); q = st.nextActive(q) }
            o
        }
        val a = order.size
        val me = order.indexOf(0)
        if (me < 0) return null
        val w = arrayOfNulls<Int>(122)
        // hands are taken 13 at a time from the end of the wall, in turn order from the dealer
        for ((i, seat) in order.withIndex()) {
            for (j in 0 until 13) {
                val idx = 121 - 13 * i - j
                w[idx] = if (seat == 0) start[j] else take()
            }
        }
        // draws continue from the end; the player's j-th draw is overall draw me + j*a
        fun myDraw(j: Int) = 121 - 13 * a - (me + j * a)
        val rinshan = arrayOfNulls<Int>(4)
        when (name) {
            RINSHAN -> { w[myDraw(1)] = missing[1]; rinshan[3] = missing[0] }
            KAN -> { w[myDraw(1)] = missing[1]; w[myDraw(3)] = missing[0] }
            else -> { w[myDraw(1)] = missing[1]; w[myDraw(3)] = missing[0] }
        }
        for (i in 0 until 4) if (rinshan[i] == null) rinshan[i] = take()
        val dead = List(10) { take() }
        for (i in w.indices) if (w[i] == null) w[i] = take()
        return rinshan.map { it!! } + dead + w.map { it!! }
    }
}

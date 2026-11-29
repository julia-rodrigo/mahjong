package mahjong.engine

import kotlin.test.Test
import kotlin.test.assertTrue

class ExamplesTest {
    @Test fun everyExampleIsAValidWinWithItsYaku() {
        for (e in Examples.all) {
            val s = e.score()
            assertTrue(s != null, "${e.title}: not a valid win")
            assertTrue(s.yaku.any { it.yaku == e.focus }, "${e.title}: expected ${e.focus}, got ${s.yaku.map { it.yaku }}")
            assertTrue(e.points() > 0)
            assertTrue(e.explanation().size >= 3, "${e.title}: explanation")
            assertTrue(e.concealed.size + e.meldList.size * 3 == 13, "${e.title}: tile count")
        }
        val mangan = Examples.all.first { it.title.startsWith("Dealer mangan") }
        assertTrue(mangan.points() == 12000, "dealer mangan pays ${mangan.points()}")
        assertTrue(Examples.ofHour(0) === Examples.all[0] && Examples.minutesLeft(0) == 60)
    }
}

class YakuExamplesTest {
    @Test fun everyYakuHasAWorkingExample() {
        for (y in Yaku.entries) {
            val e = Examples.forYaku(y)
            assertTrue(e != null, "no example for $y")
            val s = e.score()
            assertTrue(s != null && s.yaku.any { it.yaku == y }, "$y example scores ${s?.yaku?.map { it.yaku }}")
            assertTrue(e.concealed.size + e.meldList.size * 3 == 13, "$y: tile count")
        }
        val r = Examples.forYaku(Yaku.RINSHAN)!!.score()!!
        assertTrue(r.yaku.map { it.yaku }.containsAll(listOf(Yaku.RINSHAN, Yaku.MENZEN_TSUMO)), r.yaku.toString())
    }
}

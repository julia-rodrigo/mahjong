package mahjong.engine

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuizTest {
    @Test fun waitQuestionsAreSound() {
        val rng = Random(1)
        repeat(300) {
            val q = QuizMaker.waits(rng)
            assertEquals(13, q.hand.size)
            assertEquals(4, q.options.distinct().size)
            assertTrue(q.answer in q.waits && q.options.count { it in q.waits } == 1)
            for (w in q.waits) assertEquals(14, q.completions[w]!!.flatten().size)
        }
    }

    @Test fun yakuQuestionsHaveExactlyOneRightAnswer() {
        val rng = Random(2)
        repeat(200) {
            val q = QuizMaker.yaku(rng)
            assertEquals(1, q.options.count { it in q.correct })
            assertEquals(4, q.options.distinct().size)
        }
    }

    @Test fun discardQuestionsHaveAClearBest() {
        val rng = Random(3)
        repeat(60) {
            val q = QuizMaker.discard(rng)
            assertEquals(4, q.options.distinct().size)
            assertTrue(q.answer in q.options && q.summary.isNotBlank())
            assertEquals(13, q.hand.size)
        }
    }
}

package mahjong.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** One day of play. */
@Serializable
class DayStat(
    var hands: Int = 0,
    var won: Int = 0,
    /** Points you gained from your wins. */
    var points: Int = 0,
    var seconds: Int = 0,
    var games: Int = 0,
    var dealtIn: Int = 0,
)

/** Everything the progress screen and the roadmap need, kept on the phone. */
@Serializable
class ProgressData(
    val days: MutableMap<String, DayStat> = mutableMapOf(),
    /** Right answers per quiz kind: "wait", "yaku", "discard". */
    val quiz: MutableMap<String, Int> = mutableMapOf(),
    var drills: Int = 0,
    var gamesFinished: Int = 0,
    var riichiWins: Int = 0,
    var openWins: Int = 0,
    var scoringOpened: Boolean = false,
    var bestStreak: Int = 0,
    /** "game start time:hand serial" of the last hand counted, so undo and redo don't count a hand twice. */
    var lastHandKey: String = "",
    var lastGameKey: String = "",
)

class ProgressStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    val data: ProgressData = runCatching { json.decodeFromString(ProgressData.serializer(), file.readText()) }.getOrDefault(ProgressData())

    /** Bumped on every change, so the screen redraws. */
    var rev by mutableIntStateOf(0)
        private set

    fun update(scope: CoroutineScope, block: ProgressData.() -> Unit) {
        data.block()
        data.bestStreak = maxOf(data.bestStreak, streak())
        rev++
        val text = json.encodeToString(ProgressData.serializer(), data)
        scope.launch(Dispatchers.IO) { runCatching { file.writeText(text) } }
    }

    fun today(): DayStat = data.days.getOrPut(LocalDate.now().toString()) { DayStat() }
    fun day(d: LocalDate): DayStat? = data.days[d.toString()]

    val handsPlayed get() = data.days.values.sumOf { it.hands }
    val handsWon get() = data.days.values.sumOf { it.won }
    val pointsWon get() = data.days.values.sumOf { it.points }
    val gamesPlayed get() = data.days.values.sumOf { it.games }
    val dealtIn get() = data.days.values.sumOf { it.dealtIn }
    val minutes get() = data.days.values.sumOf { it.seconds } / 60
    val daysPlayed get() = data.days.values.count { it.hands > 0 }

    /** Days in a row with at least one hand played, up to today (or yesterday, if you haven't played yet today). */
    fun streak(): Int {
        var d = LocalDate.now()
        if ((day(d)?.hands ?: 0) == 0) d = d.minusDays(1)
        var n = 0
        while ((day(d)?.hands ?: 0) > 0) { n++; d = d.minusDays(1) }
        return n
    }

    companion object {
        /** A short daily session: often beats a long one now and then. */
        const val DAILY_MINUTES = 20
        const val DAILY_HANDS = 8
    }
}

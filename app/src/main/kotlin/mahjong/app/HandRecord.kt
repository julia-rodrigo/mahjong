package mahjong.app

import androidx.compose.runtime.mutableStateListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import mahjong.engine.Action
import mahjong.engine.Analysis
import mahjong.engine.DiscardInfo
import mahjong.engine.Game
import mahjong.engine.Meld
import mahjong.engine.Phase
import mahjong.engine.Planner
import mahjong.engine.Reader
import mahjong.engine.Shanten
import mahjong.engine.Tiles
import mahjong.engine.Tutor
import java.io.File

/** One of the tiles a ready player was waiting for. */
@Serializable
class WaitRec(val tile: Int, val left: Int, val points: Int?, val desc: String)

/** One of your discards, next to what the tutor would have thrown. */
@Serializable
class DiscardReview(
    val tile: Int,
    val pick: Int,
    /** Tiles from ready after your discard / after the tutor's pick. */
    val away: Int,
    val pickAway: Int,
    /** Unseen tiles that would bring you closer, after your discard / after the pick. */
    val useful: Int,
    val pickUseful: Int,
    val why: String,
) {
    /** Same tile, or just as good for your hand. */
    val ok: Boolean get() = tile == pick || (away <= pickAway && useful >= pickUseful - 1)
}

/** Everything about one player at the end of a hand. */
@Serializable
class PlayerRecord(
    val name: String,
    /** 0 = East .. 3 = North. */
    val wind: Int,
    val hand: List<Int>,
    val melds: List<Meld>,
    val discards: List<DiscardInfo>,
    val riichi: Boolean,
    /** Tiles from ready at the end (0 = ready, -1 = won). */
    val away: Int,
    val waits: List<WaitRec>,
    /** What the hand was heading for, e.g. "Riichi + All Simples", and roughly what it would be worth. */
    val plan: String,
    val planPoints: Int?,
    val outcome: String,
    val delta: Int,
    /** The tile the hand won on, or -1. */
    val winTile: Int = -1,
)

/** A whole hand, kept so you can study it later. */
@Serializable
class HandRecord(
    val time: Long,
    val handName: String,
    val title: String,
    val doraIndicators: List<Int>,
    val uraIndicators: List<Int>,
    val players: List<PlayerRecord>,
    val myDiscards: List<DiscardReview>,
    val verdict: String,
    var note: String = "",
) {
    val id: String get() = "$time:$handName"
}

object HandReviewer {
    private fun usefulAndAway(c: IntArray, melds: Int, unseen: IntArray): Pair<Int, Int> {
        val sh = Shanten.shanten(c, melds)
        var n = 0
        for (k in 0 until Tiles.KINDS) {
            if (unseen[k] <= 0 || c[k] >= 4) continue
            c[k]++
            if (Shanten.shanten(c, melds) < sh) n += unseen[k]
            c[k]--
        }
        return sh to n
    }

    /** Your discard of [tile], measured against the tutor's pick at that moment. */
    fun reviewDiscard(g: Game, tile: Int): DiscardReview? = runCatching {
        val st = g.state
        val pl = st.players[0]
        val c = pl.counts()
        if (c.sum() + pl.melds.size * 3 != 14) return null
        val unseen = Analysis.unseen(st, 0)
        val adv = Tutor.advise(g, 0, PLAYER_NAMES) ?: return null
        val pick = when (val r = adv.recommended) { is Action.Discard -> r.tile; is Action.Riichi -> r.tile; else -> tile }
        fun after(k: Int): Pair<Int, Int> { val cc = c.copyOf(); cc[k]--; return usefulAndAway(cc, pl.melds.size, unseen) }
        val (a, u) = after(tile)
        val (pa, pu) = after(pick)
        DiscardReview(tile, pick, a, pa, u, pu, adv.reason.take(240))
    }.getOrNull()

    /** The record of a finished hand: every player's tiles, discards, waits and plan, and your discards reviewed. */
    fun record(g: Game, mine: List<DiscardReview>): HandRecord? {
        val st = g.state
        val r = st.result ?: return null
        if (st.phase != Phase.HAND_END && st.phase != Phase.GAME_END) return null
        val players = st.active.map { p ->
            val pl = st.players[p]
            val win = r.wins.firstOrNull { it.winner == p }
            val hand = (win?.hand ?: pl.hand.let { h -> if ((h.size + pl.melds.size * 3) % 3 == 2 && pl.drawn >= 0) h.toMutableList().also { it.remove(pl.drawn) } else h }).sorted()
            val counts = Tiles.counts(hand)
            val sh = if (win != null) -1 else runCatching { Shanten.shanten(counts, pl.melds.size) }.getOrDefault(8)
            val waits = if (sh == 0) runCatching {
                // Copies that player could not see: still in the wall or in someone else's hand.
                val unseen = Analysis.unseen(st, p)
                Reader.waitValues(g, p, counts, pl.melds).map { w -> WaitRec(w.tile, maxOf(0, unseen[w.tile]), w.ron ?: w.tsumo, w.desc) }
            }.getOrDefault(emptyList()) else emptyList()
            val plan = if (win != null) win.score.yaku.joinToString(" + ") { it.yaku.english }
                else if (waits.isNotEmpty()) waits.maxByOrNull { it.points ?: 0 }!!.desc
                else runCatching { Planner.plans(g, p, counts, pl.melds, 1).firstOrNull() }.getOrNull()?.let { it.label + " (${it.han} han)" }
                    ?: "still far from a winning hand"
            val planPts = win?.deltas?.get(p) ?: waits.mapNotNull { it.points }.maxOrNull()
                ?: runCatching { Planner.plans(g, p, counts, pl.melds, 1).firstOrNull()?.let { HandWorth.estimate(it.han, st.dealer == p) } }.getOrNull()
            val outcome = when {
                win != null -> if (win.loser < 0) "Won by Tsumo" else "Won by Ron from ${SHORT_NAMES[win.loser]}"
                r.wins.any { it.loser == p } -> "Dealt in to " + r.wins.filter { it.loser == p }.joinToString(", ") { SHORT_NAMES[it.winner] }
                r.isDraw && r.tenpai.getOrElse(p) { false } -> "Ready at the draw"
                r.isDraw -> "Not ready at the draw"
                sh == 0 -> "Ready, but someone else won"
                else -> "$sh ${if (sh == 1) "tile" else "tiles"} from ready"
            }
            PlayerRecord(SHORT_NAMES[p], st.seatWind(p) - Tiles.EAST, hand, pl.melds.toList(), pl.discards.map { it.copy() }, pl.riichi,
                sh, waits, plan, planPts, outcome, r.deltas[p], win?.winTile ?: -1)
        }
        val me = players.firstOrNull { it.name == SHORT_NAMES[0] }
        val misses = mine.count { !it.ok }
        val verdict = buildString {
            when {
                me == null -> {}
                me.away < 0 -> append("It worked out: you won (+${fmt(me.delta)}).")
                me.outcome.startsWith("Dealt in") -> append("It didn't work out: you ${me.outcome.lowercase()} (${fmt(me.delta)}).")
                me.away == 0 -> append("You got to ready, but didn't win this time.")
                else -> append("You finished ${me.outcome}.")
            }
            if (mine.isNotEmpty()) append(
                if (misses == 0) " Every discard matched the tutor or was just as good."
                else " $misses of ${mine.size} discards had a better choice: see below."
            )
        }
        val title = r.wins.joinToString(" · ") { w -> "${SHORT_NAMES[w.winner]} ${if (w.loser < 0) "Tsumo" else "Ron"} ${fmt(w.deltas[w.winner])}" }.ifEmpty { "Draw" }
        return HandRecord(System.currentTimeMillis(), st.handName, title, st.revealedDora.toList(), r.uraIndicators, players, mine, verdict)
    }
}

/** The record book: hand reviews you chose to keep. */
class RecordStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val ser = ListSerializer(HandRecord.serializer())
    val items = mutableStateListOf<HandRecord>().also { list -> runCatching { list.addAll(json.decodeFromString(ser, file.readText())) } }

    fun has(r: HandRecord) = items.any { it.id == r.id }
    fun add(r: HandRecord, scope: CoroutineScope) { if (!has(r)) { items.add(0, r); save(scope) } }
    fun remove(r: HandRecord, scope: CoroutineScope) { items.removeAll { it.id == r.id }; save(scope) }
    fun setNote(r: HandRecord, note: String, scope: CoroutineScope) {
        val i = items.indexOfFirst { it.id == r.id }
        if (i >= 0) { items[i].note = note; items[i] = items[i]; save(scope) }
    }

    private fun save(scope: CoroutineScope) {
        val text = json.encodeToString(ser, items.toList())
        scope.launch(Dispatchers.IO) { runCatching { file.writeText(text) } }
    }
}

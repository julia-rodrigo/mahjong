package mahjong.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import mahjong.engine.DiscardInfo
import mahjong.engine.Game
import mahjong.engine.GameEvent
import mahjong.engine.GameState
import mahjong.engine.Meld
import mahjong.engine.MeldType
import mahjong.engine.Phase
import mahjong.engine.Tiles

/** A rectangle in dp, relative to the table's top-left corner. */
data class DpBox(val x: Float, val y: Float, val w: Float, val h: Float)

/** Where one tile sits on the table and which way it lies. */
class Placed(val box: DpBox, val landscape: Boolean, val faceTurn: Int) {
    /** The width parameter TileView needs for this placement. */
    val tileWidth: Float get() = if (landscape) box.h else box.w
}

enum class ItemRole { HAND, DRAWN, MELD }

class StripItem(val kind: Int, val faceDown: Boolean, val at: Placed, val role: ItemRole, val meldIndex: Int = -1, val called: Boolean = false)

/** One tile of a called set, in the owner's left-to-right order. */
class MeldTile(val kind: Int, val faceDown: Boolean, val sideways: Boolean, val stacked: Boolean)

/** Lays out a called set the way it is shown on a real table: the called tile turned sideways toward the player it came from. */
fun meldTiles(m: Meld, owner: Int): List<MeldTile> {
    val k = m.kind
    if (m.type == MeldType.CLOSED_KAN) return listOf(MeldTile(k, true, false, false), MeldTile(k, false, false, false), MeldTile(k, false, false, false), MeldTile(k, true, false, false))
    val rel = (m.from - owner + 4) % 4
    val kinds: List<Int> = when (m.type) {
        MeldType.CHI -> listOf(m.called) + m.tiles.toMutableList().also { it.remove(m.called) }
        MeldType.ADDED_KAN -> List(3) { k }
        else -> m.tiles
    }
    val n = kinds.size
    val pos = when (rel) { 3 -> 0; 2 -> 1; else -> n - 1 }
    return kinds.mapIndexed { i, t -> MeldTile(t, false, i == pos, i == pos && m.type == MeldType.ADDED_KAN) }
}

/** All positions on the table for a given pond tile size [t] (dp). Seats: 0 = you (bottom), 1 = right, 2 = across, 3 = left. */
class TableGeometry(val t: Float) {
    val d = t * 1.36f
    val hw = t * .6f
    val hh = hw * 1.36f
    val mw = t * .66f
    val mh = mw * 1.36f
    val e = maxOf(hh, mh) + 3f
    val c = 6 * t
    val x0 = e + 3 * d
    val y0 = e + 3 * d
    val width = 2 * x0 + c
    val height = y0 + c + 3 * d + 2f

    companion object {
        /** Largest pond tile size that fits [w] x [h] dp. */
        fun fit(w: Float, h: Float): TableGeometry {
            val t = minOf((w - 6f) / 15.96f, (h - 5f) / 15.06f, 30f)
            return TableGeometry(t)
        }
    }

    /** Positions of a pond's tiles; [sideways] marks the riichi tile, which is laid on its side. */
    fun pond(seat: Int, sideways: List<Boolean>): List<Placed> {
        val out = ArrayList<Placed>()
        var off = 0f
        for (i in sideways.indices) {
            val row = minOf(i / 6, 2)
            if (i == 6 || i == 12) off = 0f
            val side = sideways[i]
            val along = if (side) d else t
            out.add(
                when (seat) {
                    0 -> Placed(DpBox(x0 + off, y0 + c + row * d + (if (side) d - t else 0f), along, if (side) t else d), side, if (side) 1 else 0)
                    1 -> Placed(DpBox(x0 + c + row * d, y0 + c - off - along, if (side) t else d, along), !side, if (side) 0 else 3)
                    2 -> Placed(DpBox(x0 + c - off - along, y0 - (row + 1) * d + (if (side) d - t else 0f), along, if (side) t else d), side, if (side) 1 else 0)
                    else -> Placed(DpBox(x0 - (row + 1) * d + (if (side) d - t else 0f), y0 + off, if (side) t else d, along), !side, if (side) 0 else 1)
                }
            )
            off += along
        }
        return out
    }

    /** Positions of the displayed pond tiles of [discards] (called tiles are removed from the pond). */
    fun pondFor(seat: Int, discards: List<DiscardInfo>): List<Pair<Int, Placed>> {
        val shown = discards.withIndex().filter { it.value.calledBy < 0 }
        return shown.map { it.index }.zip(pond(seat, shown.map { it.value.riichi }))
    }

    /** Where discard number [index] of [discards] lands (or landed), even if it was later called. */
    fun pondSlotOf(seat: Int, discards: List<DiscardInfo>, index: Int): Placed {
        val before = discards.take(index).filter { it.calledBy < 0 }.map { it.riichi }
        return pond(seat, before + (discards.getOrNull(index)?.riichi ?: false)).last()
    }

    /** The hidden hand, drawn tile and called sets of an opponent along their edge of the table. */
    fun strip(seat: Int, concealed: Int, hasDrawn: Boolean, melds: List<Meld>): List<StripItem> {
        class Raw(val kind: Int, val faceDown: Boolean, val role: ItemRole, val along: Float, val gapBefore: Float, val sideways: Boolean, val meld: Int, val called: Boolean, val stacked: Boolean)
        val raw = ArrayList<Raw>()
        repeat(concealed) { raw.add(Raw(-1, true, ItemRole.HAND, hw, 0f, false, -1, false, false)) }
        if (hasDrawn) raw.add(Raw(-1, true, ItemRole.DRAWN, hw, hw * .45f, false, -1, false, false))
        var first = true
        for (mi in melds.indices.reversed()) {
            meldTiles(melds[mi], seat).forEachIndexed { i, mt ->
                val gap = if (i == 0) (if (first) mw * .7f else mw * .25f) else 0f
                raw.add(Raw(mt.kind, mt.faceDown, ItemRole.MELD, if (mt.sideways) mh else mw, gap, mt.sideways, mi, mt.sideways, mt.stacked))
            }
            first = false
        }
        val total = raw.sumOf { (it.along + it.gapBefore).toDouble() }.toFloat()
        val out = ArrayList<StripItem>()
        var a = 0f
        val mid = if (seat == 2) x0 + c / 2 else y0 + c / 2
        val limit = if (seat == 2) width else height
        var start = when (seat) { 3 -> mid - total / 2; else -> mid + total / 2 }
        if (seat == 3) start = start.coerceIn(0f, maxOf(0f, limit - total)) else start = start.coerceIn(minOf(total, limit), limit)
        for (r in raw) {
            a += r.gapBefore
            val len = r.along
            fun place(layer: Int): Placed {
                val hidden = r.role != ItemRole.MELD
                val thick = when { hidden -> hh; r.sideways -> mw; else -> mh }
                val lay = layer * mw
                return when (seat) {
                    2 -> Placed(DpBox(start - a - len, 1.5f + lay, len, thick), r.sideways, if (r.sideways) 1 else 0)
                    1 -> Placed(DpBox(width - 1.5f - thick - lay, start - a - len, thick, len), !r.sideways, if (r.sideways) 0 else 3)
                    else -> Placed(DpBox(1.5f + lay, start + a, thick, len), !r.sideways, if (r.sideways) 0 else 1)
                }
            }
            out.add(StripItem(r.kind, r.faceDown, place(0), r.role, r.meld, r.called))
            if (r.stacked) out.add(StripItem(r.kind, false, place(1), r.role, r.meld, false))
            a += len
        }
        return out
    }

    // ----- the wall: 68 stacks of two tiles drawn as a ring inside the centre square -----

    private val ringMargin = 2f
    val ringThick = c * .046f
    private val stackLen = (c - 2 * ringMargin - ringThick) / 17f

    /** Rectangle of wall stack [j] (0..67), clockwise from the bottom-right corner, relative to the table. */
    fun stack(j: Int): DpBox {
        val k = j % 17
        val m = ringMargin
        val s = stackLen
        val th = ringThick
        val b = when (j / 17) {
            0 -> DpBox(c - m - (k + 1) * s, c - m - th, s, th)
            1 -> DpBox(m, c - m - (k + 1) * s, th, s)
            2 -> DpBox(m + k * s, m, s, th)
            else -> DpBox(c - m - th, m + k * s, th, s)
        }
        return DpBox(b.x + x0, b.y + y0, b.w, b.h)
    }

    private fun sideOf(seat: Int) = intArrayOf(0, 3, 2, 1)[seat]

    /** Stack holding wall tile number [p] (0..135 in drawing order; 122+ is the dead wall). */
    fun stackOfTile(st: GameState, p: Int): Int = (sideOf(st.dealer) * 17 + 5 + p / 2) % 68

    val rinshanOrder = intArrayOf(134, 135, 132, 133)
}

/** Which tiles of the wall are still there: 0, 1 or 2 per stack, and which stacks show a dora indicator. */
private fun wallState(st: GameState, g: TableGeometry): Pair<IntArray, BooleanArray> {
    val count = IntArray(68)
    val flipped = BooleanArray(68)
    val kans = st.totalKans
    val front = 122 - st.wall.size - kans
    val rinshanGone = g.rinshanOrder.take(kans).toSet()
    for (p in 0 until 136) {
        val gone = p < front || p in rinshanGone
        if (!gone) count[g.stackOfTile(st, p)]++
    }
    for (i in 0 until st.doraRevealed) flipped[g.stackOfTile(st, 130 - 2 * i)] = true
    return count to flipped
}

/** What the table must not show yet because its animation has not played. */
class Pending(val hideDrawn: BooleanArray, val hidePond: Set<Long>, val hideMeld: Set<Long>)

private fun key(seat: Int, i: Int): Long = seat * 1000L + i

fun pendingFor(st: GameState, shown: Int): Pending {
    val dc = IntArray(4)
    val mc = IntArray(4)
    val lastDrew = IntArray(4) { -1 }
    val pond = HashSet<Long>()
    val meld = HashSet<Long>()
    st.events.forEachIndexed { i, e ->
        when (e) {
            is GameEvent.Discarded -> { val k = dc[e.p]++; if (i >= shown) pond.add(key(e.p, k)) }
            is GameEvent.Called -> if (e.meld != MeldType.ADDED_KAN) { val k = mc[e.p]++; if (i >= shown) meld.add(key(e.p, k)) }
            is GameEvent.Drew -> lastDrew[e.p] = i
            else -> {}
        }
    }
    return Pending(BooleanArray(4) { lastDrew[it] >= shown && st.players[it].drawn >= 0 }, pond, meld)
}

fun isPondHidden(p: Pending, seat: Int, i: Int) = key(seat, i) in p.hidePond
fun isMeldHidden(p: Pending, seat: Int, i: Int) = key(seat, i) in p.hideMeld

/** A tile in flight between two places on screen (root coordinates, px). */
class Flight(val kind: Int, val faceDown: Boolean, val from: Rect, val to: Rect, val landscape: Boolean, val faceTurn: Int)

class Callout(val id: Long, val seat: Int, val text: String, val color: Color, val big: Boolean = false)

/** The pause at the end of a hand, before the results: who won and on which tile, or that it was a draw. */
class EndStage(val icon: String, val title: String, val body: String, val tile: Int, val color: Color)

/** A large notice about something important an opponent just did. */
class Banner(val id: Long, val seat: Int, val title: String, val body: String, val tilesLabel: String, val tiles: List<Int>, val color: Color)

/** Plays the game's events one by one as animations. */
class TableAnimator {
    var serial = -1
    var shown by mutableIntStateOf(0)
    var flight by mutableStateOf<Flight?>(null)
    val progress = Animatable(0f)
    val callouts = mutableStateListOf<Callout>()
    var endShown by mutableStateOf(true)
    /** Shown on the table while the hand's ending plays out; tap to go straight to the results. */
    var endStage by mutableStateOf<EndStage?>(null)
    @Volatile var skipEnd = false
    var nextId = 0L
    /** Number of flights started, for tests. */
    var flightsPlayed = 0

    /** Positions reported by the layout, in root px. */
    var tableOrigin = Offset.Zero
    var rootOrigin = Offset.Zero
    var density = 1f
    var geo: TableGeometry? = null
    val handRects = HashMap<Int, Rect>()
    val meldRects = HashMap<Int, Rect>()
    var meldRowRect: Rect? = null
    var myDiscardFrom: Rect? = null

    fun reset(st: GameState) {
        serial = st.handSerial
        shown = st.events.size
        flight = null
        // A hand already over when we start shows its results at once; otherwise its ending is still to play.
        endShown = st.phase == Phase.HAND_END || st.phase == Phase.GAME_END
        endStage = null
        callouts.clear()
    }

    fun toRoot(b: DpBox): Rect = Rect(
        tableOrigin.x + b.x * density, tableOrigin.y + b.y * density,
        tableOrigin.x + (b.x + b.w) * density, tableOrigin.y + (b.y + b.h) * density,
    )

    fun callout(seat: Int, text: String, color: Color, big: Boolean = false) { callouts.add(Callout(nextId++, seat, text, color, big)) }

    private suspend fun fly(f: Flight, ms: Int) {
        flight = f
        flightsPlayed++
        progress.snapTo(0f)
        progress.animateTo(1f, tween(ms, easing = FastOutSlowInEasing))
        flight = null
    }

    /** Runs forever, animating new events as they appear. */
    suspend fun run(game: Game, enabled: () -> Boolean) {
        reset(game.state)
        while (kotlin.coroutines.coroutineContext.isActive) {
            val st = game.state
            if (st.handSerial != serial) { serial = st.handSerial; shown = 0; endShown = false; callouts.clear() }
            val events = st.events
            if (!enabled()) {
                shown = events.size
                endShown = st.phase == Phase.HAND_END || st.phase == Phase.GAME_END
                delay(30)
                continue
            }
            if (shown < events.size) {
                val pendingAfter = events.size - shown - 1
                // Never fall far behind the game: speed up, and jump ahead if the backlog grows.
                if (pendingAfter > 6) { shown = events.size - 2; continue }
                val speed = when { pendingAfter >= 3 -> .3f; pendingAfter >= 1 -> .6f; else -> 1f }
                runCatching { play(game, shown, speed) }
                shown++
            } else if ((st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) && !endShown) {
                runCatching { playEnd(game) }
                endStage = null
                endShown = true
            } else delay(30)
        }
    }

    /** Waits [ms], or less if the player taps to skip. */
    private suspend fun pause(ms: Long) {
        var left = ms
        while (left > 0 && !skipEnd) { delay(50); left -= 50 }
    }

    /**
     * The end of a hand, slowed down: the winning tile is taken from the discards (ron) or shown (tsumo),
     * the winner calls it out, and a card says what happened. A draw gets its own card. Then the results.
     */
    private suspend fun playEnd(game: Game) {
        skipEnd = false
        val st = game.state
        val r = st.result ?: return
        val g = geo
        if (r.isDraw) {
            val ready = (0 until 4).filter { r.tenpai.getOrElse(it) { false } }
            endStage = EndStage("🤝", "Draw: the wall is empty",
                "Nobody won this hand. Ready: " + (ready.joinToString(", ") { SHORT_NAMES[it] }.ifEmpty { "nobody" }) + ".", -1, Palette.Blue)
            pause(2600)
            return
        }
        for (w in r.wins) {
            val ron = w.loser >= 0
            val who = SHORT_NAMES[w.winner]
            endStage = EndStage(if (ron) "🀄" else "✋", if (ron) "Ron!" else "Tsumo!",
                if (ron) "$who ${if (w.winner == HUMAN) "win" else "wins"} on ${SHORT_NAMES[w.loser]}'s ${Tiles.name(w.winTile)}."
                else "$who drew the winning tile: ${Tiles.name(w.winTile)}.", w.winTile, Palette.Bad)
            pause(350)
            callout(w.winner, if (ron) "Ron!" else "Tsumo!", Palette.Bad, big = true)
            // Ron: the winning tile slides out of the discards to the winner.
            if (ron && g != null && !skipEnd) runCatching {
                val lp = st.players[w.loser]
                val from = toRoot(g.pondSlotOf(w.loser, lp.discards, maxOf(lp.discards.size - 1, 0)).box)
                val to: Rect = if (w.winner == HUMAN) handRects[st.players[HUMAN].hand.size - 1] ?: handRects.values.maxBy { it.left }
                else {
                    val pl = st.players[w.winner]
                    val conc = pl.hand.size - (if (pl.drawn >= 0) 1 else 0)
                    toRoot(g.strip(w.winner, conc, true, pl.melds).first { it.role == ItemRole.DRAWN }.at.box)
                }
                pause(300)
                fly(Flight(w.winTile, false, from, to, false, 0), 700)
            }
            pause(if (r.wins.size > 1) 1700 else 2400)
        }
    }

    private suspend fun play(game: Game, i: Int, speed: Float) {
        val st = game.state
        val g = geo ?: return
        when (val e = st.events[i]) {
            is GameEvent.Drew -> {
                var n = 0
                var m = 0
                for (j in 0 until i) (st.events[j] as? GameEvent.Drew)?.let { if (it.rinshan) m++ else n++ }
                val p = if (e.rinshan) g.rinshanOrder[minOf(m, 3)] else 52 + n
                val from = toRoot(g.stack(g.stackOfTile(st, p)))
                if (e.p == HUMAN) {
                    val to = handRects[st.players[HUMAN].hand.size - 1] ?: return
                    fly(Flight(e.tile, false, from, to, false, 0), if (e.rinshan) 750 else (260 * speed).toInt())
                } else {
                    val pl = st.players[e.p]
                    val conc = pl.hand.size - (if (pl.drawn >= 0) 1 else 0)
                    val item = g.strip(e.p, conc, true, pl.melds).first { it.role == ItemRole.DRAWN }
                    fly(Flight(-1, true, from, toRoot(item.at.box), item.at.landscape, 0), if (e.rinshan) 750 else (260 * speed).toInt())
                }
            }
            is GameEvent.Discarded -> {
                var k = 0
                for (j in 0 until i) (st.events[j] as? GameEvent.Discarded)?.let { if (it.p == e.p) k++ }
                val pl = st.players[e.p]
                val slot = g.pondSlotOf(e.p, pl.discards, k)
                val from: Rect = if (e.p == HUMAN) {
                    myDiscardFrom ?: handRects[pl.hand.size] ?: handRects[pl.hand.size - 1] ?: return
                } else {
                    val conc = pl.hand.size - (if (pl.drawn >= 0) 1 else 0)
                    val items = g.strip(e.p, conc, true, pl.melds)
                    val hand = items.filter { it.role == ItemRole.HAND }
                    val src = if (e.tsumogiri || hand.isEmpty()) items.first { it.role == ItemRole.DRAWN } else hand[(e.tile * 7 + k) % hand.size]
                    toRoot(src.at.box)
                }
                myDiscardFrom = null
                if (e.riichi) callout(e.p, "Riichi!", Palette.Warn)
                fly(Flight(e.tile, false, from, toRoot(slot.box), slot.landscape, slot.faceTurn), (300 * speed).toInt())
            }
            is GameEvent.Called -> {
                val word = when (e.meld) { MeldType.CHI -> "Chi!"; MeldType.PON -> "Pon!"; else -> "Kan!" }
                val kan = e.meld != MeldType.CHI && e.meld != MeldType.PON
                // A kan is rare and changes the table (a replacement tile, a new bonus tile): play it slowly, never sped up.
                val ks = if (kan) 1f else speed
                callout(e.p, word, if (kan) Palette.Warn else Palette.Blue, big = kan)
                if (e.meld == MeldType.CLOSED_KAN || e.meld == MeldType.ADDED_KAN) { delay(1400); return }
                var meldIdx = 0
                var kd = -1
                for (j in 0 until i) {
                    when (val x = st.events[j]) {
                        is GameEvent.Called -> if (x.p == e.p && x.meld != MeldType.ADDED_KAN) meldIdx++
                        is GameEvent.Discarded -> if (x.p == e.from) kd++
                        else -> {}
                    }
                }
                val fromPl = st.players[e.from]
                val from = toRoot(g.pondSlotOf(e.from, fromPl.discards, maxOf(kd, 0)).box)
                val to: Rect
                var landscape = false
                if (e.p == HUMAN) {
                    to = meldRects[meldIdx] ?: meldRowRect ?: return
                    landscape = true
                } else {
                    val pl = st.players[e.p]
                    val conc = pl.hand.size - (if (pl.drawn >= 0) 1 else 0)
                    val item = g.strip(e.p, conc, pl.drawn >= 0, pl.melds).firstOrNull { it.meldIndex == meldIdx && it.called } ?: return
                    to = toRoot(item.at.box)
                    landscape = item.at.landscape
                }
                delay((if (kan) 450 else 150 * ks).toLong())
                fly(Flight(e.tile, false, from, to, landscape, 0), (if (kan) 800 else (340 * ks).toInt()))
                if (kan) delay(500)
            }
            // After a kan a new bonus tile turns over: give it a moment.
            is GameEvent.DoraRevealed -> {
                val afterKan = (0 until i).any { j -> st.events[j].let { x -> x is GameEvent.Called && x.meld != MeldType.CHI && x.meld != MeldType.PON || x is GameEvent.Drew && x.rinshan } }
                delay(if (afterKan) 700 else (200 * speed).toLong())
            }
            else -> {}
        }
    }
}

@Composable
private fun sp(dp: Float): TextUnit = with(LocalDensity.current) { dp.dp.toSp() }

@Composable
private fun PlacedTile(kind: Int, at: Placed, labels: Boolean, faceDown: Boolean = false, outline: Color? = null, tint: Color? = null) {
    TileView(
        kind, at.tileWidth.dp,
        modifier = Modifier.offset(at.box.x.dp, at.box.y.dp),
        labels = labels, faceDown = faceDown, outline = outline, tint = tint,
        landscape = at.landscape, faceTurn = at.faceTurn,
    )
}

@Composable
private fun SeatLabel(st: GameState, seat: Int, twoLine: Boolean, fs: TextUnit) {
    if (!st.isActive(seat)) {
        Text("–", color = Palette.InkDim.copy(alpha = .5f), fontSize = fs, maxLines = 1)
        return
    }
    val pl = st.players[seat]
    val active = st.phase == Phase.DISCARD && st.turn == seat
    val wind = st.seatWind(seat) - Tiles.EAST
    val nameColor = when { pl.riichi -> Palette.Bad; active -> Palette.Gold; else -> Palette.Ink }
    val chip = @Composable {
        Text(
            "ESWN"[wind].toString(), fontSize = fs, fontWeight = FontWeight.Bold,
            color = if (wind == 0) Palette.OnGold else Palette.Ink,
            modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(if (wind == 0) Palette.Gold else Palette.FeltLight).padding(horizontal = 3.dp),
        )
    }
    val stick = @Composable {
        if (pl.riichi) Text(
            "RIICHI", color = Color.White, fontSize = fs, fontWeight = FontWeight.Black, maxLines = 1,
            modifier = Modifier.padding(top = 1.dp).clip(RoundedCornerShape(4.dp)).background(Palette.TileRed).padding(horizontal = 5.dp),
        )
    }
    if (twoLine) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                chip()
                Text(" ${SHORT_NAMES[seat]}", color = nameColor, fontSize = fs, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Text(fmt(pl.score), color = if (active) Palette.Gold else Palette.InkDim, fontSize = fs, maxLines = 1)
            stick()
        }
    } else {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (seat == 0) stick()
            Row(verticalAlignment = Alignment.CenterVertically) {
                chip()
                Text(" ${SHORT_NAMES[seat]}  ", color = nameColor, fontSize = fs, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(fmt(pl.score), color = if (active) Palette.Gold else Palette.InkDim, fontSize = fs, maxLines = 1)
            }
            if (seat != 0) stick()
        }
    }
}

/** The whole table: wall, ponds, opponents' hands and called sets, seat labels and call-outs. */
@Composable
fun TableView(
    game: Game, v: Int, g: TableGeometry, labels: Boolean, anim: TableAnimator, modifier: Modifier = Modifier, showAll: Boolean = false,
    /** The opponent whose hand you are peeking at (shown face up), or -1. */
    peek: Int = -1,
    /** Tap on an opponent's hidden tiles. */
    onPeek: ((Int) -> Unit)? = null,
) {
    val st = game.state
    val pending = pendingFor(st, anim.shown)
    Box(modifier.size(g.width.dp, g.height.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Table)) {
        // centre square with the wall ring
        Box(
            Modifier.offset(g.x0.dp, g.y0.dp).size(g.c.dp).clip(RoundedCornerShape(8.dp))
                .background(Palette.FeltDark).border(1.dp, Palette.TableLine, RoundedCornerShape(8.dp)),
        )
        val (count, flipped) = wallState(st, g)
        Canvas(Modifier.size(g.width.dp, g.height.dp)) {
            for (j in 0 until 68) {
                if (count[j] == 0) continue
                val b = g.stack(j)
                val tl = Offset(b.x.dp.toPx(), b.y.dp.toPx())
                val sz = Size(b.w.dp.toPx() - 1f, b.h.dp.toPx() - 1f)
                val color = when {
                    flipped[j] -> Palette.TileFace
                    count[j] == 2 -> Palette.TileBack
                    else -> Palette.TileBackEdge
                }
                drawRoundRect(color, tl, sz, CornerRadius(2f))
            }
        }
        // centre information
        val fs = sp(g.t * .42f)
        Box(Modifier.offset((g.x0 + g.ringThick + 4).dp, (g.y0 + g.ringThick + 4).dp).size((g.c - 2 * g.ringThick - 8).dp)) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                SeatLabel(st, 2, false, fs)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SeatLabel(st, 3, true, fs)
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(st.handName, color = Palette.Ink, fontSize = sp(g.t * .5f), fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("${st.wall.size}", color = Palette.Gold, fontSize = sp(g.t * .62f), fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("tiles left", color = Palette.InkDim, fontSize = sp(g.t * .34f), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    SeatLabel(st, 1, true, fs)
                }
                SeatLabel(st, 0, false, fs)
            }
        }
        // ponds
        for (seat in 0 until 4) {
            val pl = st.players[seat]
            val lastShown = st.lastDiscarder == seat && st.phase != Phase.HAND_END
            for ((idx, at) in g.pondFor(seat, pl.discards)) {
                if (isPondHidden(pending, seat, idx)) continue
                val d = pl.discards[idx]
                val last = lastShown && idx == pl.discards.size - 1
                PlacedTile(d.tile, at, labels, outline = if (last) Palette.Gold else null, tint = if (d.riichi) Color(0xFFFFE2B8) else null)
            }
        }
        // opponents' hands and called sets
        for (seat in 1..3) {
            if (!st.isActive(seat)) continue
            val pl = st.players[seat]
            val hasDrawn = pl.drawn >= 0
            val conc = pl.hand.size - (if (hasDrawn) 1 else 0)
            // In study mode their hidden tiles are shown face up, in the owner's left-to-right order.
            val concealedKinds = (if (hasDrawn) pl.hand.dropLast(1) else pl.hand).sorted()
            var hi = 0
            val open = showAll || seat == peek
            val items = g.strip(seat, conc, hasDrawn, pl.melds)
            for (item in items) {
                if (item.role == ItemRole.DRAWN && pending.hideDrawn[seat]) continue
                if (item.role == ItemRole.MELD && isMeldHidden(pending, seat, item.meldIndex)) continue
                when {
                    open && item.role == ItemRole.HAND -> PlacedTile(concealedKinds.getOrElse(hi++) { 0 }, item.at, labels, outline = if (seat == peek && !showAll) Palette.Blue else null)
                    open && item.role == ItemRole.DRAWN -> PlacedTile(pl.drawn, item.at, labels, outline = Palette.Gold)
                    else -> PlacedTile(item.kind, item.at, labels, faceDown = item.faceDown)
                }
            }
        }
        // Tap an opponent's hidden tiles to peek at them (a bit wider than the tiles, so it's easy to hit).
        if (onPeek != null) for (seat in 1..3) {
            if (!st.isActive(seat)) continue
            val pl = st.players[seat]
            val hasDrawn = pl.drawn >= 0
            val boxes = g.strip(seat, pl.hand.size - (if (hasDrawn) 1 else 0), hasDrawn, pl.melds).filter { it.role != ItemRole.MELD }.map { it.at.box }
            if (boxes.isEmpty()) continue
            val pad = g.t * .35f
            val x = boxes.minOf { it.x } - pad; val y = boxes.minOf { it.y } - pad
            val w = boxes.maxOf { it.x + it.w } - x + pad; val h = boxes.maxOf { it.y + it.h } - y + pad
            Box(
                Modifier.offset(x.coerceAtLeast(0f).dp, y.coerceAtLeast(0f).dp).size(w.dp, h.dp).clip(RoundedCornerShape(6.dp))
                    .clickable { onPeek(seat) }.testTag("peek-$seat"),
            )
        }
        // call-outs ("Pon!", "Riichi!", "Ron!")
        for (c in anim.callouts) androidx.compose.runtime.key(c.id) { CalloutBubble(c, g, anim) }
    }
}

@Composable
private fun CalloutBubble(c: Callout, g: TableGeometry, anim: TableAnimator) {
    val scale = remember { Animatable(.4f) }
    LaunchedEffect(c.id) {
        scale.animateTo(if (c.big) 1.35f else 1f, tween(if (c.big) 260 else 180))
        delay(if (c.big) 2600 else 900)
        anim.callouts.remove(c)
    }
    val (cx, cy) = when (c.seat) {
        0 -> (g.x0 + g.c / 2) to (g.y0 + g.c + 1.5f * g.d)
        1 -> (g.x0 + g.c + 1.5f * g.d) to (g.y0 + g.c / 2)
        2 -> (g.x0 + g.c / 2) to (g.y0 - 1.5f * g.d)
        3 -> (g.x0 - 1.5f * g.d) to (g.y0 + g.c / 2)
        else -> (g.x0 + g.c / 2) to (g.y0 + g.c / 2)
    }
    val w = g.t * 4.2f
    val h = g.t * 1.6f
    Box(
        Modifier.offset((cx - w / 2).dp, (cy - h / 2).dp).size(w.dp, h.dp).scale(scale.value)
            .clip(RoundedCornerShape(50)).background(c.color).border(2.dp, Color.White, RoundedCornerShape(50)),
        contentAlignment = Alignment.Center,
    ) {
        Text(c.text, color = Color.White, fontSize = sp(g.t * .72f), fontWeight = FontWeight.Black, maxLines = 1)
    }
}

/** The tile currently flying, drawn above everything else. */
@Composable
fun FlightLayer(anim: TableAnimator, labels: Boolean) {
    val f = anim.flight ?: return
    val p = anim.progress.value
    val l = f.from.left + (f.to.left - f.from.left) * p - anim.rootOrigin.x
    val t = f.from.top + (f.to.top - f.from.top) * p - anim.rootOrigin.y
    val w = f.from.width + (f.to.width - f.from.width) * p
    val h = f.from.height + (f.to.height - f.from.height) * p
    val density = LocalDensity.current.density
    val tileW = (if (f.landscape) h else w) / density
    TileView(
        maxOf(f.kind, 0), tileW.dp,
        modifier = Modifier.offset { IntOffset(l.toInt(), t.toInt()) },
        labels = labels, faceDown = f.faceDown, landscape = f.landscape, faceTurn = f.faceTurn,
        outline = if (!f.faceDown) Palette.Gold else null,
    )
}

/** A called set seen from its owner, as on the table: the called tile lies sideways. */
@Composable
fun MeldView(m: Meld, owner: Int, tile: Dp, labels: Boolean, modifier: Modifier = Modifier, onCalledPositioned: ((Rect) -> Unit)? = null, hidden: Boolean = false) {
    Row(modifier.then(if (hidden) Modifier.alpha(0f) else Modifier), verticalAlignment = Alignment.Bottom) {
        for (mt in meldTiles(m, owner)) {
            if (mt.sideways) {
                val pos = if (onCalledPositioned != null) Modifier.onGloballyPositioned { onCalledPositioned(it.boundsInRoot()) } else Modifier
                Column(pos) {
                    if (mt.stacked) TileView(mt.kind, tile, labels = labels, landscape = true, faceTurn = 1)
                    TileView(mt.kind, tile, labels = labels, landscape = true, faceTurn = 1)
                }
            } else TileView(mt.kind, tile, labels = labels, faceDown = mt.faceDown)
        }
    }
}

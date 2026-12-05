package mahjong.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mahjong.engine.Coach
import mahjong.engine.ExampleHand
import mahjong.engine.Examples
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import mahjong.engine.Action
import mahjong.engine.Advice
import mahjong.engine.Ai
import mahjong.engine.Difficulty
import mahjong.engine.Game
import mahjong.engine.GameConfig
import mahjong.engine.GameState
import mahjong.engine.Phase
import mahjong.engine.Tutor
import mahjong.engine.Reader
import mahjong.engine.Tiles
import mahjong.engine.GameEvent
import mahjong.engine.MeldType
import mahjong.engine.Shanten
import mahjong.engine.Analysis
import java.io.File

enum class TutorLevel(val title: String, val blurb: String) {
    FULL("Full guidance", "Explains every turn and highlights the suggested move."),
    FIRST("You pick first", "Choose your discard yourself. Once you've selected a tile, the tutor shows its pick and compares the two."),
    HINTS("Hints on request", "Stays quiet until you tap Hint."),
    OFF("Off", "No advice, only a log of what happens."),
}

enum class NoticeMode(val title: String, val ms: Long) { SHORT("Pause 3 s", 3000L), TAP("Until I tap", 0L), OFF("Don't pause", 6000L) }

enum class Speed(val title: String, val delayMs: Long) { SLOW("Slow", 1600L), NORMAL("Normal", 850L), FAST("Fast", 400L) }

enum class Screen { HOME, LESSON, GAME, GLOSSARY, SCORING, REPLAY, COLLECTION, QUIZ, DRILL, FOCUS, PROGRESS, RECORDS, REVIEW }

@Serializable
class SaveData(val state: GameState, val difficulty: String)

const val HUMAN = 0

/** A yaku you just won with, and how many of your wins had it (1 = the first time: newly unlocked). */
class Unlock(val yaku: mahjong.engine.Yaku, val han: Int, val times: Int)

/** Everything that can go in the game's top bar: id and the name shown in settings. */
val BAR_ITEMS = listOf(
    "undo" to "↶ Undo", "level" to "💡 Hints on / off", "hide" to "▲ Hide", "auto" to "Auto ▶ play",
    "t0" to "Move", "t6" to "My hand", "t1" to "Hand plan", "t2" to "Compare", "t3" to "Safety", "t4" to "Read opponents", "t5" to "Tiles left",
)
/** Label of the undo step that returns to the start of a hand. */
const val DEAL_LABEL = "the deal of"
val PLAYER_NAMES = listOf("You", "Aki (right)", "Ren (across)", "Sora (left)")
val SHORT_NAMES = listOf("You", "Aki", "Ren", "Sora")

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val saveFile = File(app.filesDir, "save.json")
    private val json = Json { ignoreUnknownKeys = true }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    var screen by mutableStateOf(Screen.HOME)
    /** Where the glossary's back button returns to. */
    var glossaryFrom by mutableStateOf(Screen.HOME)

    var difficulty by mutableStateOf(Difficulty.valueOf(prefs.getString("difficulty", "EASY")!!))
    var eastOnly by mutableStateOf(prefs.getBoolean("eastOnly", true))
    /** Number of players at the table for the next new game: 2 or 3 for a simpler practice table, 4 for the real game. */
    var players by mutableIntStateOf(prefs.getInt("players", 4))
        private set
    fun setPlayersPref(n: Int) { players = n; prefs.edit().putInt("players", n).apply() }
    var tutorLevel by mutableStateOf(TutorLevel.valueOf(prefs.getString("tutor", "FULL")!!))
    var labels by mutableStateOf(prefs.getBoolean("labels", true))
    var lessonDone by mutableStateOf(prefs.getBoolean("lessonDone", false))
    private var seenTerms: Set<String> = prefs.getStringSet("seenTerms", emptySet())!!.toSet()

    var game: Game? = null
        private set
    /** Bumped after every change to the (mutable) game state so the UI redraws. */
    var version by mutableIntStateOf(0)
        private set
    var hasSave by mutableStateOf(saveFile.exists())
        private set

    var selectedTile by mutableIntStateOf(-1)
    var riichiMode by mutableStateOf(false)
    var hintShown by mutableStateOf(false)
    /** The 💰 line opened to show the hand's full potential, not just its base value. */
    var worthOpen by mutableStateOf(false)
    /** Index into the hand's event log of the first event the player has not been told about. */
    var eventMark by mutableIntStateOf(0)
        private set
    private var loop: Job? = null
    /** Colour theme, by name. */
    var themeName by mutableStateOf(prefs.getString("theme", THEMES[0].name)!!)
        private set
    fun setThemePref(t: AppColors) { themeName = t.name; Palette.use(t); prefs.edit().putString("theme", t.name).apply() }
    init { Palette.use(THEMES.firstOrNull { it.name == themeName } ?: THEMES[0]) }

    /** How fast the computer players move. */
    var speed by mutableStateOf(runCatching { Speed.valueOf(prefs.getString("speed", "NORMAL")!!) }.getOrDefault(Speed.NORMAL))
        private set
    /** Delay between computer moves, in milliseconds. Tests set it to 0. */
    var aiDelay = speed.delayMs
    /** Seconds you get to decide on chi/pon/kan before it passes automatically; 0 = no limit. Not used with full guidance. */
    var callSeconds by mutableIntStateOf(prefs.getInt("callSeconds", 0))
        private set
    /** Show a yaku example card while a new hand is dealt. */
    var dealTips by mutableStateOf(prefs.getBoolean("dealTips", true))
        private set
    /** Example hand shown on the start-up screen; null once dismissed. */
    var splashTip by mutableStateOf<ExampleHand?>(Examples.all.random())
    /** At the start of a hand: shows the winning hands your own tiles can make. */
    var startPanel by mutableStateOf(false)
    private var startPanelId = 0

    fun setSpeedPref(sp: Speed) { speed = sp; aiDelay = sp.delayMs; prefs.edit().putString("speed", sp.name).apply() }
    fun setCallSecondsPref(n: Int) { callSeconds = n; prefs.edit().putInt("callSeconds", n).apply() }
    fun setDealTipsPref(v: Boolean) { dealTips = v; prefs.edit().putBoolean("dealTips", v).apply() }
    /** Show your hand split into sets, pair, almost-sets and loose tiles instead of one sorted row. */
    var groupHand by mutableStateOf(prefs.getBoolean("groupHand", false))
        private set
    fun setGroupHandPref(v: Boolean) { groupHand = v; prefs.edit().putBoolean("groupHand", v).apply() }

    /** Study mode: show the other players' hidden tiles face up. */
    var showAll by mutableStateOf(prefs.getBoolean("showAll", false))
        private set
    fun setShowAllPref(v: Boolean) { showAll = v; prefs.edit().putBoolean("showAll", v).apply() }

    /** The focus currently being practised (see [mahjong.engine.Focus]), or null. */
    val focus: String? get() = game?.state?.focus

    /** Starts a game where every hand is dealt to practise [name]. */
    fun startFocus(name: String) {
        newGame()
        val g = game ?: return
        g.state.focus = name
        g.startHand()
        snapshots.clear(); clearUndoFile(); undoCount = 0
        clearDeals()
        markHandStart(g)
        eventMark = 0
        frames.clear()
        aimForFocus()
        changed()
        runAi()
    }

    fun stopFocus() { game?.state?.focus = null; version++; saveNow() }

    private fun aimForFocus() {
        val f = focus ?: return
        chooseTarget(mahjong.engine.Focus.family(f) ?: f)
    }

    /** While focusing, computer players don't call, so the prepared tiles reach you as planned. */
    private fun focusFilter(p: Int, a: Action): Action {
        if (focus == null) return a
        val g = game ?: return a
        return when {
            a == Action.Pon || a == Action.OpenKan || a is Action.Chi -> Action.Pass
            a is Action.ClosedKan || a is Action.AddedKan ->
                if (g.state.players[p].riichi) Action.Discard(g.state.players[p].drawn) else Action.Discard(mahjong.engine.Analysis.discardOptions(g, p).first().tile)
            else -> a
        }
    }

    /** Keep the starting-hand panel open, and the game waiting, until the player taps Start. On by default. */
    var startWaits by mutableStateOf(prefs.getBoolean("startWaits", true))
        private set
    fun setStartWaitsPref(v: Boolean) { startWaits = v; prefs.edit().putBoolean("startWaits", v).apply() }

    private fun showDealTip() {
        if (!dealTips || tutorLevel == TutorLevel.OFF) return
        startPanel = true
        val id = ++startPanelId
        if (!startWaits) viewModelScope.launch { delay(7000); if (startPanelId == id) startPanel = false }
    }
    /** Tile animations on the table. Tests turn them off. */
    var animations = true
    /** When on, the computer plays your hand with the tutor's best moves so you can watch. */
    var autoPlay by mutableStateOf(false)
        private set
    /** Explanation of the last move auto-play made for you. */
    var autoNote by mutableStateOf<String?>(null)
        private set
    /** Every step of the current hand, for the replay after it ends. */
    val frames = mutableListOf<Frame>()
    private var framesSerial = -1
    /** Where the scoring guide's back button returns to. */
    var scoringFrom = Screen.HOME

    fun setAuto(on: Boolean) {
        autoPlay = on
        if (!on) autoNote = null
        version++
        if (on) runAi()
    }

    fun openScoring() { scoringFrom = screen; screen = Screen.SCORING; if (!progress.data.scoringOpened) progress.update(viewModelScope) { scoringOpened = true } }

    /** Where the collection's back button returns to. */
    var collectionFrom = Screen.HOME
    fun openCollection() { collectionFrom = screen; screen = Screen.COLLECTION }
    /** The hand review being looked at, and where its back button returns to. */
    var reviewing by mutableStateOf<HandRecord?>(null)
    var reviewFrom = Screen.HOME
    fun openReview(r: HandRecord) { reviewing = r; reviewFrom = screen; screen = Screen.REVIEW }
    val viewModelScopePublic get() = viewModelScope

    /** Applies an action and records the step for the replay. */
    private fun doAct(g: Game, p: Int, a: Action, thought: String?) {
        val st = g.state
        startFramesIfNeeded(g)
        val before = st.events.size
        // Undo goes back to your own decisions: your turns and the moments you could call.
        if (p == HUMAN) saveBeforeMove(g, moveLabel(g, p, a))
        if (p == HUMAN) logMyDiscard(g, a)
        g.act(p, a)
        if (st.events.size == before && st.phase != Phase.HAND_END) {
            return
        }
        if (st.phase == Phase.HAND_END) saveWins(st)
        if (st.phase != Phase.HAND_END) noticeFor(g, st.events.subList(before, st.events.size).toList())
        val text = Tutor.narrate(st.events.subList(before, st.events.size).toList(), -1, PLAYER_NAMES, st).toMutableList()
        st.result?.let { r ->
            if (r.isDraw) text.add("The wall ran out: a draw. Ready: ${(0 until 4).filter { r.tenpai[it] }.joinToString(", ") { PLAYER_NAMES[it] }.ifEmpty { "nobody" }}.")
            for (w in r.wins) text.add("${PLAYER_NAMES[w.winner]} won by ${if (w.loser < 0) "tsumo" else "ron on ${PLAYER_NAMES[w.loser]}'s ${Tiles.name(w.winTile)}"}: ${Reader.describe(w.score)}, +${fmt(w.deltas[w.winner])}.")
        }
        frames.add(Frame.of(st, p, text, if (a == Action.Pass) null else thought))
    }

    /** Your discards this hand, each measured against the tutor's pick (keyed by its place in your discards). */
    private val myLog = sortedMapOf<Int, DiscardReview>()
    private var myLogSerial = -1
    /** The review of the hand that just ended: everyone's tiles, discards, waits and plans. */
    var lastRecord by mutableStateOf<HandRecord?>(null)
    val records = RecordStore(File(app.filesDir, "records.json"))

    private fun logMyDiscard(g: Game, a: Action) {
        val tile = when (a) { is Action.Discard -> a.tile; is Action.Riichi -> a.tile; else -> return }
        val st = g.state
        if (st.handSerial != myLogSerial) { myLog.clear(); myLogSerial = st.handSerial }
        val i = st.players[HUMAN].discards.size
        // After an undo, later entries belong to moves that were taken back.
        myLog.keys.filter { it >= i }.forEach { myLog.remove(it) }
        HandReviewer.reviewDiscard(g, tile)?.let { myLog[i] = it }
    }

    /** The review of the current finished hand (built once, when the hand ends). */
    fun handReview(): HandRecord? {
        val g = game ?: return null
        val st = g.state
        if (st.phase != Phase.HAND_END && st.phase != Phase.GAME_END) return null
        lastRecord?.let { if (it.handName == st.handName) return it }
        val mine = if (st.handSerial == myLogSerial) myLog.values.toList() else emptyList()
        return HandReviewer.record(g, mine).also { lastRecord = it }
    }

    /** Hands, wins, streak and roadmap progress, kept on the phone. */
    val progress = ProgressStore(File(app.filesDir, "progress.json"))
    private var handClockSerial = -1
    private var handClockMs = 0L

    /** Counts each finished hand once (undo and redo don't count it again), and each finished game. */
    private fun recordProgress() {
        val g = game ?: return
        val st = g.state
        if (st.handSerial != handClockSerial) { handClockSerial = st.handSerial; handClockMs = System.currentTimeMillis(); lastRecord = null }
        val gk = prefs.getLong("gameStartedAt", 0L).toString()
        val r = st.result
        if ((st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) && r != null) {
            runCatching { handReview() }
            val key = "$gk:${st.handSerial}"
            if (key != progress.data.lastHandKey) {
                val mine = r.wins.firstOrNull { it.winner == HUMAN }
                val secs = ((System.currentTimeMillis() - handClockMs) / 1000).toInt().coerceIn(0, 20 * 60)
                progress.update(viewModelScope) {
                    lastHandKey = key
                    val d = progress.today()
                    d.hands++
                    d.seconds += secs
                    if (mine != null) {
                        d.won++
                        d.points += maxOf(mine.deltas[HUMAN], 0)
                        if (st.players[HUMAN].riichi) riichiWins++
                        if (mine.melds.any { it.type != mahjong.engine.MeldType.CLOSED_KAN }) openWins++
                    }
                    if (r.wins.any { it.loser == HUMAN }) d.dealtIn++
                }
            }
        }
        if (st.phase == Phase.GAME_END && gk != progress.data.lastGameKey) progress.update(viewModelScope) { lastGameKey = gk; gamesFinished++ }
    }

    /** Every win of the game, kept on the phone for the hand collection. */
    val winStore = WinStore(File(app.filesDir, "wins.json"))
    private var savedSerial = -1

    private fun saveWins(st: GameState) {
        val r = st.result ?: return
        if (st.handSerial == savedSerial || r.wins.isEmpty()) return
        savedSerial = st.handSerial
        val now = System.currentTimeMillis()
        val items = r.wins.map { w ->
            SavedWin(now, st.handName, PLAYER_NAMES[w.winner], w.winner == HUMAN, if (w.loser >= 0) PLAYER_NAMES[w.loser] else null,
                st.seatWind(w.winner) - Tiles.EAST, st.players[w.winner].riichi, w)
        }
        winStore.add(items, viewModelScope)
        r.wins.firstOrNull { it.winner == HUMAN }?.let { w ->
            val mine = winStore.items.filter { it.yours }
            unlocks = w.score.yaku.map { y -> Unlock(y.yaku, y.han, mine.count { sw -> sw.win.score.yaku.any { it.yaku == y.yaku } }) }
        }
    }

    private fun startFramesIfNeeded(g: Game) {
        val st = g.state
        if (st.handSerial == framesSerial) return
        framesSerial = st.handSerial
        frames.clear()
        val text = if (st.events.size > 2) "The replay starts here, because this hand was resumed from a save."
            else "The tiles are dealt. ${PLAYER_NAMES[st.dealer]} ${if (st.dealer == HUMAN) "are" else "is"} the dealer and ${if (st.dealer == HUMAN) "draw" else "draws"} first."
        frames.add(Frame.of(st, st.dealer, listOf(text), null))
    }

    /** What the player did, compared with the tutor's suggestion, for the replay. */
    private fun humanThought(g: Game, a: Action): String {
        val adv = Tutor.advise(g, HUMAN, PLAYER_NAMES)
        val mine = Reader.thought(g, HUMAN, a, PLAYER_NAMES).replace("You is", "You are").replace("You's", "Your").replace("You has", "You have")
        return if (adv?.recommended == null || adv.recommended == a) "$mine (This matched the tutor's advice.)"
        else "$mine The tutor suggested: ${adv.headline}"
    }

    /** The table's animator, set by the game screen. */
    var animator: TableAnimator? = null

    /** A notice about an opponent's riichi or call, shown in the hint area. */
    var notice by mutableStateOf<Banner?>(null)
    private var noticeId = 0L
    /** What happens while a notice is showing: a short pause, a pause until tapped, or no pause. */
    var noticeMode by mutableStateOf(runCatching { NoticeMode.valueOf(prefs.getString("noticeMode", "SHORT")!!) }.getOrDefault(NoticeMode.SHORT))
        private set
    fun setNoticeModePref(m: NoticeMode) { noticeMode = m; prefs.edit().putString("noticeMode", m.name).apply() }
    fun dismissNotice() { notice = null }

    private fun scheduleNoticeEnd(id: Long) {
        if (noticeMode == NoticeMode.TAP) return
        viewModelScope.launch { delay(noticeMode.ms); if (notice?.id == id) notice = null }
    }

    /** Raises a notice for an opponent's riichi or called set among [events]. */
    private fun noticeFor(g: Game, events: List<GameEvent>) {
        if (tutorLevel == TutorLevel.OFF) return
        val st = g.state
        val firstId = noticeId
        for (e in events) {
            when {
                e is GameEvent.Discarded && e.riichi && e.p != HUMAN -> {
                    val r = Reader.read(g, HUMAN, e.p, PLAYER_NAMES)
                    val me = st.players[HUMAN]
                    val far = runCatching { Shanten.shanten(me.counts().also { c -> if (me.drawn >= 0) c[me.drawn]-- }, me.melds.size) }.getOrDefault(0)
                    notice = Banner(
                        noticeId++, e.p, "${PLAYER_NAMES[e.p]} declared RIICHI!",
                        "Their hand is ready. They win as soon as their tile appears, from the wall or from anyone's discard, including yours. Their hand is now locked." +
                            if (far >= 2) " You are still far from ready: switch to discarding safe tiles." else " You are close to ready too, so you may push on, but prefer safe tiles when two discards are about equal.",
                        "100% safe against them (they already discarded these):", r.safe, Palette.Bad,
                    )
                    scheduleNoticeEnd(noticeId - 1)
                }
                e is GameEvent.Called && e.p != HUMAN -> {
                    val r = Reader.read(g, HUMAN, e.p, PLAYER_NAMES)
                    fun whose(q: Int) = if (q == HUMAN) "your" else PLAYER_NAMES[q] + "'s"
                    val what = when (e.meld) {
                        MeldType.CHI -> "CHI on ${whose(e.from)} ${Tiles.name(e.tile)}"
                        MeldType.PON -> "PON on ${whose(e.from)} ${Tiles.name(e.tile)}"
                        MeldType.OPEN_KAN -> "KAN on ${whose(e.from)} ${Tiles.name(e.tile)}"
                        MeldType.ADDED_KAN -> "a KAN, adding a fourth ${Tiles.name(e.tile)}"
                        MeldType.CLOSED_KAN -> "a concealed KAN of ${Tiles.name(e.tile)}"
                    }
                    val body = (if (e.meld == MeldType.CLOSED_KAN) "A concealed kan keeps their hand closed. A new dora indicator was revealed. "
                        else "The set is laid face up at their edge of the table and their hand is now open. ") + (r.clues.firstOrNull() ?: "")
                    notice = Banner(noticeId++, e.p, "${PLAYER_NAMES[e.p]} called $what", body,
                        if (r.careful.isNotEmpty()) "Tiles to be careful with:" else "", r.careful, Palette.Blue)
                    scheduleNoticeEnd(noticeId - 1)
                }
                e is GameEvent.DoraRevealed && doraNotice -> {
                    val n = st.doraRevealed
                    val dora = Tiles.doraFor(e.indicator)
                    val left = 5 - n
                    val text = "The dead wall flipped indicator #$n: ${Tiles.name(e.indicator)}, so ${Tiles.name(dora)} is now a bonus tile too. " +
                        "Every ${Tiles.name(dora)} in a winning hand adds +1 han (and the one after the indicator always counts, even in called sets). " +
                        (if (left > 0) "$left more indicator${if (left == 1) "" else "s"} stay face down: each further kan flips the next one." else "All 5 indicators are now open.") +
                        (if (showAll && left > 0) " (Study mode) The next one to open is ${Tiles.name(st.doraIndicators[n])} → ${Tiles.name(Tiles.doraFor(st.doraIndicators[n]))}." else "")
                    val all = st.revealedDora.map { Tiles.doraFor(it) }
                    val prev = notice
                    notice = if (prev != null && prev.id >= firstId)
                        Banner(noticeId++, prev.seat, prev.title + " · new bonus tile!", prev.body + "\n\nNEW BONUS TILE: " + text, "Bonus tiles now:", all, Palette.Gold)
                    else Banner(noticeId++, HUMAN, "New bonus tile opened! (#$n of 5)", text, "Bonus tiles now:", all, Palette.Gold)
                    scheduleNoticeEnd(noticeId - 1)
                }
            }
        }
    }

    /** After riichi, discard each drawn tile automatically instead of waiting for a tap. Off by default. */
    var autoRiichiDiscard by mutableStateOf(prefs.getBoolean("autoRiichiDiscard", false))
        private set
    fun setAutoRiichiDiscardPref(v: Boolean) { autoRiichiDiscard = v; prefs.edit().putBoolean("autoRiichiDiscard", v).apply(); if (v) runAi() }

    /** The tutor panel is folded into a one-line hint bar so the table has room. */
    var tutorCollapsed by mutableStateOf(prefs.getBoolean("tutorCollapsed", false))
        private set
    fun setTutorCollapsedPref(v: Boolean) { tutorCollapsed = v; prefs.edit().putBoolean("tutorCollapsed", v).apply() }
    /** Hides the end-of-hand screen so the final table can be studied. */
    var peekTable by mutableStateOf(false)
    /** The opponent whose hidden hand you tapped to look at, or -1. Cleared each new hand. */
    var peekSeat by mutableIntStateOf(-1)
    fun togglePeek(seat: Int) { peekSeat = if (peekSeat == seat) -1 else seat }

    /** Selected tab of the tutor panel: 0 move, 1 hand plan, 2 compare discards, 3 safety. */
    var tutorTab by mutableIntStateOf(0)

    /** Deeper analysis of the player's current decision, computed in the background. */
    var coach by mutableStateOf<CoachInfo?>(null)
        private set
    /** "Change of plan" messages for the current decision. */
    var planNotes by mutableStateOf<List<String>>(emptyList())
        private set
    private var coachJob: Job? = null
    private var coachSerial = -1
    private var prevMode: Coach.Mode? = null
    private var lastFamily: String? = null
    private var announcedFamily: String? = null

    /** Notes about computer players changing strategy, keyed by the event index they belong before. */
    val aiNotes = mutableListOf<Pair<Int, String>>()
    private val aiModes = arrayOfNulls<Coach.Mode>(4)
    private var aiSerial = -1

    fun setDifficultyPref(d: Difficulty) { difficulty = d; prefs.edit().putString("difficulty", d.name).apply() }
    fun setEastOnlyPref(v: Boolean) { eastOnly = v; prefs.edit().putBoolean("eastOnly", v).apply() }
    /** Whether the tutor's advice is on screen now. "You pick first" waits until you've selected a tile (or asked for a hint on a call). */
    fun tutorShows(g: Game): Boolean = when (tutorLevel) {
        TutorLevel.FULL -> true
        TutorLevel.HINTS -> hintShown
        TutorLevel.FIRST -> hintShown || (g.state.phase == Phase.DISCARD && selectedTile >= 0)
        TutorLevel.OFF -> false
    }
    fun setTutorPref(t: TutorLevel) { tutorLevel = t; hintShown = false; prefs.edit().putString("tutor", t.name).apply() }
    /** One tap in the top bar: full guidance → hints on request → no hints → full again. */
    fun cycleTutor() = setTutorPref(when (tutorLevel) { TutorLevel.FULL -> TutorLevel.FIRST; TutorLevel.FIRST -> TutorLevel.HINTS; TutorLevel.HINTS -> TutorLevel.OFF; TutorLevel.OFF -> TutorLevel.FULL })

    /** The buttons along the top of the game, in the order you chose; some can be hidden. */
    var barOrder by mutableStateOf(
        (prefs.getString("barOrder", null)?.split(",")?.filter { id -> BAR_ITEMS.any { it.first == id } } ?: emptyList())
            .let { saved -> saved + BAR_ITEMS.map { it.first }.filter { it !in saved } })
        private set
    var barHidden by mutableStateOf(prefs.getStringSet("barHidden", emptySet())!!.toSet())
        private set
    fun moveBarItem(id: String, by: Int) {
        val l = barOrder.toMutableList()
        val i = l.indexOf(id); val j = i + by
        if (i < 0 || j !in l.indices) return
        l[i] = l[j]; l[j] = id
        barOrder = l; prefs.edit().putString("barOrder", l.joinToString(",")).apply()
    }
    fun setBarShown(id: String, shown: Boolean) {
        barHidden = if (shown) barHidden - id else barHidden + id
        prefs.edit().putStringSet("barHidden", barHidden).apply()
    }
    fun resetBar() {
        barOrder = BAR_ITEMS.map { it.first }; barHidden = emptySet()
        prefs.edit().remove("barOrder").remove("barHidden").apply()
    }

    /** After one of your wins: each yaku in the hand and how many times you have made it (shown as "unlocked"). */
    var unlocks by mutableStateOf<List<Unlock>>(emptyList())
    fun setLabelsPref(v: Boolean) { labels = v; prefs.edit().putBoolean("labels", v).apply() }
    fun finishLesson() { lessonDone = true; prefs.edit().putBoolean("lessonDone", true).apply() }

    fun isNewTerm(id: String) = id !in seenTerms
    private fun markTermsSeen(ids: Collection<String>) {
        if (ids.all { it in seenTerms }) return
        seenTerms = seenTerms + ids
        prefs.edit().putStringSet("seenTerms", seenTerms).apply()
    }

    fun openGlossary() { glossaryFrom = screen; screen = Screen.GLOSSARY }

    fun newGame() {
        peekSeat = -1
        loop?.cancel()
        snapshots.clear()
        clearUndoFile()
        undoCount = 0
        paused = false
        undoneLabel = null
        game = Game.create(GameConfig(eastOnly = eastOnly, players = players))
        prefs.edit().putLong("gameStartedAt", System.currentTimeMillis()).apply()
        progress.update(viewModelScope) { progress.today().games++ }
        clearDeals()
        game?.let { markHandStart(it) }
        showDealTip()
        resetTurnUi()
        eventMark = 0
        screen = Screen.GAME
        changed()
        runAi()
    }

    fun resume() {
        if (game == null) {
            val data = runCatching { json.decodeFromString(SaveData.serializer(), saveFile.readText()) }.getOrNull()
            if (data == null) { saveFile.delete(); hasSave = false; return }
            difficulty = runCatching { Difficulty.valueOf(data.difficulty) }.getOrDefault(difficulty)
            game = Game(data.state)
            eventMark = maxOf(0, data.state.events.size - 4)
            loadUndoFile()
        }
        resetTurnUi()
        screen = Screen.GAME
        version++
        refreshCoach()
        refreshHandNow()
        runAi()
    }

    fun quitToHome() {
        loop?.cancel()
        saveNow()
        screen = Screen.HOME
    }

    private fun resetTurnUi() { selectedTile = -1; riichiMode = false; hintShown = false }

    private fun changed() {
        version++
        runCatching { recordProgress() }
        saveNow()
        refreshCoach()
        refreshHandNow()
        checkNoYakuWin()
    }

    /** Tests change the table by hand, then ask the screen to catch up. */
    internal fun refreshForTest() = changed()

    private var noYakuKey = ""

    /**
     * Your tiles form four sets and a pair, but there is no Tsumo or Ron button: explain why
     * (no yaku, or furiten) instead of leaving you wondering. Shown whatever the hint setting.
     */
    private fun checkNoYakuWin() {
        if (tutorLevel == TutorLevel.OFF) return
        val g = game ?: return
        val st = g.state
        if (HUMAN !in g.actors()) return
        val pl = st.players[HUMAN]
        val acts = g.legalActions(HUMAN)
        val c = pl.counts()
        val ron = st.phase == Phase.RESPOND && st.lastDiscard >= 0 && st.lastDiscarder != HUMAN
        val tile = when {
            st.phase == Phase.DISCARD && st.turn == HUMAN && pl.drawn >= 0 && Action.Tsumo !in acts && Shanten.isComplete(c, pl.melds.size) -> pl.drawn
            ron && Action.Ron !in acts && Shanten.isComplete(c.copyOf().also { it[st.lastDiscard]++ }, pl.melds.size) -> st.lastDiscard
            else -> return
        }
        val key = "${st.handSerial}|${st.events.size}"
        if (key == noYakuKey) return
        noYakuKey = key
        val furiten = ron && runCatching { g.isFuriten(HUMAN, listOf(tile)) }.getOrDefault(false)
        val open = !pl.isClosed
        val threats = Analysis.threats(st, HUMAN)
        val body = StringBuilder()
        if (furiten) {
            body.append("${Tiles.name(tile)} would complete your four sets and a pair, but you are furiten: one of your winning tiles is already in your own discards, so you may not win on someone else's discard. You can still win if you draw a winning tile yourself (Tsumo).")
        } else {
            body.append("${if (ron) "With ${PLAYER_NAMES[st.lastDiscarder]}'s ${Tiles.name(tile)}" else "With the ${Tiles.name(tile)} you drew"}, your tiles make four sets and a pair. But that is not enough: a winning hand also needs a yaku, a scoring pattern. This one has none, so the game does not offer ${if (ron) "Ron" else "Tsumo"}. ")
            if (open) body.append("Because you called pon or chi, your hand is open: riichi and \"win by self-draw\" (Menzen Tsumo) only count for closed hands. ")
            body.append("Yaku that also work in an open hand: a triplet of dragons, a triplet of your seat or the round wind, all simples (only 2 to 8), one suit (with or without honors), or all triplets. ")
            body.append(if (open) "Next time, call pon or chi only when it gives you one of those." else "With a closed hand, declaring riichi when you are one tile away gives you a yaku.")
        }
        if (threats.isNotEmpty()) body.append(" Right now ${threats.joinToString(" and ") { PLAYER_NAMES[it] }} ${if (threats.size == 1) "is" else "are"} in riichi: play safe tiles rather than chasing this hand.")
        notice = Banner(noticeId++, HUMAN, if (furiten) "Complete, but furiten" else "Complete shape, but no yaku", body.toString(),
            "Your tiles:", pl.hand.sorted() + (if (ron) listOf(tile) else emptyList()), Palette.Warn)
        scheduleNoticeEnd(noticeId - 1)
    }

    /** Starts the background analysis when it is the player's decision. */
    private fun refreshCoach(force: Boolean = false) {
        coachJob?.cancel()
        val g = game
        if (g == null || HUMAN !in g.actors()) { coach = null; planNotes = emptyList(); return }
        val st = g.state
        // A goal you chose stays until you change it; in focus training it follows the focus.
        if (st.handSerial != targetSerial) { st.focus?.let { f -> target = mahjong.engine.Focus.family(f) ?: f }; targetSerial = st.handSerial }
        if (st.handSerial != coachSerial) {
            coachSerial = st.handSerial
            prevMode = null; lastFamily = null; announcedFamily = null
        }
        // Work on a copy so the game can move on while the analysis runs.
        val text = runCatching { json.encodeToString(GameState.serializer(), st) }.getOrNull() ?: return
        val copy = runCatching { Game(json.decodeFromString(GameState.serializer(), text)) }.getOrNull() ?: return
        val v = version
        val tgt = target
        coachJob = viewModelScope.launch {
            val info = withContext(Dispatchers.Default) { runCatching { CoachInfo.compute(copy, tgt) }.getOrNull() } ?: return@launch
            if (version != v) return@launch
            coach = info
            guideTurn(info)
            val notes = ArrayList<String>()
            prevMode?.let { pm -> Coach.modeChangeNote(pm, info.mode, st, HUMAN, info.shanten, PLAYER_NAMES)?.let { notes.add(it) } }
            val fam = info.plans.firstOrNull()?.family
            val ann = announcedFamily
            if (fam != null && ann != null && fam != ann && fam == lastFamily && info.mode == Coach.Mode.ATTACK) {
                notes.add(Coach.targetChangeNote(ann, fam))
            }
            planNotes = notes
        }
    }

    /** The kind of hand the player chose to aim for (a yaku name), or null. Reset every hand. */
    var target by mutableStateOf<String?>(prefs.getString("goal", null))
        private set
    /** Shows the list of goals to choose from. */
    var goalPicker by mutableStateOf(false)
    private var targetSerial = -1
    fun chooseTarget(family: String?) {
        target = family
        prefs.edit().putString("goal", family).apply()
        targetSerial = game?.state?.handSerial ?: -1
        refreshCoach(force = true)
    }

    /** A saved position from just before one move, kept compressed. */
    private class Snapshot(val data: ByteArray, val frames: Int, val serial: Int, val label: String)
    private val snapshots = mutableListOf<Snapshot>()
    /** How many moves you can undo. */
    var undoCount by mutableIntStateOf(0)
        private set
    /** True after an undo: the game waits until you make a move or press Resume. */
    var paused by mutableStateOf(false)
        private set
    /** What the last undo took back. */
    var undoneLabel by mutableStateOf<String?>(null)
        private set

    private fun pack(text: String): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        java.util.zip.GZIPOutputStream(out).use { it.write(text.toByteArray()) }
        return out.toByteArray()
    }
    private fun unpack(b: ByteArray): String = java.util.zip.GZIPInputStream(b.inputStream()).use { it.readBytes().decodeToString() }

    /** Saves the position just before a move, so every move by anyone can be undone. */
    private fun saveBeforeMove(g: Game, label: String) {
        val text = runCatching { json.encodeToString(GameState.serializer(), g.state) }.getOrNull() ?: return
        val snap = Snapshot(pack(text), frames.size, g.state.handSerial, label)
        // The deal and your first decision can be the same position (when you are the dealer): keep one.
        snapshots.lastOrNull()?.let { if (it.serial == snap.serial && it.data.contentEquals(snap.data)) return }
        snapshots.add(snap)
        while (snapshots.size > 4000) snapshots.removeAt(0)
        undoCount = snapshots.size
        appendUndoFile(snap)
    }

    // ----- the undo history is also kept on the phone, so it survives the app being closed -----

    private val undoFile = File(app.filesDir, "undo.bin")
    /** File length after each record, so popping a record can shrink the file. */
    private val undoOffsets = ArrayList<Long>()

    private fun appendUndoFile(s: Snapshot) {
        val label = s.label.toByteArray()
        // Small and only on your own moves, so it is written straight away.
        run {
            runCatching {
                undoFile.parentFile?.mkdirs()
                java.io.DataOutputStream(java.io.FileOutputStream(undoFile, true).buffered()).use { out ->
                    out.writeInt(s.serial); out.writeInt(s.frames)
                    out.writeInt(label.size); out.write(label)
                    out.writeInt(s.data.size); out.write(s.data)
                }
                undoOffsets.add(undoFile.length())
            }
        }
    }

    private fun popUndoFile() {
        run {
            runCatching {
                if (undoOffsets.isNotEmpty()) undoOffsets.removeAt(undoOffsets.size - 1)
                java.io.RandomAccessFile(undoFile, "rw").use { it.setLength(undoOffsets.lastOrNull() ?: 0L) }
            }
        }
    }

    private fun clearUndoFile() {
        runCatching { undoOffsets.clear(); undoFile.delete() }
    }

    /** Reads the undo history back after the app was closed. */
    private fun loadUndoFile() {
        snapshots.clear()
        undoOffsets.clear()
        runCatching {
            if (!undoFile.exists()) return@runCatching
            java.io.DataInputStream(undoFile.inputStream().buffered()).use { inp ->
                var pos = 0L
                while (true) {
                    val serial = try { inp.readInt() } catch (e: java.io.EOFException) { break }
                    val fr = inp.readInt()
                    val label = ByteArray(inp.readInt()).also { inp.readFully(it) }
                    val data = ByteArray(inp.readInt()).also { inp.readFully(it) }
                    pos += 16 + label.size + data.size
                    snapshots.add(Snapshot(data, fr, serial, label.decodeToString()))
                    undoOffsets.add(pos)
                }
            }
        }
        while (snapshots.size > 4000) snapshots.removeAt(0)
        undoCount = snapshots.size
    }

    private fun moveLabel(g: Game, p: Int, a: Action): String {
        val who = if (p == HUMAN) "your" else PLAYER_NAMES[p] + "'s"
        val tile = g.state.lastDiscard
        return when (a) {
            is Action.Discard -> "$who discard of ${Tiles.name(a.tile)}"
            is Action.Riichi -> "$who riichi (discarding ${Tiles.name(a.tile)})"
            Action.Pon -> "$who pon on ${Tiles.name(tile)}"
            is Action.Chi -> "$who chi on ${Tiles.name(tile)}"
            Action.OpenKan, is Action.ClosedKan, is Action.AddedKan -> "$who kan"
            Action.Ron -> "$who Ron on ${Tiles.name(tile)}"
            Action.Tsumo -> "$who Tsumo"
            Action.Pass -> if (p == HUMAN) "your pass" else "the next draw"
        }
    }

    /** Takes back the last move, whoever made it. Repeat to go further back, into earlier hands too. */
    fun undo() = undo(intoPreviousHand = false)

    /** Set when the next undo would leave this hand; the screen then asks before going on. */
    var askUndoPrevious by mutableStateOf(false)

    /** Answer to "go back to the previous hand?". */
    fun answerUndoPrevious(yes: Boolean) {
        askUndoPrevious = false
        if (yes) undo(intoPreviousHand = true)
    }

    /** True when undo has reached the deal of this hand: going further means the previous hand. */
    val undoAtHandStart: Boolean get() = snapshots.lastOrNull()?.serial.let { it != null && it != game?.state?.handSerial }

    private fun undo(intoPreviousHand: Boolean) {
        val top = snapshots.lastOrNull() ?: return
        val leavingHand = top.serial != game?.state?.handSerial
        if (leavingHand && !intoPreviousHand) { askUndoPrevious = true; return }
        val snap = snapshots.removeLastOrNull() ?: return
        popUndoFile()
        if (leavingHand) clearDeals()
        loop?.cancel()
        notice = null
        startPanel = false
        if (game?.state?.handSerial == worthSerial) markWorthBaseline()
        peekTable = false
        val st = json.decodeFromString(GameState.serializer(), unpack(snap.data))
        game = Game(st)
        if (snap.serial == framesSerial) { while (frames.size > snap.frames) frames.removeAt(frames.size - 1) }
        else { frames.clear(); framesSerial = -1 }
        savedSerial = -1
        eventMark = maxOf(0, st.events.size - 3)
        resetTurnUi()
        undoCount = snapshots.size
        undoneLabel = snap.label
        paused = false
        // Back at the deal: show the starting-hand panel again, so you can reshuffle or start.
        if (snap.label.startsWith(DEAL_LABEL)) { startPanel = true; startPanelId++ }
        changed()
        runAi()
    }

    // ----- the deal of each hand -----

    /** Adds "the deal" to the undo history, so undo can always come back to the start of the hand. */
    private fun markHandStart(g: Game) = saveBeforeMove(g, "$DEAL_LABEL ${g.state.handName}")

    /** Every deal of this hand (the first one and each reshuffle), so you can go back to an earlier one. */
    private val deals = ArrayList<ByteArray>()
    /** Which of [deals] is on the table now. */
    var dealIndex by mutableIntStateOf(0)
        private set
    /** How many deals this hand has had so far. */
    var dealCount by mutableIntStateOf(1)
        private set

    /** How many tiles from ready your starting hand was in each deal (0 = ready), same order as [deals]. */
    val dealAway = mutableStateListOf<Int>()

    private fun clearDeals() { deals.clear(); dealAway.clear(); dealIndex = 0; dealCount = 1; reshuffles = 0 }

    /** How many tiles your starting hand is from ready (0 = ready, -1 = already complete). */
    fun tilesFromReady(st: GameState): Int {
        val pl = st.players[HUMAN]
        // All the tiles you hold, so it matches the hand header (the dealer starts with 14).
        return runCatching { Shanten.shanten(pl.counts(), pl.melds.size) }.getOrDefault(0)
    }

    /** Shuffle toward the goal you picked (true), or a plain random shuffle (false, the default). */
    var shuffleTowardGoal by mutableStateOf(prefs.getBoolean("shuffleTowardGoal", false))
        private set
    fun setShuffleTowardGoalPref(v: Boolean) { shuffleTowardGoal = v; prefs.edit().putBoolean("shuffleTowardGoal", v).apply() }

    // ----- extras: each can be switched on in the settings; all are off by default (the classic game) -----

    /** 💰 What your hand is worth, under your tiles (and per discard, with 🧮). */
    var showWorth by mutableStateOf(prefs.getBoolean("xWorth", false)); private set
    fun setShowWorthPref(v: Boolean) { showWorth = v; prefs.edit().putBoolean("xWorth", v).apply() }
    /** "N tiles from ready" next to "Your hand". */
    var showReady by mutableStateOf(prefs.getBoolean("xReady", false)); private set
    fun setShowReadyPref(v: Boolean) { showReady = v; prefs.edit().putBoolean("xReady", v).apply() }
    /** Extra shuffle tools: deal history (first, previous, next) and shuffling toward a goal. The plain Reshuffle button is always there. */
    var shuffleTools by mutableStateOf(prefs.getBoolean("xShuffle", false)); private set
    fun setShuffleToolsPref(v: Boolean) { shuffleTools = v; prefs.edit().putBoolean("xShuffle", v).apply() }
    /** A notice each time a kan opens a new bonus tile. */
    var doraNotice by mutableStateOf(prefs.getBoolean("xDoraNotice", false)); private set
    fun setDoraNoticePref(v: Boolean) { doraNotice = v; prefs.edit().putBoolean("xDoraNotice", v).apply() }

    /** True when every extra is on. */
    val allExtras: Boolean get() = showWorth && showReady && shuffleTools && doraNotice && guided
    /** Switches every extra on or off at once. */
    fun setAllExtras(v: Boolean) {
        setShowWorthPref(v); setShowReadyPref(v); setShuffleToolsPref(v); setDoraNoticePref(v); setGuidedPref(v)
    }

    /** True while nobody has discarded yet in this hand, so it can still be dealt again. Always on, like the classic game. */
    val canReshuffle: Boolean
        get() = game?.state?.let { st -> st.phase == Phase.DISCARD && st.players.all { it.discards.isEmpty() && it.melds.isEmpty() } } == true
    /** How many times this hand has been dealt again. */
    var reshuffles by mutableIntStateOf(0)
        private set

    /**
     * Deals the current hand again (same round, dealer and scores). A practice "cheat".
     * With [shuffleTowardGoal] on and a goal picked, it deals several times and keeps the hand that suits the goal best.
     */
    fun reshuffle() {
        val g = game ?: return
        if (!canReshuffle) return
        loop?.cancel()
        if (deals.isEmpty()) { deals.add(packState(g.state)); dealAway.add(tilesFromReady(g.state)) }
        dropDealSnapshot(g)
        val goal = target
        if (shuffleTools && shuffleTowardGoal && goal != null && focus == null) g.dealToward(40) { mahjong.engine.Goals.dealScore(goal, it, HUMAN) }
        else g.startHand()
        deals.add(packState(g.state))
        dealAway.add(tilesFromReady(g.state))
        dealIndex = deals.size - 1
        afterDeal(g)
    }

    /** Puts an earlier deal of this hand back on the table: [i] = 0 is the first deal. */
    fun goToDeal(i: Int) {
        val g0 = game ?: return
        if (!canReshuffle || i !in deals.indices || i == dealIndex) return
        loop?.cancel()
        dropDealSnapshot(g0)
        val st = json.decodeFromString(GameState.serializer(), unpack(deals[i]))
        val g = Game(st)
        game = g
        dealIndex = i
        afterDeal(g)
    }

    private fun packState(st: GameState) = pack(json.encodeToString(GameState.serializer(), st))

    /** The deal being replaced is no longer a place undo should return to. */
    private fun dropDealSnapshot(g: Game) {
        while (snapshots.lastOrNull()?.serial == g.state.handSerial) { snapshots.removeAt(snapshots.size - 1); popUndoFile() }
        undoCount = snapshots.size
    }

    private fun afterDeal(g: Game) {
        dealCount = deals.size
        reshuffles = deals.size - 1
        markHandStart(g)
        frames.clear(); framesSerial = -1
        eventMark = 0
        undoneLabel = null
        paused = false
        resetTurnUi()
        changed()
        runAi()
    }

    /** Lets the game carry on after undoing. */
    fun resumePlay() {
        paused = false
        undoneLabel = null
        runAi()
    }

    /** Live picture of the player's own hand, kept up to date after every draw, discard and call. */
    var handNow by mutableStateOf<HandNow?>(null)
        private set
    private var handNowKey = ""
    /** "↑ +10,500: new bonus tile 8-sou from your Kan": why the 💰 value just changed. */
    var worthNote by mutableStateOf<String?>(null)
    private var worthSerial = -1
    private var worthDora = 0
    private var worthKans = 0
    private var worthPts: Int? = null

    /** Remembers the hand's value as it is now, so the next change can say what caused it. */
    private fun markWorthBaseline() {
        val st = game?.state ?: return
        worthSerial = st.handSerial
        worthPts = handNow?.value?.points
        worthDora = st.revealedDora.size
        worthKans = st.players[HUMAN].melds.count { it.type.name.contains("KAN") }
    }
    private var handNowJob: Job? = null

    private fun refreshHandNow() {
        val g = game ?: return
        val pl = g.state.players[HUMAN]
        val key = "${g.state.handSerial}|${pl.hand.sorted()}|${pl.melds.size}|${pl.discards.size}|${g.state.doraRevealed}|${pl.riichi}"
        if (key == handNowKey) return
        handNowKey = key
        handNowJob?.cancel()
        val copy = runCatching { Game(json.decodeFromString(GameState.serializer(), json.encodeToString(GameState.serializer(), g.state))) }.getOrNull() ?: return
        val st = g.state
        val kans = pl.melds.count { it.type.name.contains("KAN") }
        handNowJob = viewModelScope.launch {
            val hn = withContext(Dispatchers.Default) { runCatching { HandNow.compute(copy) }.getOrNull() } ?: return@launch
            if (handNowKey != key) return@launch
            handNow = hn
            // Why the value moved since just before your last action: a new bonus tile, your kan, or the move itself.
            val now = hn.value?.points
            val prevPts = worthPts
            worthNote = if (worthSerial != st.handSerial || prevPts == null || now == null || now == prevPts) null else {
                val d = now - prevPts
                val newDora = st.revealedDora.drop(worthDora).map { Tiles.doraFor(it) }
                val why = buildList {
                    if (newDora.isNotEmpty()) add("new bonus tile ${newDora.joinToString(", ") { Tiles.name(it) }}" + if (kans > worthKans) " from your Kan" else " from a Kan")
                    else if (kans > worthKans) add("your Kan")
                }.ifEmpty { listOf("your last move changed the best plan") }
                (if (d > 0) "↑ +" else "↓ −") + fmt(kotlin.math.abs(d)) + ": " + why.joinToString(", ")
            }
            // First value of a hand: it becomes the baseline.
            if (worthSerial != st.handSerial) markWorthBaseline()
        }
    }

    /** Remembers the plan the player had when they acted, to notice changes next turn. */
    private fun commitCoach() {
        val info = coach ?: return
        if (game?.state?.phase != Phase.DISCARD) return
        prevMode = info.mode
        val fam = info.plans.firstOrNull()?.family ?: return
        if (announcedFamily == null || planNotes.any { it.startsWith("Change of plan: your best hand") }) announcedFamily = fam
        lastFamily = fam
    }

    /** Records when a computer player switches between attacking and folding. */
    private fun noteAiMode(g: Game, p: Int) {
        val st = g.state
        if (st.handSerial != aiSerial) { aiSerial = st.handSerial; aiNotes.clear(); aiModes.fill(null) }
        val now = runCatching { Coach.aiMode(g, p, difficulty) }.getOrNull() ?: return
        val prev = aiModes[p]
        if (prev != null) Coach.aiModeNote(prev, now, st, p, PLAYER_NAMES)?.let { aiNotes.add(st.events.size to it) }
        aiModes[p] = now
    }

    /** Saves the game. [sync] writes straight away (used when the app goes into the background). */
    fun saveNow(sync: Boolean = false) {
        val g = game ?: return
        if (g.state.phase == Phase.GAME_END) {
            hasSave = false
            viewModelScope.launch(io) { saveFile.delete() }
            return
        }
        // A failed save must never interrupt the game.
        val text = runCatching { json.encodeToString(SaveData.serializer(), SaveData(g.state, difficulty.name)) }.getOrNull() ?: return
        hasSave = true
        val write = {
            runCatching {
                saveFile.parentFile?.mkdirs()
                val tmp = File(saveFile.path + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(saveFile)
            }
        }
        if (sync) synchronized(saveFile) { write() } else viewModelScope.launch(io) { synchronized(saveFile) { write() } }
    }

    /** Advice for the human's current decision, or null when it is not their move. */
    fun advice(): Advice? {
        val g = game ?: return null
        if (HUMAN !in g.actors()) return null
        return Tutor.advise(g, HUMAN, PLAYER_NAMES)
    }

    fun humanAct(a: Action) {
        val g = game ?: return
        if (a !in g.legalActions(HUMAN)) return
        advice()?.let { markTermsSeen(it.terms) }
        commitCoach()
        paused = false
        undoneLabel = null
        eventMark = g.state.events.size
        // Putting your tile down (or calling) moves the game on: an opponent's riichi or call notice doesn't need a tap,
        // and at the start of a hand there is no need to press Start.
        notice = null
        startPanel = false
        if (game?.state?.handSerial == worthSerial) markWorthBaseline()
        doAct(g, HUMAN, a, humanThought(g, a))
        guideSay = null; guidePick = -1
        resetTurnUi()
        changed()
        runAi()
    }

    // ----- the guided tutor: it picks your tile, says why, and talks you through other choices -----

    /** Guided tutor: on your turn it selects a tile for you and explains it in a speech bubble. */
    var guided by mutableStateOf(prefs.getBoolean("guided", false))
        private set
    fun setGuidedPref(v: Boolean) {
        guided = v; prefs.edit().putBoolean("guided", v).apply()
        if (!v) { guideSay = null; tts?.stop() } else { guideKey = ""; coach?.let { guideTurn(it) } }
    }
    /** The guide reads what it says out loud. */
    var guideSpeaks by mutableStateOf(prefs.getBoolean("guideSpeaks", true))
        private set
    fun setGuideSpeaksPref(v: Boolean) {
        guideSpeaks = v; prefs.edit().putBoolean("guideSpeaks", v).apply()
        if (!v) tts?.stop() else guideSay?.let { speak(it.spoken) }
    }
    /** What the guide is saying right now (null: no bubble). */
    var guideSay by mutableStateOf<GuideSay?>(null)
    /** The tile the guide picked this turn. */
    var guidePick by mutableIntStateOf(-1)
        private set
    private var guideKey = ""

    private fun guideTurn(info: CoachInfo) {
        if (!guided || tutorLevel == TutorLevel.OFF || autoPlay) return
        val g = game ?: return
        val st = g.state
        val key = "${st.handSerial}|${st.events.size}|${st.phase}|$target"
        if (key == guideKey) return
        guideKey = key
        val adv = advice()
        val say = runCatching { Guide.onTurn(st, info, adv, target) }.getOrNull() ?: return
        guidePick = if (say.kind == GuideSay.Kind.PICK) say.tile else -1
        // "You pick first": never choose the tile for you.
        if (guidePick >= 0 && tutorLevel != TutorLevel.FIRST) selectedTile = guidePick
        guideSay = say
        speak(say.spoken)
    }

    private fun guideOnSelect(tile: Int) {
        if (!guided || guidePick < 0) return
        val info = coach ?: return
        val g = game ?: return
        val say = runCatching { Guide.onSelect(g.state, info, guidePick, tile, target) }.getOrNull() ?: return
        guideSay = say
        speak(say.spoken)
    }

    private var tts: android.speech.tts.TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null

    /** Reads [text] out loud with the phone's voice, when the guide's voice is on. */
    private fun speak(text: String) {
        if (!guideSpeaks) return
        val engine = tts ?: runCatching {
            android.speech.tts.TextToSpeech(getApplication()) { status ->
                ttsReady = status == android.speech.tts.TextToSpeech.SUCCESS
                if (ttsReady) {
                    runCatching { tts?.language = java.util.Locale.US }
                    pendingSpeech?.let { tts?.speak(it, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "guide") }
                    pendingSpeech = null
                }
            }
        }.getOrNull()?.also { tts = it } ?: return
        if (ttsReady) engine.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "guide") else pendingSpeech = text
    }

    override fun onCleared() {
        runCatching { tts?.shutdown() }
        super.onCleared()
    }

    /** Tap on a tile in the player's hand: first tap selects, second tap discards. */
    fun tapTile(tile: Int) {
        val g = game ?: return
        val acts = g.legalActions(HUMAN)
        val wanted: Action = if (riichiMode) Action.Riichi(tile) else Action.Discard(tile)
        if (wanted !in acts) return
        // In riichi the drawn tile is the only possible discard, so one tap is enough.
        val locked = g.state.players[HUMAN].riichi && acts.count { it is Action.Discard } == 1
        if (selectedTile == tile || locked) humanAct(wanted) else { selectedTile = tile; guideOnSelect(tile) }
    }

    fun nextHand() {
        val g = game ?: return
        if (g.state.phase != Phase.HAND_END) return
        paused = false
        undoneLabel = null
        g.nextHand()
        unlocks = emptyList()
        peekSeat = -1
        clearDeals()
        if (g.state.phase != Phase.GAME_END) markHandStart(g)
        peekTable = false
        aimForFocus()
        notice = null
        if (g.state.phase != Phase.GAME_END) showDealTip()
        eventMark = 0
        resetTurnUi()
        changed()
        runAi()
    }

    /** Plays the computer seats (and the forced discards of a human in riichi) until the human must decide. */
    private fun runAi() {
        loop?.cancel()
        loop = viewModelScope.launch {
            while (true) {
                // Hold the game while a yaku card or a notice is on screen.
                while (paused || (startPanel && (startWaits || noticeMode != NoticeMode.OFF)) || (notice != null && noticeMode != NoticeMode.OFF)) delay(100)
                val g = game ?: break
                val st = g.state
                if (st.phase == Phase.HAND_END || st.phase == Phase.GAME_END) break
                val actors = g.actors()
                if (st.phase == Phase.RESPOND) {
                    // Computer players answer at once; their answers stay hidden until everyone has decided.
                    val bots = actors.filter { it != HUMAN }
                    if (bots.isEmpty()) {
                        if (!autoPlay) break
                        delay(aiDelay * 2)
                        if (!autoPlay || HUMAN !in g.actors()) continue
                        val adv = Tutor.advise(g, HUMAN, PLAYER_NAMES)
                        val a = adv?.recommended ?: g.legalActions(HUMAN).first()
                        autoNote = adv?.let { "${it.headline} ${it.reason}" }
                        eventMark = st.events.size
                        doAct(g, HUMAN, a, humanThought(g, a))
                        changed()
                        continue
                    }
                    for (p in bots) { val a = focusFilter(p, Ai.decide(g, p, difficulty)); doAct(g, p, a, Reader.thought(g, p, a, PLAYER_NAMES)) }
                    changed()
                    continue
                }
                val p = actors.first()
                if (p == HUMAN) {
                    val acts = g.legalActions(HUMAN)
                    val forced = autoRiichiDiscard && st.players[HUMAN].riichi && acts.size == 1
                    if (!forced && !autoPlay) break
                    delay(if (forced) aiDelay else aiDelay * 2)
                    if (!forced && (!autoPlay || HUMAN !in g.actors())) continue
                    val a = if (forced) acts[0] else {
                        val adv = Tutor.advise(g, HUMAN, PLAYER_NAMES)
                        autoNote = adv?.let { "${it.headline} ${it.reason}" }
                        adv?.recommended ?: acts[0]
                    }
                    eventMark = st.events.size
                    doAct(g, HUMAN, a, humanThought(g, a))
                } else {
                    delay(aiDelay)
                    noteAiMode(g, p)
                    val a = focusFilter(p, Ai.decide(g, p, difficulty))
                    doAct(g, p, a, Reader.thought(g, p, a, PLAYER_NAMES))
                }
                changed()
            }
        }
    }
}

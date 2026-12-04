package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** One step on the way to playing well: what to learn, how, and when it counts as done. */
class RoadStep(
    val title: String,
    val why: String,
    val how: List<String>,
    val doneWhen: String,
    val progress: String,
    val done: Boolean,
    val button: String,
    val go: () -> Unit,
)

fun roadmap(vm: GameViewModel): List<RoadStep> {
    val p = vm.progress
    val d = p.data
    val q = { k: String -> d.quiz[k] ?: 0 }
    val hands = p.handsPlayed
    val dealRate = if (hands == 0) 0 else p.dealtIn * 100 / hands
    return listOf(
        RoadStep("1. The tiles and the goal",
            "Know the three suits, the honour tiles, and that a hand is 4 sets and a pair.",
            listOf("Do the Lesson once.", "Sets are runs (4‑5‑6 of one suit) or three of a kind."),
            "Lesson finished", if (vm.lessonDone) "Done" else "Not started", vm.lessonDone, "Lesson") { vm.screen = Screen.LESSON },
        RoadStep("2. See your winning tiles",
            "When you're one tile from winning, know exactly which tiles win, including the hidden second way to group your tiles.",
            listOf("Quiz → \"Winning tile\".", "In a game, tap ▦ Group and ⇄ Other way to see every grouping."),
            "5 right answers", "${minOf(q("wait"), 5)} of 5", q("wait") >= 5, "Winning-tile quiz") { vm.screen = Screen.QUIZ },
        RoadStep("3. Discard well",
            "Throw the tile that helps least: lonely honours and edge tiles first, keep runs‑in‑progress and pairs.",
            listOf("Discard practice: just you and the wall.", "Quiz → \"Best discard\".", "Watch \"N tiles from ready\" go down."),
            "3 practice hands, or 5 right answers", "${minOf(d.drills, 3)} of 3 hands · ${minOf(q("discard"), 5)} of 5 answers",
            d.drills >= 3 || q("discard") >= 5, "Discard practice") { vm.screen = Screen.DRILL },
        RoadStep("4. Every win needs a yaku",
            "A complete hand can't win without a scoring pattern. Learn the easy ones: Riichi, All Simples (only 2‑8), a triplet of dragons or your wind.",
            listOf("Words & yaku: read the first few.", "Quiz → \"Name the yaku\"."),
            "5 right answers", "${minOf(q("yaku"), 5)} of 5", q("yaku") >= 5, "Yaku quiz") { vm.screen = Screen.QUIZ },
        RoadStep("5. Riichi, waits and furiten",
            "Keep your hand closed, declare riichi when ready, and don't wait on a tile you already threw (furiten).",
            listOf("Play games with the tutor on.", "Before riichi, check the FURITEN label and how many winning tiles are left."),
            "Win a hand with riichi", "${minOf(d.riichiWins, 1)} of 1", d.riichiWins >= 1, "Play a game") { vm.newGame() },
        RoadStep("6. Calling: pon and chi",
            "Calling makes sets faster but opens your hand: riichi is gone. Only call when the hand keeps a yaku (dragons, your wind, All Simples, one suit).",
            listOf("Focus training → a dragon triplet or All Simples.", "If the app says \"no yaku\" after a call, don't make it."),
            "Win an open hand", "${minOf(d.openWins, 1)} of 1", d.openWins >= 1, "Focus training") { vm.screen = Screen.FOCUS },
        RoadStep("7. Read the other players",
            "Their discards tell you what they don't need. When someone declares riichi, stop and play safe.",
            listOf(
                "Safest: tiles the riichi player already discarded (they can't win on them: furiten).",
                "Next: tiles discarded by everyone after the riichi, and honours already seen 2-3 times.",
                "Suji: if they threw 4, then 1 and 7 of that suit are safer (same for 5 → 2, 8 and 6 → 3, 9).",
                "Calls show their plan: three dragon calls? Hold dragons. Many tiles of one suit called? Don't feed that suit.",
                "In a game, open the \"Read opponents\" tab, and watch the coloured bars under your tiles (red = dangerous).",
            ),
            "20 hands, dealing in to 15% or fewer", "$hands of 20 hands · dealt in ${dealRate}%",
            hands >= 20 && dealRate <= 15, "Play a game") { vm.newGame() },
        RoadStep("8. Count your points",
            "Han come from yaku and bonus tiles, fu from the shape. Together they set the payment.",
            listOf("How scoring works, with the calculator.", "In a game, tap 🧮 next to 💰 to see how the points are formed."),
            "Open the scoring guide and win 3 hands", "${if (d.scoringOpened) "guide opened" else "guide not opened"} · ${minOf(p.handsWon, 3)} of 3 wins",
            d.scoringOpened && p.handsWon >= 3, "How scoring works") { vm.openScoring() },
        RoadStep("9. Whole games: push or fold",
            "Over a full game, decide each hand: chase a win (push) or play safe (fold). Push with a good, ready hand; fold with a slow, cheap one against riichi.",
            listOf("Play East-only games against 3 opponents.", "After each game, look back at your biggest losses."),
            "Finish 5 games", "${minOf(d.gamesFinished, 5)} of 5", d.gamesFinished >= 5, "Play a game") { vm.newGame() },
    )
}

@Composable
fun ProgressScreen(vm: GameViewModel) {
    val p = vm.progress
    @Suppress("UNUSED_VARIABLE") val rev = p.rev
    val steps = roadmap(vm)
    val next = steps.indexOfFirst { !it.done }
    var open by remember { mutableStateOf(if (next >= 0) next else -1) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("My progress", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            // Totals
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("🏆", fmt(p.handsWon), "hands won", Modifier.weight(1f))
                Stat("💰", fmt(p.pointsWon), "points won", Modifier.weight(1f))
                Stat("🀄", fmt(p.handsPlayed), "hands played", Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("🔥", "${p.streak()}", if (p.streak() == 1) "day streak" else "days streak", Modifier.weight(1f).testTag("streak"))
                Stat("⭐", "${p.data.bestStreak}", "best streak", Modifier.weight(1f))
                Stat("🎲", "${p.gamesPlayed}", if (p.gamesPlayed == 1) "game started" else "games started", Modifier.weight(1f))
            }
            val rate = if (p.handsPlayed == 0) "–" else "${p.handsWon * 100 / p.handsPlayed}%"
            Text("Win rate $rate · ${p.daysPlayed} days played · ${p.minutes} min in total · ${p.data.gamesFinished} ${if (p.data.gamesFinished == 1) "game" else "games"} finished",
                color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

            // Today and the daily target
            SectionLabel("TODAY")
            val t = p.day(LocalDate.now()) ?: DayStat()
            Text("${t.won} ${if (t.won == 1) "win" else "wins"} today from ${t.hands} hands" + if (t.points > 0) " · +${fmt(t.points)} points" else "",
                color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("today"))
            val mins = t.seconds / 60
            Bar("⏱ $mins of ${ProgressStore.DAILY_MINUTES} min", mins.toFloat() / ProgressStore.DAILY_MINUTES)
            Bar("🀄 ${t.hands} of ${ProgressStore.DAILY_HANDS} hands", t.hands.toFloat() / ProgressStore.DAILY_HANDS)
            Text(
                if (mins >= ProgressStore.DAILY_MINUTES || t.hands >= ProgressStore.DAILY_HANDS) "Today's practice is done. Come back tomorrow to keep your streak 🔥"
                else "Play a little every day to keep your streak going.",
                color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))

            // Last 7 days
            SectionLabel("LAST 7 DAYS (WINS / HANDS)")
            val week = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()) }
            val most = maxOf(1, week.maxOf { p.day(it)?.hands ?: 0 })
            Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                for (d in week) {
                    val s = p.day(d)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${s?.won ?: 0}/${s?.hands ?: 0}", color = Palette.InkDim, fontSize = 10.sp)
                        Box(Modifier.fillMaxWidth().height((48f * (s?.hands ?: 0) / most).coerceAtLeast(2f).dp).clip(RoundedCornerShape(4.dp)).background(Palette.FeltLight), contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth().height((48f * (s?.won ?: 0) / most).dp).background(Palette.Gold))
                        }
                        Text(d.dayOfWeek.name.take(2).lowercase().replaceFirstChar { it.uppercase() }, color = if (d == LocalDate.now()) Palette.Gold else Palette.InkDim, fontSize = 10.sp)
                    }
                }
            }

            // How much to play
            SectionLabel("HOW MUCH TO PLAY")
            Text(
                "About ${ProgressStore.DAILY_MINUTES} minutes a day (one short East-only game, or 6-8 hands), most days of the week. " +
                    "Little and often beats a long session now and then: your eye for shapes grows between sessions.\n\n" +
                    "• About 100 hands (2-3 weeks): the rules feel natural and you see your winning tiles.\n" +
                    "• About 500 hands (2-3 months): you discard quickly and play safe against riichi.\n" +
                    "• 1,000+ hands: you read the table, count points and choose when to push or fold.",
                color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp,
            )
            Bar("Hands played: ${fmt(p.handsPlayed)} of the first 100", p.handsPlayed / 100f)

            // Roadmap
            SectionLabel("ROADMAP: WHAT TO LEARN NEXT")
            Text("Work through the steps in order. Tap a step to see how to practise it. Steps tick themselves off as you play.",
                color = Palette.InkDim, fontSize = 12.sp)
            steps.forEachIndexed { i, s ->
                val isNext = i == next
                Column(
                    Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (isNext) Palette.FeltLight else Palette.Panel)
                        .border(if (isNext) 2.dp else 0.dp, if (isNext) Palette.Gold else Color.Transparent, RoundedCornerShape(12.dp))
                        .testTag("step-$i")
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .clickable { open = if (open == i) -1 else i }) {
                        Text(if (s.done) "✅" else if (isNext) "👉" else "⬜", fontSize = 18.sp)
                        Column(Modifier.weight(1f).padding(start = 8.dp)) {
                            Text(s.title, color = if (s.done) Palette.Good else Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(if (s.done) "Done" else (if (isNext) "NEXT · " else "") + s.progress, color = if (isNext) Palette.Gold else Palette.InkDim, fontSize = 12.sp)
                        }
                        Text(if (open == i) "▲" else "▼", color = Palette.InkDim, fontSize = 12.sp)
                    }
                    if (open == i) {
                        Text(s.why, color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
                        for (h in s.how) Text("• $h", color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp))
                        Text("Ticks off when: ${s.doneWhen}.", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        BigButton(s.button, s.go, Modifier.padding(top = 8.dp).fillMaxWidth().testTag("step-go-$i"))
                    }
                }
            }
            Box(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Stat(icon: String, value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(icon, fontSize = 18.sp)
        Text(value, color = Palette.Gold, fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1)
        Text(label, color = Palette.InkDim, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun Bar(label: String, fraction: Float) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(label, color = Palette.Ink, fontSize = 13.sp)
        Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Palette.FeltLight)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(8.dp).background(if (fraction >= 1f) Palette.Good else Palette.Gold))
        }
    }
}

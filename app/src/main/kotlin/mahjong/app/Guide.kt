package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Action
import mahjong.engine.Advice
import mahjong.engine.Analysis
import mahjong.engine.GameState
import mahjong.engine.Phase
import mahjong.engine.Tiles

/** One thing the guide says: the words, where to look, and the tile it is talking about. */
class GuideSay(val text: String, val look: String?, val tile: Int, val kind: Kind) {
    enum class Kind { PICK, COMPARE, CALL, WIN, INFO }

    /** The words as they are read out loud. */
    val spoken: String
        get() = (text + (look?.let { " Look at $it." } ?: ""))
            .replace("·", ",").replace("→", "to").replace("–", " to ").replace(Regex("[^\\p{L}\\p{N}\\s.,!?:;'()%-]"), "")
}

/** The guided tutor: picks your discard, says why, and explains how any other tile you pick compares. */
object Guide {
    private fun away(s: Int) = when { s < 0 -> "complete"; s == 0 -> "ready"; s == 1 -> "1 tile from ready"; else -> "$s tiles from ready" }
    private fun pct(x: Double) = "%.0f%%".format(x * 100)

    /** Keeps the first sentences, so the guide stays short enough to read and to hear. */
    private fun short(s: String, max: Int = 260): String {
        if (s.length <= max) return s
        val parts = s.split(Regex("(?<=[.!?])\\s+"))
        val out = StringBuilder()
        for (p in parts) { if (out.isNotEmpty() && out.length + p.length > max) break; if (out.isNotEmpty()) out.append(' '); out.append(p) }
        return out.toString()
    }

    /** The tile the guide picks this turn: your goal's tile when you chose a goal, otherwise the tutor's best discard. */
    fun pickTile(info: CoachInfo, adv: Advice?): Int {
        val rec = when (val r = adv?.recommended) { is Action.Discard -> r.tile; is Action.Riichi -> r.tile; else -> -1 }
        return info.target?.tile ?: rec
    }

    /** What the guide says when your decision comes up. */
    fun onTurn(st: GameState, info: CoachInfo, adv: Advice?, goal: String?): GuideSay? {
        adv ?: return null
        val pl = st.players[HUMAN]
        val rec = adv.recommended
        if (rec == Action.Tsumo) return GuideSay("You can win! Your drawn tile completes the hand. Tap Tsumo.", "the Tsumo button", -1, GuideSay.Kind.WIN)
        if (rec == Action.Ron) return GuideSay("You can win on that discard! Tap Ron.", "the Ron button", -1, GuideSay.Kind.WIN)
        if (st.phase == Phase.RESPOND) {
            val tile = st.lastDiscard
            val who = PLAYER_NAMES.getOrNull(st.lastDiscarder) ?: "Someone"
            return GuideSay("$who discarded ${Tiles.name(tile)}. I'd ${adv.headline.replaceFirstChar { it.lowercase() }}. ${short(adv.reason, 220)}",
                "${who}'s discard and your matching tiles", tile, GuideSay.Kind.CALL)
        }
        if (st.phase != Phase.DISCARD || st.turn != HUMAN) return null
        if (pl.riichi) return null
        val pick = pickTile(info, adv)
        if (pick < 0) return null
        val name = Tiles.name(pick)
        val row = info.rows.firstOrNull { it.tile == pick }
        val recTile = when (rec) { is Action.Discard -> rec.tile; is Action.Riichi -> rec.tile; else -> -1 }
        val text = StringBuilder()
        val tg = info.target
        if (goal != null && tg != null && tg.tile == pick) {
            text.append("I'd discard $name, to head for $goal. ")
            text.append(short(tg.text.replace(Regex("\\s*Discard [^.]*\\(blue outline\\)\\."), ""), 220))
            if (recTile >= 0 && recTile != pick) text.append(" (Without a goal I'd throw ${Tiles.name(recTile)}, but your goal comes first.)")
        } else {
            text.append("I'd discard $name. ")
            text.append(short(adv.reason, 240))
        }
        if (rec is Action.Riichi && rec.tile == pick) text.append(" This makes you ready: tap Riichi first if you want to declare it.")
        if (row != null) text.append(" After it you are ${away(row.shanten)}, with ${row.ukeire} useful tiles left (next draw helps ${pct(row.chance)}).")
        pointsNote(info, pick)?.let { text.append(" ").append(it) }
        return GuideSay(text.toString().trim(), lookAt(st, info, pick), pick, GuideSay.Kind.PICK)
    }

    /** What the pick is worth in points, and a warning when another discard would pay clearly more. */
    private fun pointsNote(info: CoachInfo, pick: Int): String? {
        val pw = info.worths[pick] ?: return null
        val sb = StringBuilder("💰 Discarding ${Tiles.name(pick)}: your hand is worth ${pw.text}")
        val richer = info.worths.values.filter { it.tile != pick && (it.points ?: 0) >= (pw.points ?: 0) + 1000 }.maxByOrNull { it.points ?: 0 }
        if (richer == null) { sb.append(if (pw.points != null) ", the most of any discard." else "."); return sb.toString() }
        sb.append(". ⚠ Discarding ${Tiles.name(richer.tile)} would make it ${richer.text} (+${fmt((richer.points ?: 0) - (pw.points ?: 0))})")
        val pr = info.rows.firstOrNull { it.tile == pick }
        val rr = info.rows.firstOrNull { it.tile == richer.tile }
        if (pr != null && rr != null) sb.append(when {
            rr.shanten > pr.shanten -> ", but it puts you ${away(rr.shanten)} instead of ${away(pr.shanten)}."
            rr.ukeire < pr.ukeire -> ", but with fewer useful tiles (${rr.ukeire} instead of ${pr.ukeire})."
            else -> "."
        }) else sb.append(".")
        return sb.toString()
    }

    /** Where on the screen to look for the reason behind the pick. */
    private fun lookAt(st: GameState, info: CoachInfo, pick: Int): String {
        val threats = Analysis.threats(st, HUMAN)
        if (threats.isNotEmpty()) {
            val r = threats.first()
            val n = PLAYER_NAMES[r]
            val safe = st.players[r].discards.any { it.tile == pick }
            return if (safe) "$n's discard pile: they already threw ${Tiles.name(pick)}, so it cannot win for them"
            else "$n's discard pile, and the danger bars under your tiles"
        }
        val dora = st.revealedDora.map { Tiles.doraFor(it) }
        if (pick in dora) return "the DORA box: ${Tiles.name(pick)} is a bonus tile, but it does not fit your hand"
        val hand = st.players[HUMAN].hand
        val doraKept = hand.filter { it in dora && it != pick }.distinct()
        if (doraKept.isNotEmpty()) return "the DORA box: keep your ${Tiles.names(doraKept)}, each one adds a han"
        val seen = st.players.sumOf { p -> p.discards.count { it.tile == pick } }
        if (seen > 0) return "the discard piles: $seen ${Tiles.name(pick)} already thrown, so it is unlikely to pair up"
        return "the ×n numbers under your tiles: they show how many copies are still out there"
    }

    /** What the guide says when you select a tile other than its pick. */
    fun onSelect(st: GameState, info: CoachInfo, pick: Int, chosen: Int, goal: String?): GuideSay {
        val c = Tiles.name(chosen)
        val p = Tiles.name(pick)
        if (chosen == pick) return GuideSay("That's my pick, $p. Tap it again to discard it.", null, pick, GuideSay.Kind.INFO)
        val cr = info.rows.firstOrNull { it.tile == chosen }
        val pr = info.rows.firstOrNull { it.tile == pick }
        val text = StringBuilder("You picked $c instead of $p. ")
        if (cr != null && pr != null) {
            when {
                cr.shanten > pr.shanten -> text.append("$c breaks up your hand: you'd be ${away(cr.shanten)} instead of ${away(pr.shanten)}. ")
                cr.shanten < pr.shanten -> text.append("$c actually gets you closer: ${away(cr.shanten)} instead of ${away(pr.shanten)}. ")
                cr.ukeire < pr.ukeire -> text.append("Both leave you ${away(cr.shanten)}, but $c keeps ${cr.ukeire} useful tiles instead of ${pr.ukeire} (next draw helps ${pct(cr.chance)} instead of ${pct(pr.chance)}). ")
                cr.ukeire > pr.ukeire -> text.append("$c keeps more useful tiles: ${cr.ukeire} instead of ${pr.ukeire}. ")
                else -> text.append("For the shape of your hand, $c is just as good. ")
            }
            if (Analysis.threats(st, HUMAN).isNotEmpty() && cr.danger != pr.danger)
                text.append(if (cr.danger > pr.danger) "But it is more dangerous against the riichi. " else "And it is safer against the riichi. ")
        }
        val tg = info.target
        if (goal != null && tg != null && tg.tile == pick && cr != null && pr != null && cr.shanten <= pr.shanten && cr.ukeire >= pr.ukeire)
            text.append("I chose $p because it keeps $goal on track; $c may give that up. ")
        val cw = info.worths[chosen]
        val pw = info.worths[pick]
        if (cw != null && pw != null) {
            val a = cw.points
            val b = pw.points
            when {
                a == null && b != null -> text.append("⚠ Points: after $c your hand has no yaku to score with, while $p keeps ${pw.text}. ")
                a != null && b == null -> text.append("Points: $c gives a hand worth ${cw.text}; after $p it has no yaku yet. ")
                a != null && b != null && a < b -> text.append("⚠ Points: $c makes your hand worth ${cw.text} instead of ${pw.text}: ${fmt(b - a)} less. ")
                a != null && b != null && a > b -> text.append("Points: $c would raise your hand to ${cw.text} instead of ${pw.text} (+${fmt(a - b)}), but see above. ")
                a != null -> text.append("Points: the same, ${cw.text} either way. ")
            }
        }
        text.append("Tap $c again to discard it anyway, or tap $p to go with my pick.")
        return GuideSay(text.toString(), null, chosen, GuideSay.Kind.COMPARE)
    }
}

/** The tutor's speech bubble, just under the top bar. */
@Composable
fun GuideBubble(vm: GameViewModel) {
    val say = vm.guideSay ?: return
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp).testTag("guide-bubble"), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(Palette.Gold), contentAlignment = Alignment.Center) { Text("🦉", fontSize = 19.sp) }
        // a little tail pointing at the tutor
        Box(Modifier.padding(top = 12.dp).size(8.dp).background(Palette.Panel))
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
                .border(1.5.dp, if (say.kind == GuideSay.Kind.COMPARE) Palette.Warn else Palette.Gold, RoundedCornerShape(12.dp))
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).heightIn(max = 112.dp).verticalScroll(rememberScrollState())) {
                    Text(say.text, color = Palette.Ink, fontSize = 13.sp, lineHeight = 17.sp)
                    say.look?.let { Text("👀 Look at $it.", color = Palette.Gold, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 3.dp)) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(if (vm.guideSpeaks) "🔊" else "🔇", fontSize = 16.sp,
                        modifier = Modifier.testTag("guide-voice").clip(CircleShape).clickable { vm.setGuideSpeaksPref(!vm.guideSpeaks) }.padding(4.dp))
                    Text("✕", color = Palette.InkDim, fontSize = 15.sp,
                        modifier = Modifier.testTag("guide-close").clip(CircleShape).clickable { vm.guideSay = null }.padding(4.dp))
                }
            }
        }
    }
}

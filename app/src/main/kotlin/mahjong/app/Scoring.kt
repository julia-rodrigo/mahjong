package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.ScoreMath
import mahjong.engine.Scorer

@Composable
private fun H(text: String) {
    Text(text, color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
}

@Composable
private fun Body(text: String) {
    Text(text, color = Palette.Ink, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        cells.forEachIndexed { i, c ->
            Text(c, color = if (header) Palette.InkDim else Palette.Ink, fontSize = 13.sp, fontWeight = if (header || i == 0) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(if (i == 0) 1.3f else 1f))
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Palette.Ink, fontSize = 15.sp, modifier = Modifier.weight(1f))
        BigButton("−", onMinus, Modifier.width(52.dp), color = Palette.FeltLight, textColor = Palette.Ink)
        Text(value, color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(80.dp).padding(horizontal = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        BigButton("+", onPlus, Modifier.width(52.dp), color = Palette.FeltLight, textColor = Palette.Ink)
    }
}

private val FU_STEPS = listOf(20, 25, 30, 40, 50, 60, 70, 80, 90, 100, 110)

/** Explains how a hand's points are counted, with a calculator to try it out. */
@Composable
fun ScoringScreen(vm: GameViewModel) {
    var han by remember { mutableIntStateOf(2) }
    var fuIdx by remember { mutableIntStateOf(2) }
    var dealer by remember { mutableStateOf(false) }
    var tsumo by remember { mutableStateOf(false) }
    var honba by remember { mutableIntStateOf(0) }
    var sticks by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("How scoring works", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ vm.screen = vm.scoringFrom }) { Text("Close") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Body("Everyone starts with 25,000 points. Points only move when someone wins a hand, when a hand ends in a draw, or when someone declares riichi. The player with the most points at the end wins the game.")

            H("1. Han: how good the hand is")
            Body("Each yaku (scoring pattern) is worth 1 or more han, and each dora tile adds 1 han. Han double the value of the hand, so they matter most. Example: Riichi (1) + All Simples (1) + 1 dora = 3 han.")

            H("2. Fu: details of the shape")
            Body("Fu are small extra points for how the hand is built. Every hand starts at 20 fu. Add:")
            TableRow(listOf("Closed hand won by ron", "+10"))
            TableRow(listOf("Winning by tsumo", "+2"))
            TableRow(listOf("Triplet of 2-8 (open / closed)", "+2 / +4"))
            TableRow(listOf("Triplet of 1, 9 or honors", "+4 / +8"))
            TableRow(listOf("Kan", "4x the triplet"))
            TableRow(listOf("Pair of dragons or your winds", "+2"))
            TableRow(listOf("Waiting on one tile only", "+2"))
            Body("Then round up to the next 10. Most hands end up at 30 or 40 fu. Seven Pairs is always 25 fu; All Sequences (Pinfu) by tsumo is always 20. You never need to count fu while playing: the app does it and shows you the sum after each win.")

            H("3. Base points")
            Body("Base points = fu × 2^(han + 2). For 2 han 30 fu: 30 × 2⁴ = 30 × 16 = 480.")
            Body("Big hands are capped instead (limit hands):")
            TableRow(listOf("Hand", "Base", "Non-dealer", "Dealer"), header = true)
            TableRow(listOf("Mangan: 5 han (or 4 han 40 fu+)", "2,000", "8,000", "12,000"))
            TableRow(listOf("Haneman: 6-7 han", "3,000", "12,000", "18,000"))
            TableRow(listOf("Baiman: 8-10 han", "4,000", "16,000", "24,000"))
            TableRow(listOf("Sanbaiman: 11-12 han", "6,000", "24,000", "36,000"))
            TableRow(listOf("Yakuman: 13+ han", "8,000", "32,000", "48,000"))

            H("4. Who pays")
            Body("Ron (a discard wins): the player who threw that tile pays everything: base × 4, or base × 6 if the winner is the dealer, rounded up to the next 100.")
            Body("Tsumo (you draw the winning tile): all three others pay. The dealer pays base × 2 and the others base × 1, each rounded up to the next 100. If the dealer wins by tsumo, everyone pays base × 2.")
            Body("The dealer wins 50% more, but also pays double when someone else wins by tsumo.")

            H("5. Common hands at a glance")
            TableRow(listOf("Hand", "Ron", "Dealer ron", "Tsumo"), header = true)
            for ((h, fu) in listOf(1 to 30, 1 to 40, 2 to 30, 2 to 40, 3 to 30, 3 to 40, 4 to 30)) {
                val b = ScoreMath.base(h, fu).base
                val ron = Scorer.payments(b, 1, 0, 2, 0)[1]
                val dRon = Scorer.payments(b, 0, 0, 2, 0)[0]
                val t = Scorer.payments(b, 1, 0, -1, 0)
                TableRow(listOf("$h han $fu fu", fmt(ron), fmt(dRon), "${fmt(-t[2])}/${fmt(-t[0])}"))
            }
            Text("Tsumo shows what each non-dealer / the dealer pays.", color = Palette.InkDim, fontSize = 12.sp)

            H("6. Riichi bets and repeat counters")
            Body("Declaring riichi costs 1,000 points. You put a 1,000-point stick on the table straight away, which is why your score drops the moment the riichi is accepted.")
            Body("The next player to win a hand collects every stick on the table, including their own. So a win is often \"hand value + 1,000 per riichi stick\". If the hand ends in a draw, the sticks stay on the table for the next hand.")
            Body("Repeat counters (honba) go up when the dealer stays dealer or a hand is drawn. Each one adds 300 to a win (100 from each player on a tsumo).")
            Body("So if a scoreboard shows a bigger number than the table above, that is why: for example 2,600 for the hand + 2 × 1,000 riichi sticks + 1 × 300 repeat = 4,900.")

            H("7. Draws")
            Body("If the wall runs out, players who are ready (tenpai) receive a total of 3,000 points from those who are not: 1 ready player gets 1,000 from each other; 2 ready split 3,000 from the other 2; 3 ready get 1,000 each from the last player.")

            H("Try it: points calculator")
            Stepper("Han", if (han >= 13) "13+" else "$han", { if (han > 1) han-- }, { if (han < 13) han++ })
            Stepper("Fu", "${FU_STEPS[fuIdx]}", { if (fuIdx > 0) fuIdx-- }, { if (fuIdx < FU_STEPS.size - 1) fuIdx++ })
            Spacer(Modifier.height(6.dp))
            Choice(listOf(false to "Non-dealer wins", true to "Dealer wins"), dealer, { dealer = it })
            Spacer(Modifier.height(6.dp))
            Choice(listOf(false to "By ron", true to "By tsumo"), tsumo, { tsumo = it })
            Stepper("Repeat counters", "$honba", { if (honba > 0) honba-- }, { if (honba < 8) honba++ })
            Stepper("Riichi sticks on table", "$sticks", { if (sticks > 0) sticks-- }, { if (sticks < 8) sticks++ })
            val fu = FU_STEPS[fuIdx]
            val v = ScoreMath.base(han, fu)
            val winner = if (dealer) 0 else 1
            val pay = Scorer.payments(v.base, winner, 0, if (tsumo) -1 else 2, honba)
            Column(Modifier.padding(top = 10.dp, bottom = 24.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel).padding(12.dp)) {
                if (v.limit.isEmpty()) Body("Base = $fu × 2^(${han}+2) = $fu × ${1 shl (han + 2)} = ${fmt(v.base)}")
                else Body("${v.limit}: a fixed base of ${fmt(v.base)}" + if (han <= 4) " ($fu × ${1 shl (han + 2)} is over 2,000, so it is capped)" else "")
                val honbaText = if (honba > 0) (if (tsumo) " + ${100 * honba} each" else " + ${300 * honba}") else ""
                if (!tsumo) {
                    Body("Ron: base × ${if (dealer) 6 else 4} = ${fmt(v.base * if (dealer) 6 else 4)}, rounded up to ${fmt(-pay[2] - 300 * honba)}$honbaText → the discarder pays ${fmt(-pay[2])}")
                } else if (dealer) {
                    Body("Dealer tsumo: everyone pays base × 2, rounded up$honbaText = ${fmt(-pay[1])} each")
                } else {
                    Body("Tsumo: the dealer pays ${fmt(-pay[0])}, the other two pay ${fmt(-pay[2])} each$honbaText")
                }
                if (sticks > 0) Body("Riichi sticks: + ${fmt(sticks * 1000)}")
                Text("The winner receives ${fmt(pay[winner] + sticks * 1000)}", color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

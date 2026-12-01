package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Action
import mahjong.engine.Focus
import mahjong.engine.Game
import mahjong.engine.Phase
import mahjong.engine.Tiles

/** Pick a hand to practise; every hand of the game is then dealt for it. */
@Composable
fun FocusScreen(vm: GameViewModel) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Focus training", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Pick a hand to practise. Every hand is dealt close to it, and a coach shows you the way.", color = Palette.InkDim, fontSize = 13.sp)
            }
            TextButton({ vm.screen = Screen.HOME }) { Text("Close") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            items(Focus.options) { name -> FocusOption(vm, name) }
        }
    }
}

@Composable
private fun FocusOption(vm: GameViewModel, name: String) {
    var open by remember { mutableStateOf(false) }
    val e = remember(name) { Focus.example(name) } ?: return
    Column(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Panel)
        .clickable { open = !open }.padding(10.dp)) {
        Text(name, color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (!open) {
            Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
                for (t in e.concealed) TileView(t, 17.dp, labels = vm.labels)
                Spacer(Modifier.width(4.dp))
                TileView(e.winTile, 17.dp, labels = vm.labels, outline = Palette.Gold)
                for (m in e.meldList) MeldView(m, 1, 15.dp, vm.labels, Modifier.padding(start = 4.dp))
            }
            Text("Tap to see how it is built and how it scores", color = Palette.InkDim, fontSize = 11.sp)
        } else {
            for ((i, step) in Focus.steps(name).withIndex()) Text("${i + 1}. $step", color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
            if (name == Focus.RINSHAN || name == Focus.KAN) RinshanSteps(vm.labels, 20.dp)
            ExampleCard(e, vm.labels, 20.dp, details = true, modifier = Modifier.padding(top = 6.dp))
        }
        BigButton("Practise this", { vm.startFocus(name) }, Modifier.testTag("focus-$name").padding(top = 8.dp).fillMaxWidth())
    }
}

/** The coach for the current focus, shown at the top of the hints. */
@Composable
fun FocusBox(vm: GameViewModel, g: Game, v: Int) {
    // [v] changes after every move, so this box is redrawn with the latest state.
    if (v < 0) return
    val f = g.state.focus ?: return
    val st = g.state
    val pl = st.players[HUMAN]
    val kan = Focus.kanTile(f)
    val acts = if (HUMAN in g.actors()) g.legalActions(HUMAN) else emptyList()
    val live: String? = when {
        Action.Tsumo in acts && st.afterKan -> "Your replacement tile completes the hand. Press TSUMO: Rinshan Kaihou!"
        Action.Tsumo in acts -> "Your hand is complete. Press TSUMO!"
        kan != null && acts.any { it is Action.ClosedKan || it is Action.AddedKan } -> "You have all four ${Tiles.name(kan)}. Press KAN now!"
        kan != null && pl.melds.any { it.isKan } && st.afterKan -> "Kan done! That was your replacement tile from the dead wall. If it doesn't win, discard as usual."
        kan != null && pl.melds.any { it.isKan } -> "Kan done. A new dora indicator was revealed. Keep building your hand."
        kan != null && pl.hand.count { it == kan } == 3 -> "Keep your three ${Tiles.name(kan)}. The fourth one is coming soon."
        st.phase == Phase.HAND_END -> null
        else -> null
    }
    Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Palette.Gold.copy(alpha = .12f))
        .border(1.dp, Palette.Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Focus: $f", color = Palette.Gold, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Stop", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.clickable { vm.stopFocus() }.padding(4.dp))
        }
        if (live != null) Text(live, color = Palette.Good, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp, modifier = Modifier.padding(top = 2.dp))
        for ((i, step) in Focus.steps(f).withIndex()) Text("${i + 1}. $step", color = Palette.Ink, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

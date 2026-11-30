package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mahjong.engine.Glossary
import mahjong.engine.Tiles
import mahjong.engine.Yaku
import mahjong.engine.Examples
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableStateOf

@Composable
fun GlossaryScreen(vm: GameViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Words & yaku", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ vm.screen = vm.glossaryFrom }) { Text("Close") }
        }
        Choice(listOf(0 to "Words", 1 to "Yaku (scoring patterns)"), tab, { tab = it }, Modifier.padding(vertical = 8.dp))
        if (tab == 0) {
            LazyColumn(Modifier.weight(1f)) {
                items(Glossary.terms) { t ->
                    Column(Modifier.padding(vertical = 7.dp)) {
                        Text(t.word, color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(t.definition, color = Palette.Ink, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f)) {
                item {
                    Text("You need at least one of these to win. \"Closed only\" yaku do not count once you have called chi, pon or an open kan.",
                        color = Palette.InkDim, fontSize = 13.sp, lineHeight = 18.sp)
                }
                items(Yaku.entries.toList()) { y -> YakuRow(vm, y) }
            }
        }
    }
}

/** One yaku in the list, with a picture of an example hand; tap for the full card. */
@Composable
private fun YakuRow(vm: GameViewModel, y: Yaku) {
    var open by remember { mutableStateOf(false) }
    val e = remember(y) { Examples.forYaku(y) }
    Column(Modifier.padding(vertical = 7.dp).fillMaxWidth().clickable { open = !open }) {
        Row {
            Text(y.english, color = Palette.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                when {
                    y.yakuman -> "yakuman"
                    y.openHan < 0 -> "${y.han} han · closed only"
                    y.openHan != y.han -> "${y.han} han · ${y.openHan} open"
                    else -> "${y.han} han"
                },
                color = Palette.Ink, fontSize = 13.sp,
            )
        }
        Text(y.japanese, color = Palette.InkDim, fontSize = 12.sp)
        Text(y.desc, color = Palette.Ink, fontSize = 14.sp, lineHeight = 19.sp)
        if (e != null) {
            if (open) {
                if (y == Yaku.RINSHAN) RinshanSteps(vm.labels, 21.dp)
                ExampleCard(e, vm.labels, 21.dp, details = true, modifier = Modifier.padding(top = 6.dp))
            } else {
                Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
                    for (t in e.concealed) TileView(t, 17.dp, labels = vm.labels)
                    Spacer(Modifier.width(4.dp))
                    TileView(e.winTile, 17.dp, labels = vm.labels, outline = Palette.Gold)
                    for (m in e.meldList) MeldView(m, 1, 15.dp, vm.labels, Modifier.padding(start = 4.dp))
                }
                Text("Example · tap for how it scores", color = Palette.InkDim, fontSize = 11.sp)
            }
        }
    }
}

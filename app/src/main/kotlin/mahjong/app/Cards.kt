package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import mahjong.engine.ExampleHand
import mahjong.engine.Examples

/** A study card for one example winning hand: tiles, yaku, value and how to build it. */
@Composable
fun ExampleCard(e: ExampleHand, labels: Boolean, tile: Dp, details: Boolean, modifier: Modifier = Modifier) {
    val s = remember(e) { e.score() } ?: return
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Panel).padding(12.dp)) {
        Text(e.title, color = Palette.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.Bottom) {
            for (t in e.concealed) TileView(t, tile, labels = labels)
            Spacer(Modifier.width(tile * .25f))
            TileView(e.winTile, tile, labels = labels, outline = Palette.Gold)
            for (m in e.meldList) MeldView(m, 1, tile * .9f, labels, Modifier.padding(start = 6.dp))
        }
        Text(
            "Winning tile (gold outline) by ${if (e.tsumo) "self-draw (tsumo)" else "ron"}" +
                (if (e.riichi) ", after declaring riichi" else "") + (if (e.isDealer) ", won by the dealer" else "") +
                (if (e.dora.isNotEmpty()) ", dora indicator ${mahjong.engine.Tiles.name(mahjong.engine.Tiles.parse(e.dora)[0])}" else "") + ".",
            color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
        )
        for (y in s.yaku) {
            Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                Text("${y.yaku.english} (${y.yaku.japanese})", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(if (y.yaku.yakuman) "yakuman" else "${y.han} han", color = Palette.Gold, fontSize = 14.sp)
            }
        }
        if (s.dora > 0) Row(Modifier.fillMaxWidth().padding(top = 3.dp)) {
            Text("Dora", color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${s.dora} han", color = Palette.Gold, fontSize = 14.sp)
        }
        val value = if (s.yakumanCount > 0) "Yakuman" else "${s.han} han ${s.fu} fu" + if (s.limit.isNotEmpty()) " · ${s.limit}" else ""
        Text("$value = ${fmt(e.points())} points", color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        Text(e.how, color = Palette.Ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
        if (details) {
            Text("How the points are counted", color = Palette.InkDim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            for (l in e.explanation()) Text("• $l", color = Palette.InkDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

/** Start-up screen with a random yaku example. */
@Composable
fun SplashScreen(vm: GameViewModel) {
    val e = vm.splashTip ?: return
    LaunchedEffect(e) { delay(6000); vm.splashTip = null }
    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Felt).clickable { vm.splashTip = null }) {
        val tile = minOf((maxWidth.value - 60f) / 15f, 30f).dp
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Riichi Tutor", color = Palette.Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("Yaku to remember", color = Palette.InkDim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            ExampleCard(e, vm.labels, tile, details = false)
            Text("Tap anywhere to continue", color = Palette.InkDim, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
        }
    }
}

/** Shown while a new hand is dealt: a yaku example to study. The computer players wait until it closes. */
@Composable
fun DealTipOverlay(vm: GameViewModel, handName: String) {
    val e = vm.dealTip ?: return
    LaunchedEffect(e) { delay(5000); vm.dealTip = null }
    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.FeltDark.copy(alpha = .97f)).clickable { vm.dealTip = null }) {
        val tile = minOf((maxWidth.value - 60f) / 15f, 30f).dp
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Dealing $handName…", color = Palette.Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("While you wait, a yaku to remember:", color = Palette.InkDim, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            ExampleCard(e, vm.labels, tile, details = false)
            Text("Tap to start the hand", color = Palette.InkDim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 16.dp))
        }
    }
}

/** "Hand of the hour" for the home screen: changes every hour, like the widget. */
@Composable
fun HandOfTheHour(vm: GameViewModel, tile: Dp) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val e = Examples.ofHour(now)
    Text("HAND OF THE HOUR · changes in ${Examples.minutesLeft(now)} min", color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
    ExampleCard(e, vm.labels, tile, details = true)
    Text("Tip: add the Riichi Tutor widget to your phone's home screen to see this hand there too.", color = Palette.InkDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
}

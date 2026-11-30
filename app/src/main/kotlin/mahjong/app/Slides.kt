package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import mahjong.engine.Meld
import mahjong.engine.MeldType
import mahjong.engine.Tiles

/** One slide of the beginner lesson: one rule, a few words, a picture. */
private class Slide(val section: String, val title: String, val text: String, val content: @Composable (SlideCtx) -> Unit = {})

private class SlideCtx(val tile: Dp, val labels: Boolean)

// ------------------------------------------------------------------ building blocks

/** Tiles from notation; a space starts a new group. [mark] gets a coloured outline. Shrinks to fit the width. */
@Composable
private fun Hand(code: String, c: SlideCtx, mark: Map<Int, Color> = emptyMap(), scale: Float = 1f) {
    val groups = code.trim().split(" ").map { Tiles.parse(it) }
    val n = groups.sumOf { it.size }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gapFactor = .25f
        val fit = maxWidth / (n + gapFactor * (groups.size - 1) + .1f)
        val tile = minOf(c.tile * scale, fit)
        var index = 0
        Row(verticalAlignment = Alignment.Bottom) {
            groups.forEachIndexed { gi, g ->
                Row(Modifier.padding(end = if (gi < groups.size - 1) tile * gapFactor else 0.dp)) {
                    for (t in g) {
                        TileView(t, tile, labels = c.labels, outline = mark[index])
                        index++
                    }
                }
            }
        }
    }
}

@Composable
private fun Example(ok: Boolean, code: String, caption: String, c: SlideCtx, mark: Map<Int, Color> = emptyMap()) {
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.FeltDark)
        .border(2.dp, if (ok) Palette.Good else Palette.Bad, RoundedCornerShape(12.dp)).padding(10.dp)) {
        Hand(code, c, mark)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✓" else "✗", color = if (ok) Palette.Good else Palette.Bad, fontSize = 22.sp, fontWeight = FontWeight.Black)
            Text("  $caption", color = Palette.Ink, fontSize = 16.sp, lineHeight = 21.sp)
        }
    }
}

/** Shows a hand, then the same hand with one tile swapped, at the tap of a button. */
@Composable
private fun Swap(before: String, after: String, index: Int, okBefore: Boolean, okAfter: Boolean, captionBefore: String, captionAfter: String, button: String, c: SlideCtx) {
    var swapped by remember { mutableStateOf(false) }
    val ok = if (swapped) okAfter else okBefore
    Example(ok, if (swapped) after else before, if (swapped) captionAfter else captionBefore, c, mapOf(index to if (ok) Palette.Good else Palette.Bad))
    Text(
        if (swapped) "↺  Swap back" else "⇄  $button", color = Color(0xFF2A2000), fontSize = 16.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.testTag("swap").padding(top = 10.dp).clip(RoundedCornerShape(20.dp)).background(Palette.Gold)
            .clickable { swapped = !swapped }.padding(horizontal = 18.dp, vertical = 10.dp),
    )
}

/** A quick check: tap one of the choices. */
@Composable
private fun Check(question: String, choices: List<Triple<String, Boolean, String>>, c: SlideCtx, asTiles: Boolean = true) {
    var picked by remember { mutableIntStateOf(-1) }
    Text(question, color = Palette.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
    choices.forEachIndexed { i, (content, right, _) ->
        val border = when { picked < 0 -> Palette.FeltLight; i == picked && right -> Palette.Good; i == picked -> Palette.Bad; right -> Palette.Good; else -> Color.Transparent }
        Box(Modifier.testTag("choice").padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.FeltDark)
            .border(2.dp, border, RoundedCornerShape(12.dp)).clickable(enabled = picked < 0) { picked = i }.padding(10.dp)) {
            if (asTiles) Hand(content, c) else Text(content, color = Palette.Ink, fontSize = 16.sp)
        }
    }
    if (picked >= 0) {
        val (_, right, why) = choices[picked]
        Text((if (right) "Correct! " else "Not quite. ") + why, color = if (right) Palette.Good else Palette.Warn, fontSize = 16.sp, lineHeight = 21.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = Palette.InkDim, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

// ------------------------------------------------------------------ the slides

private val SLIDES: List<Slide> = listOf(
    // Tiles
    Slide("Tiles", "136 tiles", "There are 34 different tiles, and 4 copies of each.") { c ->
        Hand("5555p", c, scale = 1.5f)
    },
    Slide("Tiles", "Characters (man)", "Numbers 1 to 9. A Chinese numeral above the red 萬 sign.") { c -> Hand("123456789m", c) },
    Slide("Tiles", "Circles (pin)", "Numbers 1 to 9. Count the circles.") { c -> Hand("123456789p", c) },
    Slide("Tiles", "Bamboo (sou)", "Numbers 1 to 9. Count the sticks.") { c -> Hand("123456789s", c) },
    Slide("Tiles", "Winds", "East, South, West, North. They have no numbers.") { c -> Hand("1234z", c, scale = 1.3f) },
    Slide("Tiles", "Dragons", "White, Green, Red. No numbers either.") { c -> Hand("567z", c, scale = 1.3f) },
    Slide("Tiles", "Three families", "These names come up a lot.") { c ->
        Label("Terminals: the 1s and 9s"); Hand("19m 19p 19s", c)
        Label("Honors: winds and dragons"); Hand("1234567z", c)
        Label("Simples: everything from 2 to 8"); Hand("2345678p", c)
    },
    // Sets
    Slide("Sets", "A sequence", "Three numbers in a row, in the same suit.") { c ->
        Example(true, "345p", "3-4-5 of circles", c)
        Example(true, "789s", "7-8-9 of bamboo", c)
    },
    Slide("Sets", "Not a sequence", "These look close, but do not count.") { c ->
        Example(false, "891s", "No wrapping from 9 back to 1", c)
        Example(false, "3m4p5s", "Mixed suits", c)
        Example(false, "123z", "Winds have no order", c)
    },
    Slide("Sets", "A triplet", "Three identical tiles. Any tile works, honors too.") { c ->
        Example(true, "222m", "Three 2-man", c)
        Example(true, "777z", "Three red dragons", c)
        Example(false, "677z", "Not identical: a green and two red dragons", c)
    },
    Slide("Sets", "A pair", "Two identical tiles. Every winning hand needs exactly one.") { c ->
        Example(true, "99s", "A pair of 9-sou", c)
    },
    Slide("Sets", "Check", "") { c ->
        Check("Which one is a set?", listOf(
            Triple("891m", false, "Sequences cannot wrap from 9 to 1."),
            Triple("456m", true, "4-5-6 in one suit is a sequence."),
            Triple("234z", false, "Winds cannot form sequences."),
        ), c)
    },
    // Winning hand
    Slide("Winning hand", "4 sets + 1 pair", "That's 14 tiles. Here: three sequences, one triplet, one pair.") { c ->
        Hand("234m 567p 678s 555z 99s", c)
    },
    Slide("Winning hand", "One tile changes everything", "Swap a single tile and the hand is no longer complete.") { c ->
        Swap("234m 567p 678s 555z 99s", "234m 561pz 678s 555z 99s".replace("561pz", "56p1z"), 5, true, false,
            "4 sets + 1 pair: a winning shape", "5-6 + East: broken, not a set any more", "Swap 7-pin for East", c)
    },
    Slide("Winning hand", "Ready (tenpai)", "You hold 13 tiles. If one more tile would finish the hand, you are ready.") { c ->
        Hand("234m 567p 678s 555z 9s", c)
        Label("It finishes two ways:")
        Example(true, "234m 567p 678s 555z 99s", "9-sou: 6-7-8 + a pair of 9s", c, mapOf(13 to Palette.Good))
        Example(true, "234m 567p 66s 789s 555z", "6-sou: a pair of 6s + 7-8-9", c, mapOf(7 to Palette.Good))
    },
    Slide("Winning hand", "Check", "") { c ->
        Hand("234m 567p 678s 555z 9s", c)
        Check("Which tile wins?", listOf(
            Triple("8s", false, "An 8-sou leaves the lone 9-sou without a partner."),
            Triple("9s", true, "Two 9-sou make the pair: 4 sets + 1 pair. (A 6-sou would also win.)"),
            Triple("5z", false, "A fourth white dragon does not help the 9-sou."),
        ), c)
    },
    Slide("Winning hand", "Two-sided waits", "A shape like 4-5 waits on two different tiles.") { c ->
        Hand("123m 456p 777s 99p 45s", c)
        Label("Wins on 3-sou or 6-sou:")
        Example(true, "123m 456p 777s 99p 345s", "with 3-sou", c, mapOf(11 to Palette.Good))
        Example(true, "123m 456p 777s 99p 456s", "with 6-sou", c, mapOf(13 to Palette.Good))
    },
    // Turn
    Slide("Your turn", "Draw one, discard one", "On every turn you draw a tile, then throw one away. You always end with 13.") { c ->
        Hand("234m 567p 678s 55z 9s", c)
        Label("Draw:"); Hand("2p", c)
        Label("Then discard the tile you need least.")
    },
    Slide("Your turn", "Turn order", "You → the player on your right → across → left → you again.") { _ ->
        Text("You  →  Aki (right)  →  Ren (across)  →  Sora (left)", color = Palette.Ink, fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp))
    },
    Slide("Your turn", "In this app", "Tap a tile to pick it up. Tap it again to discard it.") { c ->
        Row { TileView(Tiles.parse("9m")[0], c.tile * 1.6f, labels = c.labels, outline = Palette.Gold) }
        Text("The tutor marks its suggestion with a green outline.", color = Palette.InkDim, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
    },
    // Calling
    Slide("Calling tiles", "Pon", "Hold a pair? When anyone discards the third copy, you can take it to make a triplet.") { c ->
        Label("You hold:"); Hand("55p", c)
        Label("Someone discards 5-pin. Pon!")
        Row { MeldView(Meld(MeldType.PON, Tiles.parse("555p"), Tiles.parse("5p")[0], 2), 0, c.tile, c.labels) }
    },
    Slide("Calling tiles", "Chi", "Take a discard to finish a sequence. Only from the player on your left.") { c ->
        Example(true, "34m 5m", "Left player discards 5-man: chi 3-4-5", c, mapOf(2 to Palette.Good))
        Example(false, "34m 5m", "Across discards 5-man: no chi", c, mapOf(2 to Palette.Bad))
    },
    Slide("Calling tiles", "Pon from anyone: turns get skipped", "Chi only works on the player to your left, but pon and kan work on anyone's discard. Play then jumps to you.") { c ->
        Text("You → Aki → Ren → Sora", color = Palette.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        Example(true, "55p", "Aki discards 5-pin. Sora holds two 5-pin and calls pon. Sora plays next, so Ren's turn is skipped.", c)
        Text("If two players want the same tile: a win (ron) comes first, then pon or kan, then chi.", color = Palette.InkDim, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp))
    },
    Slide("Calling tiles", "Kan", "Four identical tiles. It counts as a set, and you draw an extra tile.") { c -> Hand("7777s", c) },
    Slide("Calling tiles", "Calling opens your hand", "After chi, pon or an open kan your hand is \"open\". Faster, but you can't riichi, and you still need a yaku.") { c ->
        Hand("234m 678s 99s", c)
        Label("Called set, face up for everyone to see:")
        Row { MeldView(Meld(MeldType.PON, Tiles.parse("555p"), Tiles.parse("5p")[0], 2), 0, c.tile, c.labels) }
    },
    Slide("Calling tiles", "Winning: tsumo or ron", "Tsumo: you draw the winning tile. Everyone pays.\nRon: someone discards it. Only they pay.") { c ->
        Hand("234m 567p 678s 555z 9s", c)
        Label("+ 9-sou"); Row { TileView(Tiles.parse("9s")[0], c.tile * 1.3f, labels = c.labels, outline = Palette.Gold) }
    },
    // Seats and winds
    Slide("Seats & winds", "Everyone has a seat wind", "The dealer is East. Going around the table in turn order: East, South, West, North.") { _ ->
        SeatDiagram(dealer = 0)
    },
    Slide("Seats & winds", "Seats move", "When the deal passes to the next player, everyone's seat wind moves too. The dealer is always East.") { _ ->
        SeatDiagram(dealer = 1)
        Text("Here Aki has become the dealer, so Aki is East and you are North.", color = Palette.InkDim, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
    },
    Slide("Seats & winds", "The round wind", "The game starts with the East round. Longer games add a South round. It is shown in the middle of the table.") { c ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            TileView(Tiles.EAST, c.tile * 1.5f, labels = c.labels)
            Text("  East round", color = Palette.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    },
    Slide("Seats & winds", "Which winds are worth points?", "Only YOUR seat wind and the round wind. A triplet of either is a yaku. The other winds are worth nothing to you.") { c ->
        Label("You sit South, in the East round:")
        Example(true, "222z", "South: your seat wind", c)
        Example(true, "111z", "East: the round wind", c)
        Example(false, "333z", "West: worth nothing to you", c)
    },
    Slide("Seats & winds", "Double wind", "The dealer in the East round is East twice over: seat wind AND round wind. A triplet of East is worth 2 han.") { c ->
        Example(true, "111z", "Dealer in the East round: 2 han", c)
    },
    Slide("Seats & winds", "Dragons are worth points for everyone", "White, Green and Red: a triplet of any dragon is a yaku, whatever your seat.") { c ->
        Example(true, "555z", "White dragon triplet", c)
        Example(true, "666z", "Green dragon triplet", c)
        Example(true, "777z", "Red dragon triplet", c)
    },
    Slide("Seats & winds", "So which honors go first?", "Throw winds that are worth nothing to you first. Keep dragons and your own winds a little longer, in case a pair appears.") { c ->
        Label("You sit South, in the East round, holding one of each:")
        Example(false, "3z", "West: no value for you, discard it early", c)
        Example(true, "2z", "South: your seat wind, worth keeping a while", c)
        Example(true, "7z", "Red dragon: valuable for everyone", c)
    },
    Slide("Seats & winds", "Check", "") { c ->
        Check("You sit West in the East round. Which triplet gives you a yaku?", listOf(
            Triple("444z", false, "North is not your seat wind or the round wind."),
            Triple("333z", true, "West is your seat wind."),
            Triple("222z", false, "South is not your seat wind or the round wind."),
        ), c)
    },
    // Yaku
    Slide("Yaku", "You need a yaku", "4 sets + 1 pair is not enough. The hand must also contain a scoring pattern (a yaku).") { c ->
        Example(false, "123m 456p 789s 678m 11z", "Complete shape, but no yaku: no ron", c)
    },
    Slide("Yaku", "Riichi", "Closed hand + ready? Declare riichi: a 1,000 bet that counts as a yaku. Your hand is then locked.") { c ->
        Example(true, "123m 456p 789s 67m 11z", "Riichi now: any 5-man or 8-man wins", c)
    },
    Slide("Yaku", "Do you always need riichi?", "No. Riichi is only needed when your ready hand has no other yaku. If it already has one, you can win without it.") { c ->
        Example(true, "234m 456p 678s 66p 34s", "All Simples already: win on 2-sou or 5-sou without riichi", c)
        Example(true, "123m 456p 789s 11z 78m", "Draw the winning tile yourself? Just say Tsumo: a closed self-draw is a yaku", c)
        Text("Riichi still adds 1 han. Staying quiet keeps your hand flexible and secret.", color = Palette.InkDim, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
    },
    Slide("Yaku", "All Simples", "Only tiles 2 to 8. Works even with an open hand.") { c ->
        Swap("234m 567p 678s 345s 99s", "234m 567p 678s 345s 66s", 12, false, true,
            "The 9-sou pair breaks it", "Only 2-8: All Simples", "Swap the 9s for 6s", c)
    },
    Slide("Yaku", "Value tiles", "A triplet of dragons, your seat wind or the round wind is a yaku.") { c ->
        Example(true, "777z", "Triplet: a yaku", c)
        Example(false, "77z", "A pair is not enough", c)
    },
    Slide("Yaku", "Check", "") { c ->
        Check("Your closed hand is ready, with no yaku. What now?", listOf(
            Triple("Wait for someone to discard my tile", false, "Without a yaku you can't win on a discard."),
            Triple("Declare riichi", true, "Riichi is a yaku, so now any winning tile works."),
            Triple("Call pon to go faster", false, "Calling opens your hand: no more riichi."),
        ), c, asTiles = false)
    },
    Slide("Yaku", "Dora", "Bonus tiles. The indicator shows the tile just BEFORE the dora. Dora add value but are not a yaku.") { c ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            TileView(Tiles.parse("3p")[0], c.tile * 1.3f, labels = c.labels)
            Text("  indicator   →   dora:  ", color = Palette.Ink, fontSize = 15.sp)
            TileView(Tiles.parse("4p")[0], c.tile * 1.3f, labels = c.labels, outline = Palette.Gold)
        }
    },
    // Safety
    Slide("Staying safe", "Furiten", "If you discarded one of your own winning tiles, you can't win by ron. Tsumo still works.") { c ->
        Hand("123m 456p 789s 45p 99s", c)
        Example(false, "6p", "You discarded a 6-pin earlier: no ron on 3-pin or 6-pin", c)
    },
    Slide("Staying safe", "When someone declares riichi", "They can win at any moment. Tiles they discarded are 100% safe to discard.") { c ->
        Label("Aki's discards:"); Hand("2m4z7p", c)
        Example(true, "7p", "7-pin: Aki threw it, so it's safe", c)
        Example(false, "5s", "5-sou: unknown, could be Aki's winning tile", c)
    },
    Slide("Ready to play", "The tutor is with you", "It explains every turn, outlines the best tile in green, and stops to explain when something important happens.") { _ -> },
)

/** The beginner lesson as a slide deck: one rule per slide, swipe or tap Next. */
@Composable
fun LessonScreen(vm: GameViewModel) {
    val pager = rememberPagerState { SLIDES.size }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val c = SlideCtx(minOf((maxWidth.value - 70f) / 14f, 34f).dp, vm.labels)
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val s = SLIDES[pager.currentPage]
                Text("${s.section.uppercase()} · ${pager.currentPage + 1} / ${SLIDES.size}", color = Palette.InkDim, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton({ vm.finishLesson(); vm.screen = Screen.HOME }) { Text("Skip") }
            }
            // progress bar
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.FeltDark)) {
                Box(Modifier.fillMaxWidth((pager.currentPage + 1f) / SLIDES.size).height(4.dp).background(Palette.Gold))
            }
            HorizontalPager(pager, Modifier.weight(1f)) { page ->
                val s = SLIDES[page]
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(s.title, color = Palette.Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 36.sp)
                    if (s.text.isNotEmpty()) Text(s.text, color = Palette.Ink, fontSize = 19.sp, lineHeight = 26.sp, modifier = Modifier.padding(top = 10.dp, bottom = 10.dp))
                    s.content(c)
                    if (page == SLIDES.size - 1) {
                        Text("Tutor level", color = Palette.InkDim, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
                        SettingsBlock(vm)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pager.currentPage > 0) BigButton("Back", { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, Modifier.weight(1f), color = Palette.FeltLight, textColor = Palette.Ink)
                if (pager.currentPage < SLIDES.size - 1) BigButton("Next", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.weight(2f))
                else BigButton("Start playing", { vm.finishLesson(); vm.newGame() }, Modifier.weight(2f), color = Palette.Good)
            }
        }
    }
}

/** The four seats around the table, with their winds for a given dealer. */
@Composable
private fun SeatDiagram(dealer: Int) {
    val names = listOf("You", "Aki", "Ren", "Sora")
    val winds = listOf("East", "South", "West", "North")
    fun label(seat: Int) = "${names[seat]}\n${winds[(seat - dealer + 4) % 4]}" + if (seat == dealer) " (dealer)" else ""
    @Composable fun Seat(seat: Int, mod: Modifier) {
        val d = seat == dealer
        Text(label(seat), color = if (d) Color(0xFF2A2000) else Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = mod.clip(RoundedCornerShape(10.dp)).background(if (d) Palette.Gold else Palette.FeltDark).padding(horizontal = 10.dp, vertical = 6.dp))
    }
    Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(250.dp)) {
        Box(Modifier.align(Alignment.Center).width(120.dp).height(120.dp).clip(RoundedCornerShape(12.dp)).background(Palette.Table), contentAlignment = Alignment.Center) {
            Text("table\n↺ turn order", color = Palette.InkDim, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Seat(0, Modifier.align(Alignment.BottomCenter))
        Seat(1, Modifier.align(Alignment.CenterEnd))
        Seat(2, Modifier.align(Alignment.TopCenter))
        Seat(3, Modifier.align(Alignment.CenterStart))
    }
}

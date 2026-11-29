package mahjong.engine

/**
 * A finished example hand used for study cards (loading screens, "hand of the hour", the widget).
 * [hand] holds the concealed tiles without the winning tile; [melds] uses "pon:777z" / "chi:123m".
 */
class ExampleHand(
    val title: String,
    val hand: String,
    val win: String,
    val tsumo: Boolean,
    val riichi: Boolean = false,
    val seatWind: Int = Tiles.SOUTH,
    val melds: List<String> = emptyList(),
    val dora: String = "",
    val doubleRiichi: Boolean = false,
    val ippatsu: Boolean = false,
    val haitei: Boolean = false,
    val houtei: Boolean = false,
    val rinshan: Boolean = false,
    val chankan: Boolean = false,
    val tenhou: Boolean = false,
    val chiihou: Boolean = false,
    /** How to recognise and build it. */
    val how: String,
    /** The yaku this card is mainly about. */
    val focus: Yaku,
) {
    val concealed: List<Int> get() = Tiles.parse(hand).sorted()
    val winTile: Int get() = Tiles.parse(win)[0]
    val meldList: List<Meld>
        get() = melds.map { m ->
            val (kind, tiles) = m.split(":")
            val t = Tiles.parse(tiles)
            when (kind) {
                "chi" -> Meld(MeldType.CHI, t.sorted(), t[0], 3)
                "kan" -> Meld(MeldType.OPEN_KAN, t, t[0], 2)
                "ckan" -> Meld(MeldType.CLOSED_KAN, t)
                else -> Meld(MeldType.PON, t, t[0], 2)
            }
        }
    val isDealer: Boolean get() = seatWind == Tiles.EAST

    fun score(): Score? {
        val c = Tiles.counts(concealed)
        c[winTile]++
        return Scorer.evaluate(
            c, meldList,
            WinContext(
                winTile, tsumo, seatWind, Tiles.EAST, riichi = riichi || doubleRiichi, doubleRiichi = doubleRiichi, ippatsu = ippatsu,
                haitei = haitei, houtei = houtei, rinshan = rinshan, chankan = chankan, tenhou = tenhou, chiihou = chiihou,
                doraIndicators = if (dora.isEmpty()) emptyList() else Tiles.parse(dora),
            ),
        )
    }

    /** Words describing how the winning tile arrived. */
    val situation: String
        get() = listOfNotNull(
            if (tsumo) "drawn yourself (tsumo)" else "from another player's discard (ron)",
            "after declaring riichi".takeIf { riichi && !doubleRiichi },
            "after riichi on your very first discard".takeIf { doubleRiichi },
            "within one turn of riichi".takeIf { ippatsu },
            "the very last tile of the wall".takeIf { haitei },
            "the very last discard of the hand".takeIf { houtei },
            "the replacement tile drawn after a kan".takeIf { rinshan },
            "robbed from another player's added kan".takeIf { chankan },
            "the dealer's very first draw".takeIf { tenhou },
            "your very first draw".takeIf { chiihou },
            "won by the dealer".takeIf { isDealer },
        ).joinToString(", ")

    /** Total the winner receives (no repeat counters or riichi sticks). */
    fun points(): Int {
        val s = score() ?: return 0
        val winner = if (isDealer) 0 else 1
        return Scorer.payments(s.base, winner, 0, if (tsumo) -1 else 2, 0)[winner]
    }

    /** Step-by-step scoring explanation, as shown after a real win. */
    fun explanation(): List<String> {
        val s = score() ?: return emptyList()
        val winner = if (isDealer) 0 else 1
        val loser = if (tsumo) -1 else 2
        val d = Scorer.payments(s.base, winner, 0, loser, 0)
        val w = WinInfo(winner, loser, winTile, concealed, meldList, s, d.toList(), 0, 0, isDealer)
        return Tutor.explainWin(w, listOf("The dealer", "You", "Across", "Left"), 0).drop(1)
    }
}

object Examples {
    val all: List<ExampleHand> = listOf(
        ExampleHand("Riichi, Self-Draw and All Sequences", "234m456p678s34s99p", "2s", tsumo = true, riichi = true,
            how = "A closed hand of four sequences with a two-sided wait. Declare riichi when ready; drawing the winner yourself adds Self-Draw.", focus = Yaku.PINFU),
        ExampleHand("All Simples (open)", "234m456p66s78s", "6s", tsumo = false, melds = listOf("pon:333p"),
            how = "Only tiles 2 to 8. It still counts after calling chi or pon, which makes it the easiest yaku for an open hand.", focus = Yaku.TANYAO),
        ExampleHand("Red Dragon Triplet", "777z123m456p79s22m", "8s", tsumo = false,
            how = "Three of any dragon is a yaku by itself, open or closed. Pon a dragon when you hold a pair of it.", focus = Yaku.YAKUHAI_RED),
        ExampleHand("Seven Pairs", "1133m5577p2244s6z", "6z", tsumo = false, riichi = true,
            how = "Seven different pairs instead of sets. Always 25 fu. Good when your hand is full of pairs early on.", focus = Yaku.CHIITOITSU),
        ExampleHand("Twin Sequences", "223344m678p99s45s", "6s", tsumo = false,
            how = "Two identical sequences in the same suit (2-3-4 and 2-3-4 of characters). Closed hands only.", focus = Yaku.IIPEIKOU),
        ExampleHand("Three-Colour Straight", "234m234p234s678m5z", "5z", tsumo = false,
            how = "The same sequence in all three suits. Worth 2 han closed, 1 han open.", focus = Yaku.SANSHOKU),
        ExampleHand("Full Straight + Half Flush", "123m456m789m11z22m", "1z", tsumo = false,
            how = "1-2-3, 4-5-6, 7-8-9 in one suit is a Full Straight. Using only that suit plus honors adds Half Flush.", focus = Yaku.ITTSU),
        ExampleHand("Outside Hand", "123m789p111z99s12s", "3s", tsumo = false,
            how = "Every set and the pair contains a 1, a 9 or an honor.", focus = Yaku.CHANTA),
        ExampleHand("Pure Outside Hand", "123m789p111s99s12p", "3p", tsumo = false,
            how = "Every set and the pair contains a 1 or a 9, with no honors at all. Worth 3 han closed.", focus = Yaku.JUNCHAN),
        ExampleHand("All Triplets", "111m99p11z", "1z", tsumo = false, melds = listOf("pon:999s", "pon:111s"),
            how = "Four triplets and a pair. Calling pon is allowed, so it is a common open hand. Here it also has All Terminals and Honors.", focus = Yaku.TOITOI),
        ExampleHand("Three Concealed Triplets", "111m999p222s77z45s", "6s", tsumo = false, riichi = true,
            how = "Three triplets you built yourself, without calling pon.", focus = Yaku.SANANKOU),
        ExampleHand("Full Flush", "123m456m789m2234m", "2m", tsumo = false,
            how = "Every tile from one suit, no honors. 6 han closed: one of the most valuable normal yaku.", focus = Yaku.CHINITSU),
        ExampleHand("Little Three Dragons", "555z666z77z123m45p", "6p", tsumo = false,
            how = "Two dragon triplets and a pair of the third dragon. Each dragon triplet also counts on its own.", focus = Yaku.SHOUSANGEN),
        ExampleHand("Big Three Dragons (yakuman)", "555z666z77z123m55p", "7z", tsumo = false,
            how = "Triplets of all three dragons: a limit hand worth 32,000 points.", focus = Yaku.DAISANGEN),
        ExampleHand("Thirteen Orphans (yakuman)", "19m19p19s1234567z", "1m", tsumo = false,
            how = "One of every 1, 9, wind and dragon, plus a pair of any of them. Closed only.", focus = Yaku.KOKUSHI),
        ExampleHand("Dealer mangan with dora", "234m345p678s34s66p", "5s", tsumo = false, riichi = true, seatWind = Tiles.EAST, dora = "5p",
            how = "Riichi + All Simples + All Sequences + 2 dora = 5 han, a mangan. The dealer is paid 50% more: 12,000.", focus = Yaku.RIICHI),
        ExampleHand("Half Flush with a dragon", "123p45p789p22p", "6p", tsumo = false, melds = listOf("pon:777z"),
            how = "One suit plus honors is a Half Flush (2 han open). The red dragon triplet and the full straight add more.", focus = Yaku.HONITSU),
        ExampleHand("All Sequences by ron", "123m456p789s23s55p", "4s", tsumo = false,
            how = "Closed, four sequences, a pair that is not a value tile, and a two-sided wait. 1 han even without riichi.", focus = Yaku.PINFU),
        ExampleHand("Seven Pairs, All Simples, Self-Draw", "2233m5577p4466s8p", "8p", tsumo = true,
            how = "Seven Pairs combines with other yaku: here every tile is 2-8 and the hand was won by self-draw.", focus = Yaku.CHIITOITSU),
        ExampleHand("Double Twin Sequences", "223344m667788p5s", "5s", tsumo = false,
            how = "Two separate pairs of identical sequences. Closed only, 3 han.", focus = Yaku.RYANPEIKOU),
        ExampleHand("Double East for the dealer", "111z123m456p79s22m", "8s", tsumo = false, seatWind = Tiles.EAST,
            how = "East is both the dealer's seat wind and the round wind, so a triplet of East counts twice.", focus = Yaku.SEAT_WIND),
    )

    /** Extra examples so that every yaku has a picture in the yaku list. */
    private val more: List<ExampleHand> = listOf(
        ExampleHand("Double Riichi", "123m456p789s23s55p", "4s", tsumo = false, doubleRiichi = true,
            how = "Declare riichi on your very first discard, before anyone has called. Worth 2 han instead of 1.", focus = Yaku.DOUBLE_RIICHI),
        ExampleHand("One Shot (Ippatsu)", "123m456p789s23s55p", "4s", tsumo = false, riichi = true, ippatsu = true,
            how = "Win within one go-around after declaring riichi, before your next discard and with no calls by anyone.", focus = Yaku.IPPATSU),
        ExampleHand("Self-Draw (Menzen Tsumo)", "123m456p789s13s55p", "2s", tsumo = true,
            how = "Draw your winning tile yourself while your hand is closed. A yaku on its own, so a closed hand can always win by tsumo.", focus = Yaku.MENZEN_TSUMO),
        ExampleHand("White Dragon Triplet", "555z123m456p79s22m", "8s", tsumo = false,
            how = "Three white dragons are a yaku by themselves, open or closed.", focus = Yaku.YAKUHAI_WHITE),
        ExampleHand("Green Dragon Triplet", "666z123m456p79s22m", "8s", tsumo = false,
            how = "Three green dragons are a yaku by themselves, open or closed.", focus = Yaku.YAKUHAI_GREEN),
        ExampleHand("Round Wind Triplet", "111z123m456p79s22m", "8s", tsumo = false,
            how = "In the East round, three East winds are a yaku for everyone. (Here you sit South, so only the round wind counts.)", focus = Yaku.ROUND_WIND),
        ExampleHand("Last Tile Draw (Haitei)", "123m456p789s13s55p", "2s", tsumo = true, haitei = true,
            how = "Win by drawing the very last tile of the wall. Here it also counts Self-Draw because the hand is closed.", focus = Yaku.HAITEI),
        ExampleHand("Last Discard (Houtei)", "123m456p789s13s55p", "2s", tsumo = false, houtei = true,
            how = "Win on the very last discard of the hand, after the wall has run out.", focus = Yaku.HOUTEI),
        ExampleHand("Tsumo Rinshan Kaihou: win after a kan", "123m456s78s55p", "9s", tsumo = true, rinshan = true, melds = listOf("ckan:9999p"),
            how = "You declared a kan (here a concealed kan of four 9-pin), took a replacement tile from the dead wall, and it completed your hand. " +
                "Winning on that replacement tile is Rinshan Kaihou (1 han, \"flower on the mountain\"). You drew it yourself, so it is a tsumo win, and with a closed hand that adds Self-Draw (1 han).",
            focus = Yaku.RINSHAN),
        ExampleHand("Robbing a Kan (Chankan)", "123m456p789s13s55p", "2s", tsumo = false, chankan = true,
            how = "Another player tried to add a fourth 2-sou to their pon to make a kan. 2-sou was your winning tile, so you could take it and win.", focus = Yaku.CHANKAN),
        ExampleHand("Three-Colour Triplets", "222m222p222s345m9s", "9s", tsumo = false,
            how = "The same number as a triplet in all three suits. These were built without calling, so they also count as Three Concealed Triplets.", focus = Yaku.SANSHOKU_DOUKOU),
        ExampleHand("Three Kans", "234s9p", "9p", tsumo = false, melds = listOf("kan:1111m", "kan:5555p", "ckan:7777s"),
            how = "Three sets of four (kans), open or concealed.", focus = Yaku.SANKANTSU),
        ExampleHand("All Terminals and Honors", "111m99p11z", "1z", tsumo = false, melds = listOf("pon:999s", "pon:111s"),
            how = "Every tile is a 1, a 9, a wind or a dragon. It always comes with All Triplets or Seven Pairs.", focus = Yaku.HONROUTOU),
        ExampleHand("Four Concealed Triplets (yakuman)", "111m999p22s444s77z", "2s", tsumo = true,
            how = "Four triplets all built without calling. Winning by tsumo keeps the last one concealed too.", focus = Yaku.SUUANKOU),
        ExampleHand("Little Four Winds (yakuman)", "111z222z333z44z23m", "4m", tsumo = false,
            how = "Triplets of three winds and a pair of the fourth.", focus = Yaku.SHOUSUUSHII),
        ExampleHand("Big Four Winds (yakuman)", "111z222z333z444z5m", "5m", tsumo = false,
            how = "Triplets of all four winds.", focus = Yaku.DAISUUSHII),
        ExampleHand("All Honors (yakuman)", "111z222z555z66z77z", "6z", tsumo = false,
            how = "Only winds and dragons.", focus = Yaku.TSUUIISOU),
        ExampleHand("All Terminals (yakuman)", "111m11p99s", "9s", tsumo = false, melds = listOf("pon:111s", "pon:999p"),
            how = "Only 1s and 9s.", focus = Yaku.CHINROUTOU),
        ExampleHand("All Green (yakuman)", "234s234s666s88s66z", "6z", tsumo = false,
            how = "Only the all-green tiles: 2, 3, 4, 6, 8 of bamboo and the green dragon.", focus = Yaku.RYUUIISOU),
        ExampleHand("Nine Gates (yakuman)", "1112345678999m", "5m", tsumo = false,
            how = "1-1-1-2-3-4-5-6-7-8-9-9-9 of one suit, closed, plus one more tile of that suit. Any tile of the suit completes it.", focus = Yaku.CHUUREN),
        ExampleHand("Four Kans (yakuman)", "3s", "3s", tsumo = false, melds = listOf("kan:1111m", "kan:5555p", "kan:9999s", "ckan:7777z"),
            how = "Four kans and a pair. The rarest yakuman.", focus = Yaku.SUUKANTSU),
        ExampleHand("Blessing of Heaven (yakuman)", "123m456p789s23s55p", "4s", tsumo = true, seatWind = Tiles.EAST, tenhou = true,
            how = "The dealer's starting hand plus their very first draw is already complete.", focus = Yaku.TENHOU),
        ExampleHand("Blessing of Earth (yakuman)", "123m456p789s23s55p", "4s", tsumo = true, chiihou = true,
            how = "A non-dealer completes their hand with their very first draw, before anyone has called.", focus = Yaku.CHIIHOU),
    )

    /** Every example hand, for quizzes. */
    val everything: List<ExampleHand> get() = all + more

    /** An example hand for each yaku: one made for it, or else one that contains it. */
    fun forYaku(y: Yaku): ExampleHand? =
        (all + more).firstOrNull { it.focus == y } ?: (all + more).firstOrNull { e -> e.score()?.yaku?.any { it.yaku == y } == true }

    /** The example for the current hour (changes every hour). */
    fun ofHour(millis: Long = System.currentTimeMillis()): ExampleHand = all[((millis / 3_600_000L) % all.size).toInt()]

    /** Minutes until the hourly example changes. */
    fun minutesLeft(millis: Long = System.currentTimeMillis()): Int = (60 - (millis / 60_000L) % 60).toInt()
}

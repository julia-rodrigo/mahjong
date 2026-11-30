package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One colour theme for the whole app. Tiles keep their traditional colours in every theme. */
class AppColors(
    val name: String,
    val light: Boolean,
    val felt: Long, val feltLight: Long, val feltDark: Long, val panel: Long,
    val ink: Long, val inkDim: Long,
    val gold: Long, val good: Long, val warn: Long, val bad: Long, val blue: Long,
    val table: Long, val tableLine: Long,
    val tileBack: Long = 0xFF2E7BB8, val tileBackEdge: Long = 0xFF1C4F7A, val tileBackRim: Long = 0xFF7FB6E3,
)

private val DARK_ACCENTS = longArrayOf(0xFFF2C14E, 0xFF6FE08A, 0xFFFFB454, 0xFFFF7B6B, 0xFF7DB7FF)

val THEMES: List<AppColors> = listOf(
    AppColors("Classic green", false, 0xFF0E3B2A, 0xFF175239, 0xFF0A2A1E, 0xFF12241C, 0xFFF3F1E7, 0xFFB5C2B8,
        DARK_ACCENTS[0], DARK_ACCENTS[1], DARK_ACCENTS[2], DARK_ACCENTS[3], DARK_ACCENTS[4], 0xFF0F4430, 0xFF1E6A4C),
    AppColors("Soft sage", false, 0xFF3D5A4C, 0xFF4E6E5E, 0xFF2F473B, 0xFF33493E, 0xFFF4F1E8, 0xFFC9D3CC,
        0xFFF0CF85, 0xFF9BE3AE, 0xFFF5C489, 0xFFF29A8E, 0xFFA8CCF5, 0xFF46665A, 0xFF5E8273),
    AppColors("Midnight blue", false, 0xFF14233F, 0xFF1F3459, 0xFF0D182E, 0xFF15203A, 0xFFEEF2FA, 0xFFAFBBD3,
        DARK_ACCENTS[0], DARK_ACCENTS[1], DARK_ACCENTS[2], DARK_ACCENTS[3], 0xFF8EC2FF, 0xFF1A2D52, 0xFF2D4675,
        tileBack = 0xFFB23A48, tileBackEdge = 0xFF7A2430, tileBackRim = 0xFFE59AA3),
    AppColors("Ocean teal", false, 0xFF0F3F44, 0xFF17575D, 0xFF0A2C30, 0xFF10292C, 0xFFEFF7F6, 0xFFAFC9C7,
        DARK_ACCENTS[0], DARK_ACCENTS[1], DARK_ACCENTS[2], DARK_ACCENTS[3], DARK_ACCENTS[4], 0xFF114A50, 0xFF23707A),
    AppColors("Warm wood", false, 0xFF4A3426, 0xFF5E4332, 0xFF35251B, 0xFF3A2A1F, 0xFFF7EFE6, 0xFFD3C1B0,
        0xFFF5C96A, 0xFF9AD98F, 0xFFFFB866, 0xFFFF8A7A, 0xFF9CC7F0, 0xFF5A3F2D, 0xFF7A5940,
        tileBack = 0xFF2F6B4F, tileBackEdge = 0xFF1E4634, tileBackRim = 0xFF8CC3A8),
    AppColors("Charcoal", false, 0xFF26282B, 0xFF33363A, 0xFF1B1C1F, 0xFF202225, 0xFFF1F1F1, 0xFFB7B9BD,
        DARK_ACCENTS[0], DARK_ACCENTS[1], DARK_ACCENTS[2], DARK_ACCENTS[3], DARK_ACCENTS[4], 0xFF2E3135, 0xFF464A50),
    AppColors("Lavender", false, 0xFF3B3352, 0xFF4B4268, 0xFF2D273F, 0xFF332C47, 0xFFF5F2FB, 0xFFCBC3DD,
        0xFFF2CF7A, 0xFF9DE3B4, 0xFFF7C08A, 0xFFF59AA6, 0xFFB1C8FA, 0xFF453C60, 0xFF61577F,
        tileBack = 0xFF6B5BA8, tileBackEdge = 0xFF483C74, tileBackRim = 0xFFC2B6EC),
    AppColors("Sakura", true, 0xFFF6E4E7, 0xFFEBCDD3, 0xFFEFD6DB, 0xFFFFF6F7, 0xFF3A2A2E, 0xFF7A6267,
        0xFFB87A00, 0xFF2E8B4E, 0xFFB86200, 0xFFC0392B, 0xFF2F64B5, 0xFFE9C7CE, 0xFFD3A4AF,
        tileBack = 0xFFD06A84, tileBackEdge = 0xFF9E4A5F, tileBackRim = 0xFFF2B8C7),
    AppColors("Sand", true, 0xFFF3EAD8, 0xFFE6D8BC, 0xFFECDFC6, 0xFFFFFAF0, 0xFF3B3226, 0xFF7A6D5A,
        0xFFB07A00, 0xFF2E7D45, 0xFFB35C00, 0xFFB83A2C, 0xFF2C5FA8, 0xFFE3D1AE, 0xFFC9B38A,
        tileBack = 0xFF3E7E6A, tileBackEdge = 0xFF285646, tileBackRim = 0xFFA5D3C2),
    AppColors("Matcha cream", true, 0xFFE7EFDF, 0xFFD3E2C6, 0xFFDCE7D1, 0xFFF8FBF4, 0xFF27352B, 0xFF5F6F62,
        0xFFA87400, 0xFF2B7D47, 0xFFB05E00, 0xFFB53A2E, 0xFF2D63A8, 0xFFCFE0BF, 0xFFA9C496),
)

private fun c(v: Long) = Color(v)

/** The current colours. Reading these inside composables makes the screen follow theme changes. */
object Palette {
    private var t by mutableStateOf(THEMES[0])
    val current: AppColors get() = t
    fun use(theme: AppColors) { t = theme }

    val Felt get() = c(t.felt)
    val FeltLight get() = c(t.feltLight)
    val FeltDark get() = c(t.feltDark)
    val Panel get() = c(t.panel)
    val Ink get() = c(t.ink)
    val InkDim get() = c(t.inkDim)
    val Gold get() = c(t.gold)
    val Good get() = c(t.good)
    val Warn get() = c(t.warn)
    val Bad get() = c(t.bad)
    val Blue get() = c(t.blue)
    val Table get() = c(t.table)
    val TableLine get() = c(t.tableLine)
    val TileBack get() = c(t.tileBack)
    val TileBackEdge get() = c(t.tileBackEdge)
    val TileBackRim get() = c(t.tileBackRim)

    /** Text on gold buttons and chips. */
    val OnGold get() = if (t.light) Color.White else Color(0xFF2A2000)

    val TileFace = Color(0xFFFBF7EA)
    val TileEdge = Color(0xFFD9C79A)
    val TileRed = Color(0xFFC62828)
    val TileGreen = Color(0xFF1B7A3A)
    val TileBlue = Color(0xFF1F4FA3)
    val TileInk = Color(0xFF1E1E1E)
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (Palette.current.light) lightColorScheme(
        primary = Palette.Gold, onPrimary = Color.White, secondary = Palette.Good,
        background = Palette.Felt, surface = Palette.Panel, onBackground = Palette.Ink, onSurface = Palette.Ink,
        surfaceVariant = Palette.FeltLight, onSurfaceVariant = Palette.InkDim,
    ) else darkColorScheme(
        primary = Palette.Gold, onPrimary = Color(0xFF2A2000), secondary = Palette.Good,
        background = Palette.Felt, surface = Palette.Panel, onBackground = Palette.Ink, onSurface = Palette.Ink,
        surfaceVariant = Palette.FeltLight, onSurfaceVariant = Palette.InkDim,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

/** A row of theme swatches to choose from. */
@Composable
fun ThemePicker(selected: String, onPick: (AppColors) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (th in THEMES) {
            val on = th.name == selected
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(10.dp)).border(if (on) 3.dp else 1.dp, if (on) Palette.Gold else Palette.InkDim.copy(alpha = .4f), RoundedCornerShape(10.dp))
                    .clickable { onPick(th) }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(60.dp, 40.dp).clip(RoundedCornerShape(6.dp)).background(Color(th.felt)), contentAlignment = Alignment.Center) {
                    Row {
                        Box(Modifier.size(12.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(Color(th.tileBack)))
                        Box(Modifier.padding(start = 3.dp).size(12.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFFBF7EA)))
                        Box(Modifier.padding(start = 3.dp).size(12.dp, 16.dp).clip(RoundedCornerShape(2.dp)).background(Color(th.gold)))
                    }
                }
                Text(th.name, color = Palette.Ink, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center, lineHeight = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

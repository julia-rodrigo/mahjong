package mahjong.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import mahjong.engine.Examples
import mahjong.engine.Yaku
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class YakuPictureTest {
    @get:Rule val rule = createComposeRule()

    @Test fun rinshanCard() {
        val e = Examples.forYaku(Yaku.RINSHAN)!!
        rule.setContent {
            AppTheme {
                Box(Modifier.width(411.dp).background(Palette.Felt).padding(10.dp)) {
                    ExampleCard(e, labels = true, tile = 24.dp, details = true)
                }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/30-rinshan.png")
    }

    @Test fun rinshanSteps() {
        rule.setContent {
            AppTheme {
                androidx.compose.foundation.layout.Column(Modifier.width(411.dp).background(Palette.Felt).padding(10.dp)) {
                    androidx.compose.material3.Text("Tsumo Rinshan Kaihou, step by step", color = Palette.Ink, fontSize = androidx.compose.ui.unit.TextUnit(20f, androidx.compose.ui.unit.TextUnitType.Sp))
                    RinshanSteps(labels = true, tile = 24.dp)
                }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/31-rinshan-steps.png")
    }
}

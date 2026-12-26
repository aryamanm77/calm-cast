package app.calmcast

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import app.calmcast.ui.SubtitleProgress
import app.calmcast.ui.scheme
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36], qualifiers = "w360dp-h640dp-mdpi")
class ProgressTest {
    @get:Rule(order = 0) val framework = FrameworkRule(false)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun broadProgress() {
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme(colorScheme = scheme(emptyMap())) {
                    Box(Modifier.width(320.dp)) { SubtitleProgress("Generating subtitles", 18) }
                }
            }
        }
        compose.onNodeWithText("18%").assertIsDisplayed()
        compose
            .onNodeWithTag("Subtitle progress")
            .assertWidthIsEqualTo(320.dp)
            .assertHeightIsEqualTo(18.dp)
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.18f, 0f..1f))
    }
}

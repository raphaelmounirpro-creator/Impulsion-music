package be.raph.pulse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import be.raph.pulse.feature.player.trackSwipe
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackSwipeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyLongHorizontalSwipesChangeTracksOnce() {
        val commands = mutableListOf<String>()
        compose.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(260.dp).testTag("record").trackSwipe(
                        enabled = true,
                        previous = { commands.add("previous") },
                        next = { commands.add("next") },
                    ),
                )
            }
        }

        compose.onNodeWithTag("record").performTouchInput {
            swipeLeft()
            swipeRight()
            swipeUp()
            swipe(center, center + Offset(16.dp.toPx(), 0f))
        }
        compose.runOnIdle {
            assertEquals(listOf("next", "previous"), commands)
        }
    }
}

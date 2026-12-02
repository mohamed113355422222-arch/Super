package com.supershade.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.supershade.domain.tile.TileCapability
import com.supershade.domain.tile.TileDefinition
import com.supershade.settings.TileGridColumns
import com.supershade.settings.TileShape
import com.supershade.settings.TileSize
import com.supershade.ui.shade.LocalSwipeToDismissActive
import com.supershade.ui.shade.QuickSettingsGrid
import com.supershade.ui.shade.pixel.PixelBrightnessSlider
import com.supershade.ui.theme.LocalShadeShapeScheme
import com.supershade.ui.theme.LocalShadeTheme
import com.supershade.ui.theme.ShadeShapeScheme
import com.supershade.ui.theme.ShadeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ShadeControlsInteractionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pixelBrightnessSlider_yieldsVerticalDragAndRespondsToHorizontalScrub() {
        var latestBrightness = 128
        var swipeLockActive = false

        composeRule.setContent {
            MaterialTheme {
                var brightness by remember { mutableIntStateOf(128) }
                CompositionLocalProvider(
                    LocalShadeTheme provides ShadeTheme.Pixel,
                    LocalShadeShapeScheme provides ShadeShapeScheme.forTheme(
                        ShadeTheme.Pixel,
                        TileShape.SQUIRCLE,
                    ),
                    LocalSwipeToDismissActive provides { swipeLockActive = it },
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        PixelBrightnessSlider(
                            brightness = brightness,
                            onBrightnessChange = {
                                brightness = it
                                latestBrightness = it
                            },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val sliderNode = composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        )

        // Vertical drag across slider must yield without mutating brightness or leaking lock
        sliderNode.performTouchInput {
            down(center)
            moveBy(Offset(4f, -120f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals(128, latestBrightness)
        assertFalse(swipeLockActive)

        // Horizontal scrub across slider must update brightness and release swipe lock on UP
        sliderNode.performTouchInput {
            down(center)
            moveBy(Offset(200f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertTrue("Expected brightness to increase on rightward scrub, was $latestBrightness", latestBrightness > 128)
        assertFalse(swipeLockActive)
    }

    @Test
    fun quickSettingsGrid_editModeStationaryLongPressReordersTiles() {
        val sampleTiles = listOf(
            TileDefinition(id = "wifi", label = "Wi-Fi", isActive = true, capability = TileCapability.FULL_TOGGLE, subtitle = "On"),
            TileDefinition(id = "bt", label = "Bluetooth", isActive = false, capability = TileCapability.FULL_TOGGLE, subtitle = "Off"),
            TileDefinition(id = "flashlight", label = "Flashlight", isActive = false, capability = TileCapability.FULL_TOGGLE, subtitle = "Off"),
            TileDefinition(id = "location", label = "Location", isActive = true, capability = TileCapability.FULL_TOGGLE, subtitle = "On"),
        )
        val moves = mutableListOf<Pair<Int, Int>>()

        composeRule.setContent {
            MaterialTheme {
                var tiles by remember { mutableStateOf(sampleTiles) }
                CompositionLocalProvider(
                    LocalShadeTheme provides ShadeTheme.OneUI,
                    LocalShadeShapeScheme provides ShadeShapeScheme.forTheme(
                        ShadeTheme.OneUI,
                        TileShape.SQUIRCLE,
                    ),
                ) {
                    QuickSettingsGrid(
                        tiles = tiles,
                        theme = ShadeTheme.OneUI,
                        isShizukuConnected = false,
                        isExpanded = true,
                        tileColumns = TileGridColumns.STANDARD,
                        tileShape = TileShape.SQUIRCLE,
                        tileSize = TileSize.STANDARD,
                        isEditing = true,
                        onMoveTile = { from, to ->
                            moves.add(from to to)
                            val mutable = tiles.toMutableList()
                            val moved = mutable.removeAt(from)
                            mutable.add(to, moved)
                            tiles = mutable
                        },
                        onTileClick = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()

        val firstBounds = composeRule.onNodeWithText("Wi-Fi").fetchSemanticsNode().boundsInRoot
        val secondBounds = composeRule.onNodeWithText("Bluetooth").fetchSemanticsNode().boundsInRoot
        val dx = secondBounds.center.x - firstBounds.center.x
        val dy = secondBounds.center.y - firstBounds.center.y

        // Stationary long-press over first tile, then drag to second tile
        composeRule.onNodeWithText("Wi-Fi").performTouchInput {
            down(center)
            advanceEventTime(650L)
            moveBy(Offset(dx, dy))
            up()
        }
        composeRule.waitForIdle()

        assertTrue("Expected stationary long-press drag to reorder tiles, got moves=$moves", moves.isNotEmpty())
        assertEquals(0, moves.first().first)
    }
}

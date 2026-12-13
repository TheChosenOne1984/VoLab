package de.volab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import de.volab.app.privacy.Box as PxBox
import de.volab.app.ui.importflow.REDACTION_EDITOR_TAG
import de.volab.app.ui.importflow.RedactionCanvas
import de.volab.app.ui.importflow.Viewport
import org.junit.Rule
import org.junit.Test

/** Kai: blacking out on the small preview was hard and inaccurate. The editor must draw exactly, zoom and black out tapped lines. */
class RedactionEditorTest {
    @get:Rule val compose = createComposeRule()

    private val boxes = mutableListOf<PxBox>()
    private var viewport = Viewport()
    private val line = PxBox(10, 40, 90, 50)

    private fun show() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        compose.setContent {
            var vp by remember { mutableStateOf(Viewport()) }
            Box(Modifier.size(300.dp)) {
                RedactionCanvas(
                    image = image,
                    lines = listOf(line),
                    viewport = vp,
                    onViewport = {
                        vp = it
                        viewport = it
                    },
                    onBox = { boxes += it },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    @Test
    fun boxStartsExactlyWhereTheFingerWentDown() {
        show()
        compose.onNodeWithTag(REDACTION_EDITOR_TAG).performTouchInput {
            down(Offset(width * 0.2f, height * 0.2f))
            moveTo(Offset(width * 0.3f, height * 0.3f))
            moveTo(Offset(width * 0.35f, height * 0.32f))
            up()
        }
        compose.waitForIdle()
        assertThat(boxes).hasSize(1)
        val b = boxes.single()
        assertThat(b.left).isIn(19..21)
        assertThat(b.top).isIn(19..21)
        assertThat(b.right).isIn(34..36)
        assertThat(b.bottom).isIn(31..33)
    }

    @Test
    fun tappingATextLineBlacksOutTheWholeLine() {
        show()
        compose.onNodeWithTag(REDACTION_EDITOR_TAG).performTouchInput { click(Offset(width * 0.5f, height * 0.45f)) }
        compose.waitForIdle()
        assertThat(boxes).containsExactly(PxBox(8, 38, 92, 52))
    }

    @Test
    fun tappingBesideTextDoesNothing() {
        show()
        compose.onNodeWithTag(REDACTION_EDITOR_TAG).performTouchInput { click(Offset(width * 0.5f, height * 0.8f)) }
        compose.waitForIdle()
        assertThat(boxes).isEmpty()
    }

    @Test
    fun pinchZoomsAndBoxesStillLandOnTheRightPixels() {
        show()
        val node = compose.onNodeWithTag(REDACTION_EDITOR_TAG)
        node.performTouchInput {
            pinch(
                start0 = Offset(width * 0.45f, height * 0.5f),
                end0 = Offset(width * 0.25f, height * 0.5f),
                start1 = Offset(width * 0.55f, height * 0.5f),
                end1 = Offset(width * 0.75f, height * 0.5f),
            )
        }
        compose.waitForIdle()
        // Zooming adds no box.
        assertThat(boxes).isEmpty()
        assertThat(viewport.scale).isGreaterThan(2f)
        // Box drawn on screen must map back through the zoom.
        val v = viewport
        node.performTouchInput {
            down(Offset(width * 0.4f, height * 0.4f))
            moveTo(Offset(width * 0.6f, height * 0.6f))
            up()
        }
        compose.waitForIdle()
        val b = boxes.single()
        node.performTouchInput {
            val px = width / 100f
            val expectedLeft = ((width * 0.4f - v.offset.x) / v.scale / px)
            val expectedRight = ((width * 0.6f - v.offset.x) / v.scale / px)
            assertThat(b.left.toFloat()).isWithin(1.5f).of(expectedLeft)
            assertThat(b.right.toFloat()).isWithin(1.5f).of(expectedRight)
            // Zoomed in: a box across 20 % of the screen covers less than 20 % of the image.
            assertThat(b.right - b.left).isLessThan(10)
        }
    }
}

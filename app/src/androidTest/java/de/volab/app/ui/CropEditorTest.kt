package de.volab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import de.volab.app.ui.importflow.CROP_EDITOR_TAG
import de.volab.app.ui.importflow.CropEditor
import de.volab.app.ui.importflow.CropRect
import org.junit.Rule
import org.junit.Test

/** The crop corner must follow the finger directly – also for tiny movements (no touch slop). */
class CropEditorTest {
    @get:Rule val compose = createComposeRule()

    private var result: CropRect? = null

    private fun show() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        compose.setContent {
            Box(Modifier.size(300.dp)) {
                CropEditor(image, CropRect(), onRect = { result = it }, contentDescription = "", modifier = Modifier.fillMaxSize())
            }
        }
    }

    @Test
    fun cornerGoesWhereTheFingerGoes() {
        show()
        compose.onNodeWithTag(CROP_EDITOR_TAG).performTouchInput {
            down(Offset(width * 0.95f, height * 0.95f))
            moveTo(Offset(width * 0.5f, height * 0.6f))
            moveTo(Offset(width * 0.5f, height * 0.6f))
            up()
        }
        compose.waitForIdle()
        assertThat(result!!.r).isWithin(0.01f).of(0.5f)
        assertThat(result!!.b).isWithin(0.01f).of(0.6f)
    }

    /** Like the import screen: the frame is kept by the caller and fed back in after every drag. */
    private fun showHoisted() {
        val image = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        compose.setContent {
            var rect by remember { mutableStateOf(CropRect()) }
            Box(Modifier.size(300.dp).background(Color.White)) {
                CropEditor(
                    image,
                    rect,
                    onRect = {
                        rect = it
                        result = it
                    },
                    contentDescription = "",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    @Test
    fun secondAndThirdDragStillFollowTheFinger() {
        showHoisted()
        val editor = compose.onNodeWithTag(CROP_EDITOR_TAG)
        editor.performTouchInput {
            down(Offset(width * 0.95f, height * 0.95f))
            moveTo(Offset(width * 0.6f, height * 0.6f))
            up()
        }
        compose.waitForIdle()
        assertThat(result!!.r).isWithin(0.01f).of(0.6f)

        // Second drag of the same corner: the frame must follow WHILE the finger is down (Kai's bug: it only
        // jumped there after lifting the finger).
        editor.performTouchInput {
            down(Offset(width * 0.6f, height * 0.6f))
            moveTo(Offset(width * 0.8f, height * 0.7f))
        }
        compose.waitForIdle()
        // Measured below the magnifier, which is drawn above the finger.
        assertThat(isDimmed(0.7f, 0.65f)).isFalse() // now inside the frame
        assertThat(isDimmed(0.9f, 0.65f)).isTrue() // still outside
        editor.performTouchInput { up() }
        compose.waitForIdle()
        assertThat(result!!.r).isWithin(0.01f).of(0.8f)
        assertThat(result!!.b).isWithin(0.01f).of(0.7f)

        // Then move the whole frame, twice; it follows while dragging.
        repeat(2) {
            val before = result!!
            editor.performTouchInput {
                down(Offset(width * 0.4f, height * 0.4f))
                moveBy(Offset(-width * 0.02f, -height * 0.02f))
            }
            compose.waitForIdle()
            // Just left of the old frame edge is inside the moved frame.
            assertThat(isDimmed(before.l - 0.01f, 0.5f)).isFalse()
            editor.performTouchInput { up() }
            compose.waitForIdle()
            assertThat(result!!.l).isWithin(0.005f).of(before.l - 0.02f)
            assertThat(result!!.r - result!!.l).isWithin(0.001f).of(before.r - before.l)
        }
    }

    /** True if the editor dims this point, i.e. it lies outside the crop frame as currently drawn. */
    private fun isDimmed(x: Float, y: Float): Boolean {
        val img = compose.onNodeWithTag(CROP_EDITOR_TAG).captureToImage().toPixelMap()
        val c = img[(x * img.width).toInt().coerceIn(0, img.width - 1), (y * img.height).toInt().coerceIn(0, img.height - 1)]
        // White background shows through inside the frame; outside it is dimmed.
        return c.red < 0.5f
    }

    @Test
    fun tinyMovementsCountToo() {
        show()
        compose.onNodeWithTag(CROP_EDITOR_TAG).performTouchInput {
            down(Offset(width * 0.95f, height * 0.95f))
            moveBy(Offset(-3f, 0f))
            up()
        }
        compose.waitForIdle()
        assertThat(result!!.r).isLessThan(0.95f)
    }
}

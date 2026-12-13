package de.volab.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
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

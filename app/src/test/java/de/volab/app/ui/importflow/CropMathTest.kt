package de.volab.app.ui.importflow

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CropMathTest {
    private val start = CropRect(0.1f, 0.1f, 0.9f, 0.9f)

    @Test fun corner_goesExactlyToThePosition() {
        assertThat(moveHandle(start, Handle.BR, 0.5f, 0.6f)).isEqualTo(CropRect(0.1f, 0.1f, 0.5f, 0.6f))
        assertThat(moveHandle(start, Handle.TL, 0.3f, 0.2f)).isEqualTo(CropRect(0.3f, 0.2f, 0.9f, 0.9f))
    }

    @Test fun corner_staysInsideImage_andKeepsMinimumSize() {
        assertThat(moveHandle(start, Handle.BR, 1.4f, -0.2f)).isEqualTo(CropRect(0.1f, 0.1f, 1f, 0.1f + 0.08f))
    }

    @Test fun afterHittingTheEdge_cornerFollowsTheFingerAgain() {
        // Absolute positioning: going past the edge and back does not leave an offset behind.
        val pastEdge = moveHandle(start, Handle.BR, 1.3f, 0.9f)
        assertThat(moveHandle(pastEdge, Handle.BR, 0.7f, 0.9f).r).isEqualTo(0.7f)
    }

    @Test fun move_keepsSize_andStaysInside() {
        val moved = moveHandle(start, Handle.MOVE, 0.5f, 0.5f)
        assertThat(moved.l).isWithin(1e-6f).of(0.2f)
        assertThat(moved.r).isWithin(1e-6f).of(1f)
        assertThat(moved.r - moved.l).isWithin(1e-6f).of(0.8f)
    }
}

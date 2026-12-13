package de.volab.app.ui.importflow

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ViewportTest {
    private val view = Size(300f, 300f)

    @Test
    fun `zooming keeps the point under the fingers in place`() {
        val c = Offset(100f, 120f)
        val v = Viewport().transform(c, Offset.Zero, 2f, view)
        assertThat(v.scale).isEqualTo(2f)
        val before = Viewport().toBase(c)
        assertThat(v.toBase(c).x).isWithin(0.01f).of(before.x)
        assertThat(v.toBase(c).y).isWithin(0.01f).of(before.y)
    }

    @Test
    fun `zoom is limited and the image never leaves the view`() {
        val v = Viewport().transform(Offset(150f, 150f), Offset.Zero, 100f, view)
        assertThat(v.scale).isEqualTo(6f)
        val out = Viewport().transform(Offset(150f, 150f), Offset.Zero, 0.1f, view)
        assertThat(out.scale).isEqualTo(1f)
        assertThat(out.offset).isEqualTo(Offset.Zero)
        val panned = v.transform(Offset(150f, 150f), Offset(5000f, 5000f), 1f, view)
        assertThat(panned.offset).isEqualTo(Offset.Zero)
    }

    @Test
    fun `box maps screen points to image pixels through the zoom`() {
        val f = fit(300f, 300f, 100, 100)
        val v = Viewport(scale = 2f, offset = Offset(-150f, -150f))
        // Screen (150,150) is base (150,150) = image (50,50); screen (210,180) is base (180,165) = image (60,55).
        val b = boxFor(Offset(210f, 180f), Offset(150f, 150f), v, f, 100, 100)
        assertThat(listOf(b.left, b.top, b.right, b.bottom)).containsExactly(50, 50, 60, 55).inOrder()
    }
}

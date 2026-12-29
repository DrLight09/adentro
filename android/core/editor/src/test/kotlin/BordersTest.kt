import io.github.drlight09.adentro.editor.Area
import io.github.drlight09.adentro.editor.contentBox
import org.junit.Assert.assertEquals
import org.junit.Test

class BordersTest {
    private fun frame(seed: Int) = IntArray(100 * 100) { p ->
        val y = p / 100
        if (y < 10 || y >= 80) 0 else ((p * 37 + seed * 91) % 251) * 0x010101
    }

    @Test fun quitaFranjasDeArribaYAbajo() {
        val box = contentBox(listOf(frame(1), frame(2), frame(3)), 100, 100)!!
        assertEquals(0.10f, box.y, 0.001f)
        assertEquals(0.70f, box.h, 0.001f)
        assertEquals(1f, box.w, 0.001f)
    }

    @Test fun todoLisoNoDejaImagen() {
        assertEquals(null, contentBox(listOf(IntArray(100)), 10, 10))
    }

    @Test fun unLadoMantieneLaProporcion() {
        val a = Area(0.2f, 0.2f, 0.4f, 0.4f).drag(false, null, 0.1f, 0f, 1f)
        assertEquals(a.w, a.h, 0.001f)
        assertEquals(0.5f, a.w, 0.001f)
    }
}

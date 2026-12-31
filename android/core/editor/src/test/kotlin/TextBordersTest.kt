import io.github.drlight09.adentro.editor.contentBox
import org.junit.Assert.assertEquals
import org.junit.Test

class TextBordersTest {
    // Franja de 30 filas arriba; letras amarillas en las filas 12 a 29, pegadas a la imagen.
    private fun frame(seed: Int, text: Boolean) = IntArray(100 * 100) { p ->
        val x = p % 100
        val y = p / 100
        when {
            y >= 30 -> ((p * 37 + seed * 91) % 251) * 0x010101
            text && y >= 12 && x in 20..79 && x % 3 != 0 -> 0xFFE000
            else -> 0
        }
    }

    @Test fun letrasEnAlgunosMomentos() = check(List(9) { frame(it, it >= 6) })

    @Test fun letrasSiempre() = check(List(9) { frame(it, true) })

    private fun check(frames: List<IntArray>) {
        val box = contentBox(frames, 100, 100)!!
        assertEquals(0.30f, box.y, 0.011f)
        assertEquals(0.70f, box.h, 0.011f)
        assertEquals(1f, box.w, 0.001f)
    }
}

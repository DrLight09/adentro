import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewTest {
    private val calls = mutableListOf<String>()
    private val gate = PreviewGate<String>({ c, ms -> check(c != "mal"); calls += "load $c $ms" }, { calls += "seek $it" }, { calls += "play" })

    @Test fun nadaLlegaAlReproductorSinContenido() {
        gate.seek(0); gate.play()
        runCatching { gate.load("mal", 0) }
        gate.seek(5)
        assertEquals(emptyList<String>(), calls)
        gate.load("a", 7); gate.seek(9); gate.play()
        assertEquals(listOf("load a 7", "seek 9", "play"), calls)
    }

    @Test fun elVideoCabeSinDeformarse() {
        assertEquals(Size(1000, 563), fit(1000, 2000, 16f / 9))
        assertEquals(Size(338, 600), fit(1000, 600, 9f / 16))
        assertEquals(Size(0, 0), fit(0, 0, 1f))
    }
}

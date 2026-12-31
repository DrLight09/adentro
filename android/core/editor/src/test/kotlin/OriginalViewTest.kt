import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OriginalViewTest {
    private val sizes = listOf(Size(1920, 1080), Size(1280, 720), Size(1080, 1920))
    private val two = Timeline().append(0, 1_000).append(1, 1_000)

    @Test fun enOriginalCadaBloqueConservaSuTamano() {
        val view = two.originalView { sizes[it.source] }
        assertEquals(Size(1920, 1080), view.canvas)
        assertEquals(Size(1280, 720), view.size(two.clips[1].visible(sizes[1])))
        assertEquals(1f, view.area(two.clips[0].visible(sizes[0])).w, 0f)
    }

    @Test fun conOrientacionesMezcladasElLienzoLosContieneATodos() {
        val view = two.append(2, 1_000).originalView { sizes[it.source] }
        assertEquals(Size(1920, 1920), view.canvas)
        assertEquals(Size(1080, 1920), view.size(1080f to 1920f))
    }

    @Test fun elLimiteReduceATodosPorIgual() {
        val view = two.originalView(960) { sizes[it.source] }
        assertEquals(Size(640, 360), view.size(1280f to 720f))
    }

    @Test fun laExportacionUsaUnSoloLienzo() {
        assertEquals(Size(1920, 1080), two.outputSize { sizes[it.source] })
    }

    @Test fun elLienzoCreceParaNoEncogerAlVertical() {
        val mixed = Timeline().append(0, 1_000).append(2, 1_000)
        assertEquals(Size(1920, 1080), mixed.outputSize { sizes[it.source] })
        assertEquals(Size(3414, 1920), mixed.outputSize(grow = 3840f) { sizes[it.source] })
        assertEquals(Size(1920, 1080), two.outputSize(grow = 3840f) { sizes[it.source] })
    }

    @Test fun recortarYUnirSinRecodificar() {
        val whole = Timeline().append(0, 5_000).append(1, 5_000)
        assertTrue(whole.joinsWhole { 5_000 })
        assertFalse(whole.rotate(1).joinsWhole { 5_000 })
        assertFalse(whole.trim(1_000, true).joinsWhole { 5_000 })
        assertTrue(Timeline().append(0, 5_000).trim(1_000, true).keepsFrames())
    }

    @Test fun cuandoNoHaceFaltaRecodificar() {
        val one = Timeline().append(0, 5_000)
        assertTrue(one.keepsPicture(5_000) && one.keepsSound())
        assertTrue(one.volume(1, 50).keepsPicture(5_000))
        assertFalse(one.volume(1, 50).keepsSound())
        assertFalse(one.rotate(1).keepsPicture(5_000))
        assertTrue(one.rotate(1).keepsSound())
        assertFalse(one.trim(1_000, true).keepsPicture(5_000))
        assertFalse(two.keepsSound())
    }
}

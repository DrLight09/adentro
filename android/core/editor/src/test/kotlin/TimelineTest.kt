import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineTest {
    private val base = Timeline().append(0, 10_000)

    @Test fun cortarNoCambiaLaDuracion() {
        val cut = base.split(4_000)
        assertEquals(listOf(0L to 4_000L, 4_000L to 10_000L), cut.clips.map { it.startMs to it.endMs })
        assertEquals(10_000L, cut.durationMs)
    }

    @Test fun laVelocidadCambiaLaDuracionYLaPosicion() {
        val fast = base.split(4_000).speed(1, 2f)
        assertEquals(8_000L, fast.durationMs)
        assertEquals(0 to 2_000L, fast.locate(1_000))
        assertEquals(1 to 5_000L, fast.locate(3_000))
    }

    @Test fun recortarAlCursor() {
        assertEquals(3_000L to 10_000L, base.trim(3_000, true).clips.single().let { it.startMs to it.endMs })
        assertEquals(0L to 3_000L, base.trim(3_000, false).clips.single().let { it.startMs to it.endMs })
    }

    @Test fun moverYQuitar() {
        val two = base.split(4_000)
        assertEquals(listOf(2, 1), two.move(2, -1).clips.map { it.id })
        assertEquals(listOf(2), two.remove(1).clips.map { it.id })
        assertEquals(1, base.remove(1).clips.size)
    }

    @Test fun noDejaTrozosDiminutos() {
        assertEquals(base, base.split(50))
        assertEquals(base, base.trim(9_950, true))
    }

    @Test fun arrastrarBordes() {
        val cut = base.trim(3_000, true)
        assertEquals(0L, cut.setEdge(1, true, -500, 10_000).clips.single().startMs)
        assertEquals(10_000L, cut.setEdge(1, false, 20_000, 10_000).clips.single().endMs)
        assertEquals(3_100L, cut.setEdge(1, false, 0, 10_000).clips.single().endMs)
    }

    @Test fun pasoPorCuadro() {
        val t = Timeline().append(0, 1000)
        var at = 0L
        repeat(30) { at = t.step(at, 1, 30.0) }
        assert(at == 1000L)
        repeat(30) { at = t.step(at, -1, 30.0) }
        assert(at == 0L)
    }
}

class OutputTest {
    private val source = Size(1920, 1080)
    private val base = Timeline().append(0, 10_000)

    @Test fun lonaRecorteYResolucion() {
        assertEquals(source, base.outputSize { source })
        assertEquals(Size(1080, 1920), base.rotate(1).outputSize { source })
        assertEquals(Size(960, 1080), base.crop(1, Area(w = 0.5f)).outputSize { source })
        assertEquals(Size(1920, 1920), base.format(Format(1f)).outputSize { source })
        assertEquals(Size(1280, 720), base.outputSize(720) { source })
    }

    @Test fun elPrimerBloqueDaLaFormaYNingunoSeEncoge() {
        val two = base.append(1, 5_000)
        val sizes = listOf(Size(720, 1280), Size(3840, 2160))
        assertEquals(Size(2160, 3840), two.outputSize { sizes[it.source] })
    }

    @Test fun girarConservaElEncuadreYSepararNoHeredaLaLona() {
        assertEquals(Area(0f, 0f, 1f, 0.5f), base.crop(1, Area(w = 0.5f)).rotate(1).clips.single().crop)
        assertEquals(listOf(Format(fill = true), Format(fill = true)), base.split(4_000).format(Format(1f)).apart().map { it.format })
    }
}

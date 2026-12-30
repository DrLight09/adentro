import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewsTest {
    private val base = Timeline().append(0, 1_000).append(1, 2_000).append(2, 1_000)

    @Test fun saltaAlBordeMasCercanoDelBloqueTocado() {
        assertEquals(960L, base.jump(1, 1_500, 25.0))
        assertEquals(3_000L, base.jump(3, 1_500, 25.0))
        assertEquals(null, base.jump(2, 1_500, 25.0))
    }

    @Test fun cortarDejaElNuevoBloqueALaDerecha() {
        val cut = base.split(500)
        assertEquals(base.nextId, cut.clips[1].id)
    }

    @Test fun elArchivoEnteroDeUnBloque() {
        val whole = base.speed(2, 2f).whole(2, 5_000).clips.single()
        assertEquals(0L to 5_000L, whole.startMs to whole.endMs)
        assertEquals(1f, whole.speed, 0f)
    }
}

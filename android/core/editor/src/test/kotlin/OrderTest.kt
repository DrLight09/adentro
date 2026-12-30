import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderTest {
    private val base = Timeline().append(0, 1_000).append(1, 1_000).append(2, 1_000)

    @Test fun ordenaQuitaYNuncaVacia() {
        assertEquals(listOf(3, 1, 2), base.arrange(listOf(3, 1, 2)).clips.map { it.id })
        assertEquals(listOf(2), base.arrange(listOf(2, 2, 99)).clips.map { it.id })
        assertEquals(base, base.arrange(emptyList()))
    }
}

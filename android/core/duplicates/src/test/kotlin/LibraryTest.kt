import io.github.drlight09.adentro.duplicates.*
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTest {
    private fun blocks(seed: Int, w: Int, h: Int, noise: Int = 0): Picture {
        val r = Random(seed)
        val cells = IntArray(48) { r.nextInt(256) }
        val n = Random(99)
        val pixels = IntArray(w * h) {
            val v = (cells[(it / w) * 8 / h * 6 + (it % w) * 6 / w] + if (noise > 0) n.nextInt(-noise, noise) else 0).coerceIn(0, 255)
            (255 shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Picture.fromArgb(pixels, w, h)
    }

    @Test fun laCopiaReescaladaPasaElFiltro() {
        assertEquals(true, Signature.of(blocks(1, 96, 128)).near(Signature.of(blocks(1, 60, 80, noise = 6))))
    }

    @Test fun dosImagenesSinRelacionNoPasan() {
        assertEquals(false, Signature.of(blocks(1, 96, 128)).near(Signature.of(blocks(2, 96, 128))))
    }

    @Test fun noSeEncadena() {
        // 0~1 y 1~2, pero 0 y 2 no coinciden: 2 no entra en el grupo de 0.
        val items = listOf(Rank(300, 3, 0), Rank(200, 2, 0), Rank(100, 1, 0))
        val found = groups(items) { a, b -> if (setOf(a, b) != setOf(0, 2)) Category.SAME_CAPTURE else null }
        assertEquals(listOf(Group(0, listOf(1 to Category.SAME_CAPTURE))), found)
    }

    @Test fun parecidosYFragmentosNoFormanGrupo() {
        val items = listOf(Rank(1, 1, 0), Rank(1, 1, 0))
        assertEquals(emptyList<Group>(), groups(items) { _, _ -> Category.SIMILAR })
        assertEquals(emptyList<Group>(), groups(items) { _, _ -> Category.FRAGMENT })
    }

    @Test fun avisaSiSeMarcaTodoElGrupo() {
        val group = Group(0, listOf(1 to Category.IDENTICAL))
        assertEquals(listOf(group), emptied(listOf(group), setOf(0, 1)))
        assertEquals(emptyList<Group>(), emptied(listOf(group), setOf(1)))
    }
}

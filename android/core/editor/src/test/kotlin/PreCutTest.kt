import io.github.drlight09.adentro.editor.*
import org.junit.Assert.assertEquals
import org.junit.Test

class PreCutTest {
    private val base = Timeline().append(0, 4_000)

    private fun run(mode: PreCutMode, a: Long, b: Long) =
        base.precut(1, mode, a, b).let { r -> r.timeline.clips.map { it.startMs to it.endMs } to r.selected }

    @Test fun losTresModos() {
        assertEquals(listOf(1_000L to 3_000L) to 1, run(PreCutMode.TRIM, 1_000, 3_000))
        assertEquals(listOf(0L to 1_000L, 3_000L to 4_000L) to 2, run(PreCutMode.CUT, 1_000, 3_000))
        assertEquals(listOf(3_000L to 4_000L) to 1, run(PreCutMode.CUT, 0, 3_000))
        assertEquals(listOf(0L to 2_000L, 2_000L to 4_000L) to 2, run(PreCutMode.SPLIT, 2_000, 4_000))
    }

    @Test fun noDejaBloquesVaciosNiDiminutos() {
        val whole = listOf(0L to 4_000L) to 1
        assertEquals(whole, run(PreCutMode.CUT, 0, 4_000))
        assertEquals(whole, run(PreCutMode.SPLIT, 50, 0))
        assertEquals(whole, run(PreCutMode.TRIM, 2_000, 2_050))
        assertEquals(listOf(2_000L to 4_000L) to 1, run(PreCutMode.CUT, 50, 2_000))
    }
}

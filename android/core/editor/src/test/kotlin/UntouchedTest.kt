import io.github.drlight09.adentro.editor.Timeline
import io.github.drlight09.adentro.editor.untouched
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UntouchedTest {
    private val one = Timeline().append(0, 5000)

    @Test fun soloSinCambios() {
        assertTrue(one.untouched(5000))
        assertFalse(one.split(2000).untouched(5000))
        assertFalse(one.speed(1, 2f).untouched(5000))
        assertFalse(one.rotate(1).untouched(5000))
        assertFalse(one.volume(1, 50).untouched(5000))
    }
}

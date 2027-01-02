import io.github.drlight09.adentro.media.concealedAlbums
import io.github.drlight09.adentro.media.mediaId
import io.github.drlight09.adentro.media.removeAlbum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumRulesTest {
    @Test fun loMetidoEnUnOcultoTambienSeOculta() =
        assertEquals(setOf(1L, 2L, 3L), concealedAlbums(setOf(1), mapOf(2L to 1L, 3L to 2L, 4L to 5L)))

    @Test fun ocultarElDeAdentroNoOcultaElDeAfuera() =
        assertEquals(setOf(2L), concealedAlbums(setOf(2), mapOf(2L to 1L)))

    @Test fun unCicloNoBloquea() =
        assertEquals(setOf(9L), concealedAlbums(setOf(9), mapOf(1L to 2L, 2L to 1L)))

    @Test fun borrarUnAlbumOcultoNoDestapaLoDeAdentro() {
        val (chosen, inside) = removeAlbum(1, setOf(1), mapOf(2L to 1L))
        assertEquals(setOf(2L), concealedAlbums(chosen, inside))
    }

    @Test fun borrarUnAlbumDentroDeUnOcultoNoDestapaNada() {
        val (chosen, inside) = removeAlbum(2, setOf(1), mapOf(2L to 1L, 3L to 2L))
        assertEquals(setOf(1L, 3L), concealedAlbums(chosen, inside))
    }

    @Test fun numeroDelIndice() {
        assertEquals(12L, mediaId("media", "12"))
        assertEquals(12L, mediaId("com.android.providers.media.documents", "video:12"))
        assertNull(mediaId("otra.app", "12"))
    }
}

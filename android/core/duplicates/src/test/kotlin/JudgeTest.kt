import io.github.drlight09.adentro.duplicates.*
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Casos sintéticos: detectan regresiones. No sustituyen al banco de casos reales. */
class JudgeTest {
    private fun canvas(w: Int, h: Int, draw: java.awt.Graphics2D.() -> Unit) = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also {
        val g = it.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.draw()
        g.dispose()
    }

    private fun words(r: Random) = List(5) { List(r.nextInt(2, 8)) { "abcdefghij".random(r) }.joinToString("") }.joinToString(" ")

    private fun chat(seed: Int) = canvas(720, 1280) {
        val r = Random(seed)
        color = Color(236, 229, 221); fillRect(0, 0, 720, 1280)
        color = Color(0, 128, 105); fillRect(0, 0, 720, 120)
        font = Font(Font.SANS_SERIF, Font.PLAIN, 30)
        for (i in 0 until 8) {
            val x = if (i % 2 == 0) 30 else 210
            color = if (i % 2 == 0) Color.WHITE else Color(217, 253, 211)
            fillRoundRect(x, 160 + i * 130, 480, 100, 20, 20)
            color = Color.BLACK; drawString(words(r), x + 20, 220 + i * 130)
        }
    }

    private fun scene(seed: Int, shift: Int = 0, eyesOpen: Boolean = true) = canvas(720, 1280) {
        val r = Random(seed)
        color = Color(90, 120, 150); fillRect(0, 0, 720, 1280)
        repeat(9) {
            color = Color(r.nextInt(256), r.nextInt(256), r.nextInt(256))
            fillOval(r.nextInt(0, 600) + shift, r.nextInt(0, 1100), r.nextInt(80, 250), r.nextInt(80, 250))
        }
        color = Color(224, 180, 150); fillOval(260, 350, 200, 240)
        color = Color(20, 20, 20)
        if (eyesOpen) { fillOval(310, 430, 25, 20); fillOval(390, 430, 25, 20) }
        else { fillRect(310, 439, 25, 3); fillRect(390, 439, 25, 3) }
    }

    private fun recompress(source: BufferedImage, scale: Double, quality: Float): BufferedImage {
        val small = canvas((source.width * scale).toInt(), (source.height * scale).toInt()) {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(source, 0, 0, (source.width * scale).toInt(), (source.height * scale).toInt(), null)
        }
        val bytes = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val param = writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = quality }
        ImageIO.createImageOutputStream(bytes).use { writer.output = it; writer.write(null, IIOImage(small, null, null), param) }
        return ImageIO.read(ByteArrayInputStream(bytes.toByteArray()))
    }

    private fun picture(i: BufferedImage) = Picture.fromArgb(i.getRGB(0, 0, i.width, i.height, null, 0, i.width), i.width, i.height).fit(1024)
    private fun still(i: BufferedImage, at: String? = null) = Still(picture(i), at)
    private fun images(a: BufferedImage, b: BufferedImage) = judgeImages(still(a), still(b)).category

    @Test fun recompresionesSonLaMismaToma() {
        for (source in listOf(chat(1), scene(5))) {
            assertEquals(Category.SAME_CAPTURE, images(source, recompress(source, 1.0, 0.6f)))
            assertEquals(Category.SAME_CAPTURE, images(source, recompress(source, 0.5, 0.75f)))
        }
    }

    @Test fun textosDistintosNoSonDuplicados() = assertNotEquals(Category.SAME_CAPTURE, images(chat(1), chat(2)))

    @Test fun ojosCerradosNoEsDuplicado() = assertEquals(Category.SIMILAR, images(scene(5), scene(5, eyesOpen = false)))

    @Test fun rafagaNoEsDuplicado() = assertNotEquals(Category.SAME_CAPTURE, images(scene(5), scene(5, shift = 6)))

    @Test fun unaSolaCifraDistintaALaMismaResolucion() {
        fun amount(d: String) = canvas(720, 1280) {
            drawImage(chat(1), 0, 0, null)
            color = Color.BLACK; font = Font(Font.SANS_SERIF, Font.PLAIN, 30); drawString(d, 600, 220)
        }
        assertEquals(Category.SIMILAR, images(amount("3"), amount("8")))
    }

    @Test fun horasDeCamaraDistintasMandan() {
        assertEquals(Category.SIMILAR, judgeImages(still(scene(5), "10:00:01"), still(scene(5), "10:00:02")).category)
    }

    /** Cuadro sintético: bloques propios de cada escena; [patch] tapa la esquina inferior derecha. */
    private fun cell(scene: Int, noise: Int = 0, patch: Boolean = false, border: Int = 0): ByteArray {
        val r = Random(scene)
        val blocks = IntArray(64) { r.nextInt(30, 230) }
        val n = Random(scene * 31 + noise)
        return ByteArray(GRID * GRID) {
            val x = it % GRID
            val y = it / GRID
            if (y < border || y >= GRID - border) 0 else {
                var v = blocks[(y - border) * 8 / (GRID - 2 * border) * 8 + x / 8]
                if (noise > 0) v += n.nextInt(-noise, noise)
                if (patch && x >= 40 && y >= 40) v = if ((x / 4 + y / 4) % 2 == 0) 250 else 150
                v.coerceIn(30, 255).toByte()
            }
        }
    }

    private var requested = 0

    /** content(segundo) = escena visible; el volumen depende de la escena y del instante. */
    private fun video(
        seconds: Int, sound: Int? = 0, noise: Int = 0, patch: Boolean = false, border: Int = 0, timeline: ((Int) -> Int)? = null, content: (Int) -> Int,
    ) = object : VideoSource {
        override val durationMs = seconds * 1000L
        override val audio = sound?.let { salt ->
            FloatArray(seconds * 20) { val s = it / 20; Random((timeline?.invoke(s) ?: (content(s) * 1000 + s)) * 100 + it % 20 / 5 + salt).nextFloat() * 4 }
        }
        override fun frame(ms: Long): ByteArray {
            requested++
            return cell(content((ms / 1000).toInt().coerceIn(0, seconds - 1)), noise, patch, border)
        }
    }

    private fun shot(t: Int) = 10 + t / 2
    private fun judge(a: VideoSource, b: VideoSource) = judgeVideos(a, b)

    @Test fun parcheEnLaEsquinaYPortadaDistinta() {
        val v = judge(video(300) { shot(it) }, video(300, patch = true, noise = 8) { if (it < 5) 900 else shot(it) })
        assertEquals(Category.SAME_CAPTURE, v.category)
    }

    @Test fun recomprimidoConFranjas() {
        assertEquals(Category.SAME_CAPTURE, judge(video(60) { shot(it) }, video(60, noise = 12, border = 8) { shot(it) }).category)
    }

    @Test fun corteDelMedioLoEncuentraElSonido() {
        val v = judge(video(100, timeline = { shot(it + 137) * 1000 + it + 137 }) { shot(it + 137) }, video(600) { shot(it) })
        assertEquals(Category.FRAGMENT, v.category)
        assertEquals(137_000L, v.offsetMs)
    }

    @Test fun inicioDeUnVideoLargoSinSonido() {
        assertEquals(Category.FRAGMENT, judge(video(550, sound = null) { shot(it) }, video(1600, sound = null) { shot(it) }).category)
    }

    @Test fun mismoSonidoConOtraImagenSoloSeSenala() {
        val base = video(120) { shot(it) }
        val other = object : VideoSource by base { override fun frame(ms: Long) = cell(5000 + (ms / 2000).toInt()) }
        assertEquals(Category.SIMILAR, judge(base, other).category)
    }

    @Test fun cierreComunNoEsDuplicado() {
        val a = video(40) { if (it >= 34) 900 else 100 + it / 2 }
        val b = video(95) { if (it >= 89) 900 else 300 + it / 2 }
        assertEquals(Category.DISTINCT, judge(a, b).category)
    }

    @Test fun fondoFijoConOtroSonidoNoEsSeguro() {
        assertEquals(Category.SIMILAR, judge(video(100) { 3 }, video(100, sound = 7) { 3 }).category)
    }

    @Test fun pideMuyPocosCuadros() {
        requested = 0
        judge(video(1257) { shot(it) }, video(1257, patch = true) { shot(it) })
        assertEquals(26, requested)
    }

    @Test fun sonidoIdenticoToleraAlgunCuadroDistinto() {
        val base = video(276) { shot(it) }
        // Dos de los trece instantes muestran otra cosa.
        val short = video(167) { shot(it) }
        val other = object : VideoSource by short {
            override fun frame(ms: Long) = if (ms / 1000 in 30L..50L) cell(7000) else cell(shot((ms / 1000).toInt()))
        }
        assertEquals(Category.FRAGMENT, judge(other, base).category)
    }
}

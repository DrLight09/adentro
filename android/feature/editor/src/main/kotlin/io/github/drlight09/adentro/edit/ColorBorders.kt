@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package io.github.drlight09.adentro.edit

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import kotlin.math.roundToInt

/**
 * Lleva el video entero a un cuadro de [width] × [height] y pinta de [color] lo que sobra. Con [innerWidth]
 * se coloca centrado a ese tamaño en lugar de agrandarlo hasta tocar los lados.
 */
internal data class ColorBorders(val width: Int, val height: Int, val color: Int, val innerWidth: Int = 0, val innerHeight: Int = 0) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): BaseGlShaderProgram = Program(this, useHdr)

    private class Program(private val to: ColorBorders, useHdr: Boolean) : BaseGlShaderProgram(useHdr, 1) {
        private val program = GlProgram(VERTEX, FRAGMENT).apply {
            setBufferAttribute("aPosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
        }
        private var inner = Size(to.width, to.height)

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            val scale = minOf(to.width.toFloat() / inputWidth, to.height.toFloat() / inputHeight)
            inner = if (to.innerWidth > 0) Size(to.innerWidth, to.innerHeight)
            else Size((inputWidth * scale).roundToInt(), (inputHeight * scale).roundToInt())
            return Size(to.width, to.height)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            fun part(shift: Int) = (to.color shr shift and 255) / 255f
            GLES20.glClearColor(part(16), part(8), part(0), 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            GLES20.glClearColor(0f, 0f, 0f, 0f)
            GLES20.glViewport((to.width - inner.width) / 2, (to.height - inner.height) / 2, inner.width, inner.height)
            program.use()
            program.setSamplerTexIdUniform("uTexture", inputTexId, 0)
            program.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        override fun release() {
            super.release()
            program.delete()
        }
    }

    private companion object {
        const val VERTEX = "attribute vec4 aPosition; varying vec2 vAt; void main() { gl_Position = aPosition; vAt = aPosition.xy * 0.5 + 0.5; }"
        const val FRAGMENT = "precision highp float; uniform sampler2D uTexture; varying vec2 vAt; void main() { gl_FragColor = texture2D(uTexture, vAt); }"
    }
}

package io.github.drlight09.adentro.edit

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.Size
import androidx.media3.transformer.CompositionPlayer
import io.github.drlight09.adentro.editor.fit

private const val LONGEST = 1920

/**
 * Ocupa el hueco que le den y coloca dentro el video con su proporción.
 *
 * La superficie donde dibuja el reproductor mide siempre lo mismo para un mismo resultado: solo depende de
 * [width] x [height], nunca de la interfaz. Al abrir paneles o girar, la vista únicamente se escala, así que
 * el motor no tiene que reajustarse (eso era lo que dejaba franjas negras). [overlay] queda justo encima
 * del video, del mismo tamaño.
 */
@Composable
internal fun PreviewSurface(
    player: CompositionPlayer, width: Int, height: Int, onAttached: () -> Unit,
    /** Deja aquí la vista del video, para poder copiar el cuadro que muestra. */
    view: Array<TextureView?>,
    modifier: Modifier = Modifier, overlay: @Composable BoxScope.() -> Unit = {},
) {
    val attached by rememberUpdatedState(onAttached)
    // La superficie que tiene el reproductor ahora: solo esa se le puede retirar.
    val current = remember(player) { arrayOfNulls<Surface>(1) }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        if (width <= 0 || height <= 0) return@BoxWithConstraints
        val scale = minOf(1f, LONGEST.toFloat() / maxOf(width, height))
        val bufferWidth = maxOf(2, (width * scale).toInt())
        val bufferHeight = maxOf(2, (height * scale).toInt())
        val box = fit(constraints.maxWidth, constraints.maxHeight, width.toFloat() / height)
        val shown = with(LocalDensity.current) { Modifier.size(box.width.toDp(), box.height.toDp()) }
        Box(shown) {
            key(player, bufferWidth, bufferHeight) {
                AndroidView(
                    factory = { context ->
                        TextureView(context).apply {
                            view[0] = this
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                private var surface: Surface? = null

                                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
                                    texture.setDefaultBufferSize(bufferWidth, bufferHeight)
                                    val created = Surface(texture)
                                    surface = created
                                    current[0] = created
                                    player.setVideoSurface(created, Size(bufferWidth, bufferHeight))
                                    attached()
                                }

                                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) {
                                    texture.setDefaultBufferSize(bufferWidth, bufferHeight)
                                }

                                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                    surface?.let {
                                        if (current[0] === it) {
                                            player.clearVideoSurface(it)
                                            current[0] = null
                                        }
                                        it.release()
                                    }
                                    surface = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                            }
                        }
                    },
                    // Se mide al tamaño fijo y se escala al hueco al dibujar.
                    modifier = Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(Constraints.fixed(bufferWidth, bufferHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeWithLayer(0, 0) {
                                scaleX = constraints.maxWidth.toFloat() / bufferWidth
                                scaleY = constraints.maxHeight.toFloat() / bufferHeight
                                transformOrigin = TransformOrigin(0f, 0f)
                            }
                        }
                    },
                )
            }
            Box(Modifier.fillMaxSize(), content = overlay)
        }
    }
}

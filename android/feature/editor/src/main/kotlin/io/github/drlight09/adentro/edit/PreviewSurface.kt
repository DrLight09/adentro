package io.github.drlight09.adentro.edit

import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.Size
import androidx.media3.transformer.CompositionPlayer
import io.github.drlight09.adentro.editor.fit

/**
 * Ocupa el hueco que le den y coloca dentro el video con su proporción. Usa TextureView: se dibuja junto
 * con el resto de la interfaz y cambia de tamaño a la vez que ella. La vista tiene siempre la proporción
 * del resultado, así que un cuadro anterior al cambio solo se escala, sin franjas ni deformación.
 */
@Composable
internal fun PreviewSurface(player: CompositionPlayer, ratio: Float, onResized: () -> Unit, modifier: Modifier = Modifier) {
    val resized by rememberUpdatedState(onResized)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val box = fit(constraints.maxWidth, constraints.maxHeight, ratio)
        val size = with(LocalDensity.current) { Modifier.size(box.width.toDp(), box.height.toDp()) }
        key(player) {
            AndroidView(
                factory = { context ->
                    TextureView(context).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            private var surface: Surface? = null

                            private fun attach(width: Int, height: Int) {
                                val target = surface ?: return
                                if (width <= 0 || height <= 0) return
                                player.setVideoSurface(target, Size(width, height))
                                resized()
                            }

                            override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                                surface = Surface(texture)
                                attach(width, height)
                            }

                            override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) =
                                attach(width, height)

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                surface?.let {
                                    player.clearVideoSurface(it)
                                    it.release()
                                }
                                surface = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                        }
                    }
                },
                modifier = size,
            )
        }
    }
}

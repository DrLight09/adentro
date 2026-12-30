package io.github.drlight09.adentro.edit

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.flow.conflate

/**
 * El cuadro exacto del original, girado y volteado como su bloque. Lee de uno en uno y siempre hacia el
 * último pedido: al arrastrar sin parar la imagen sigue avanzando.
 */
@Composable
internal fun ExactFrame(frames: Frames, uri: Uri, ms: Long, rotation: Int, mirror: Boolean) {
    val context = LocalContext.current
    val target by rememberUpdatedState(ms)
    var picture by remember(uri, rotation, mirror) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, rotation, mirror) {
        snapshotFlow { target }.conflate().collect { at ->
            frames.exact(context, uri, at)?.let { picture = it.oriented(rotation, mirror) }
        }
    }
    Surface(Modifier.fillMaxSize()) {
        picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

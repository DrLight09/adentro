package io.github.drlight09.adentro.viewer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.ImageView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import io.github.drlight09.adentro.media.Media
import io.github.drlight09.adentro.media.trashRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fotos y videos de la galería a pantalla completa; se pasa de uno a otro deslizando. */
@Composable
fun ViewerScreen(items: List<Media>, startId: Long, onClose: () -> Unit, onEdit: (Media) -> Unit) {
    val context = LocalContext.current
    var currentId by rememberSaveable { mutableStateOf(startId) }
    var bars by rememberSaveable { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    val pager = rememberPagerState(initialPage = items.indexOfFirst { it.id == currentId }.coerceAtLeast(0)) { items.size }
    val current = items.getOrNull(pager.currentPage)
    LaunchedEffect(current?.id) {
        current?.let { currentId = it.id }
        bars = true
        zoomed = false
    }
    BackHandler(onBack = onClose)

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        // La galería se actualiza sola; si no queda nada se vuelve a ella.
        if (it.resultCode == Activity.RESULT_OK && items.size <= 1) onClose()
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pointerInput(Unit) { detectTapGestures { } }) {
        HorizontalPager(state = pager, userScrollEnabled = !zoomed, key = { items[it].id }) { page ->
            val media = items[page]
            when {
                !media.isVideo -> Photo(media, onZoom = { zoomed = it }, onTap = { bars = !bars })
                page == pager.currentPage -> VideoPlayer(media.uri, Modifier.fillMaxSize().safeDrawingPadding(), onControls = { bars = it }, onZoom = { zoomed = it })
                else -> Cover(media)
            }
        }
        if (current != null && bars) Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color(0x99000000)).safeDrawingPadding(),
        ) {
            Action("Volver", onClose)
            Box(Modifier.weight(1f))
            if (current.isVideo) Action("Editar") { onEdit(current) }
            Action("Compartir") { share(context, current) }
            Action("Datos") { info = true }
            Action("Papelera") {
                trash.launch(IntentSenderRequest.Builder(trashRequest(context.contentResolver, listOf(current.uri), true)).build())
            }
        }
    }

    if (info && current != null) AlertDialog(
        onDismissRequest = { info = false },
        title = { Text(current.name) },
        text = {
            Column {
                Text("Álbum: ${current.albumName}")
                Text("Fecha: ${DateFormat.getMediumDateFormat(context).format(current.dateMillis)}")
                Text("Tamaño: ${Formatter.formatFileSize(context, current.size)}")
                if (current.pixels > 0) Text("Resolución: ${current.pixels / 10_000 / 100.0} MP")
                if (current.isVideo) Text("Duración: ${current.durationMs / 1000} s")
                Text("Tipo: ${current.mimeType}")
            }
        },
        confirmButton = { TextButton(onClick = { info = false }) { Text("Cerrar") } },
    )
}

/** Miniatura del video vecino, para que al deslizar se vea cuál viene. */
@Composable
private fun Cover(media: Media) {
    val context = LocalContext.current
    val image by produceState<Bitmap?>(null, media.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(media.uri, Size(720, 720), null) }.getOrNull()
        }
    }
    image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, color = Color.White) }
}

private fun share(context: Context, media: Media) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(media.mimeType)
        .putExtra(Intent.EXTRA_STREAM, media.uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Compartir"))
}

/** Pellizco y doble toque para acercar; con la foto sin acercar, deslizar pasa a la siguiente. */
@Composable
private fun Photo(media: Media, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun zoomTo(next: Float, move: Offset) {
        scale = next.coerceIn(1f, 8f)
        // La foto no se puede arrastrar más allá de sus bordes.
        val x = size.width * (scale - 1) / 2
        val y = size.height * (scale - 1) / 2
        val moved = pan + move
        pan = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
        onZoom(scale > 1f)
    }
    val transform = rememberTransformableState { zoom, move, _ -> zoomTo(scale * zoom, move) }
    val drawable by produceState<Drawable?>(null, media.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.contentResolver, media.uri)) { decoder, info, _ ->
                    val long = maxOf(info.size.width, info.size.height)
                    if (long > 4096) decoder.setTargetSize(info.size.width * 4096 / long, info.size.height * 4096 / long)
                }
            }.getOrNull()
        }
    }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
            .transformable(transform, canPan = { scale > 1f })
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onTap() }, onDoubleTap = { at ->
                    // Acerca el punto tocado, no el centro.
                    if (scale > 1f) zoomTo(1f, Offset.Zero)
                    else zoomTo(3f, (at - Offset(size.width / 2f, size.height / 2f)) * -2f)
                })
            },
    ) {
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            update = { view ->
                if (view.drawable !== drawable) {
                    view.setImageDrawable(drawable)
                    (drawable as? Animatable)?.start()
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = pan.x
                translationY = pan.y
            },
        )
    }
}

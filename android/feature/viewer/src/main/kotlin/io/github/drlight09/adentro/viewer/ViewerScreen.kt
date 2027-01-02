package io.github.drlight09.adentro.viewer

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.media.MemoryCache
import io.github.drlight09.adentro.media.Thumbnails
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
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
    // Sobre fondo negro, los iconos de la barra de estado van claros.
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (context as? Activity)?.window
        val bar = window?.let { WindowCompat.getInsetsController(it, view) }
        val before = bar?.isAppearanceLightStatusBars
        bar?.isAppearanceLightStatusBars = false
        onDispose { if (before != null) bar?.isAppearanceLightStatusBars = before }
    }

    val trash = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        // La galería se actualiza sola; si no queda nada se vuelve a ella.
        if (it.resultCode == Activity.RESULT_OK && items.size <= 1) onClose()
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) { detectTapGestures { } }) {
        HorizontalPager(state = pager, beyondViewportPageCount = 1, userScrollEnabled = !zoomed, key = { items[it].id }) { page ->
            val media = items[page]
            when {
                !media.isVideo -> Photo(media, onZoom = { zoomed = it }, onTap = { bars = !bars })
                page == pager.settledPage -> VideoPlayer(media.uri, Modifier.fillMaxSize(), show = bars, onControls = { bars = it }, onZoom = { zoomed = it }, poster = { Cover(media) })
                else -> Cover(media)
            }
        }
        AnimatedVisibility(current != null && bars, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .safeDrawingPadding().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action(AppIcons.Back, "Volver", onClose)
                current?.let {
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text(DateFormat.getMediumDateFormat(context).format(it.dateMillis), color = Color.White)
                        Text(it.albumName, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        AnimatedVisibility(current != null && bars, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                    .safeDrawingPadding().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                current?.let { media ->
                    Action(AppIcons.Share, "Compartir") { share(context, media) }
                    if (media.isVideo) Action(AppIcons.Edit, "Editar") { onEdit(media) }
                    Action(AppIcons.Info, "Datos") { info = true }
                    Action(AppIcons.Trash, "Papelera") {
                        trash.launch(IntentSenderRequest.Builder(trashRequest(context.contentResolver, listOf(media.uri), true)).build())
                    }
                }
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

/** La misma medida que usa la cuadrícula, para aprovechar su caché. */
private const val GRID_PX = 384

/** Miniatura del video vecino, para que al deslizar se vea cuál viene. */
@Composable
private fun Cover(media: Media) {
    val context = LocalContext.current
    // Si la cuadrícula ya la cargó, está en el primer cuadro: sin parpadeo de fondo vacío.
    val image by produceState(Thumbnails.cached(media, GRID_PX), media.id, media.modifiedSeconds) {
        value = Thumbnails.load(context.contentResolver, media, GRID_PX)
    }
    image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}

@Composable
private fun Action(symbol: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(symbol, null, tint = Color.White)
        Text(label, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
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
    val key = "foto:${media.id}:${media.modifiedSeconds}"
    val saved = MemoryCache.get<Bitmap>(key)?.let { Result.success<Drawable>(BitmapDrawable(context.resources, it)) }
    val loaded by produceState(saved, key) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.contentResolver, media.uri)) { decoder, info, _ ->
                    val long = maxOf(info.size.width, info.size.height)
                    if (long > 3072) decoder.setTargetSize(info.size.width * 3072 / long, info.size.height * 3072 / long)
                }
            }
        }
    }
    val drawable = loaded?.getOrNull()
    LaunchedEffect(drawable) {
        (drawable as? BitmapDrawable)?.let { MemoryCache.put(key, it.bitmap) }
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
        val moved = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale
            scaleY = scale
            translationX = pan.x
            translationY = pan.y
        }
        val picture = drawable
        when {
            picture is BitmapDrawable -> Image(picture.bitmap.asImageBitmap(), media.name, moved, contentScale = ContentScale.Fit)
            // GIF y WebP animados.
            picture != null -> AndroidView(
                factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
                update = { view ->
                    if (view.drawable !== picture) {
                        view.setImageDrawable(picture)
                        (picture as? Animatable)?.start()
                    }
                },
                modifier = moved,
            )
            // Mientras carga (o si falla) queda la miniatura.
            else -> Cover(media)
        }
        if (loaded?.isFailure == true) Text("No se pudo abrir esta foto", Modifier.align(Alignment.Center), color = Color.White)
    }
}

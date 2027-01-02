package io.github.drlight09.adentro.gallery

import androidx.compose.material3.Icon
import io.github.drlight09.adentro.ui.AppIcons
import io.github.drlight09.adentro.ui.FastScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.drlight09.adentro.media.Media
import io.github.drlight09.adentro.media.Thumbnails
import io.github.drlight09.adentro.media.groupByMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val THUMBNAIL_PX = 384

@Composable
internal fun MediaGrid(
    items: List<Media>,
    state: LazyGridState,
    selected: Set<Long>,
    onOpen: (Media) -> Unit,
    onSelect: (Media) -> Unit,
    byMonth: Boolean = true,
) {
    // Sin meses todo va en un solo grupo y se respeta el orden recibido.
    val months = remember(items, byMonth) { groupByMonth(items, ZoneId.systemDefault()) { if (byMonth) it.dateMillis else 0L } }
    val format = remember { DateTimeFormatter.ofPattern("LLLL 'de' yyyy", Locale.forLanguageTag("es-CO")) }
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp),
        columns = GridCells.Adaptive(108.dp),
        state = state,
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        months.forEach { (month, list) ->
            if (byMonth) item(key = month.toString(), span = { GridItemSpan(maxLineSpan) }, contentType = "month") {
                Text(
                    month.format(format).replaceFirstChar { it.uppercase() },
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            items(list, key = { it.id }, contentType = { "media" }) { media ->
                Box(
                    Modifier.aspectRatio(1f).combinedClickable(
                        onClick = { if (selected.isEmpty()) onOpen(media) else onSelect(media) },
                        onLongClick = { onSelect(media) },
                    ),
                ) {
                    Thumbnail(media, Modifier.fillMaxSize())
                    if (media.id in selected) Box(Modifier.fillMaxSize().background(Color(0x80000000))) {
                        Icon(AppIcons.Check, "Seleccionado", Modifier.align(Alignment.Center), tint = Color.White)
                    }
                    if (media.isVideo) Text(
                        duration(media.durationMs),
                        Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color(0x99000000)).padding(horizontal = 4.dp),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
    FastScroll(state, Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
internal fun Thumbnail(media: Media, modifier: Modifier) {
    val resolver = LocalContext.current.contentResolver
    val bitmap by produceState(Thumbnails.cached(media, THUMBNAIL_PX), media.id, media.modifiedSeconds) {
        value = Thumbnails.load(resolver, media, THUMBNAIL_PX)
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
        bitmap?.let {
            Image(remember(it) { it.asImageBitmap() }, media.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

internal fun Modifier.thumbnailSize() = size(56.dp)

internal fun Modifier.clickableRow(onClick: () -> Unit) = clickable(onClick = onClick)

private fun duration(ms: Long): String {
    val total = ms / 1000
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

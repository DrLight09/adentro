package io.github.drlight09.adentro.edit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.MediaStore
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Un archivo de salida. [bitrate] o [audioBitrate] en 0: no se pide codificador y Media3 copia esa pista. */
class ExportJob(val composition: Composition, val bitrate: Int, val suffix: String = "", val width: Int = 0, val height: Int = 0, val copy: android.net.Uri? = null, val bytes: Long = 0, val audioBitrate: Int = 0,
    val videoMime: String = MimeTypes.VIDEO_H264, val hdr: Boolean = false,
    /** Recorte que copia la imagen y solo recodifica hasta el primer cuadro clave. */
    val trim: Boolean = false, val fromStart: Boolean = false,
    /** Se usa si [trim] o la unión sin recodificar no resultan. */
    val fallback: ExportJob? = null)

data class ExportState(val running: Boolean = false, val percent: Int = 0, val message: String = "")

/** Exporta fuera de la pantalla. Transformer se usa siempre desde el hilo principal. */
object Exporter {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutable = MutableStateFlow(ExportState())
    val state = mutable.asStateFlow()

    private var queue = emptyList<ExportJob>()
    private val saved = mutableListOf<String>()
    private var index = 0
    /** Tamaño real de cada archivo, con aviso si el codificador lo cambió. */
    private val sizes = mutableListOf<String>()
    private var stamp = ""
    private var started = 0L
    private var transformer: Transformer? = null
    private var progress: Job? = null
    private var partial: File? = null

    fun start(context: Context, jobs: List<ExportJob>) {
        if (mutable.value.running || jobs.isEmpty()) return
        // El temporal y el archivo final conviven un momento; además quedan los ya guardados.
        val needed = jobs.sumOf { it.bytes } + jobs.maxOf { it.bytes } + 100_000_000L
        if (context.cacheDir.usableSpace < needed) {
            mutable.value = ExportState(message = "No hay espacio: libera unos ${needed / 1_000_000} MB y vuelve a intentar.")
            return
        }
        queue = jobs
        index = 0
        saved.clear()
        sizes.clear()
        started = 0L
        mutable.value = ExportState(running = true, message = "Exportando")
        context.startForegroundService(Intent(context, ExportService::class.java))
    }

    internal fun run(context: Context) {
        if (started != 0L || !mutable.value.running) return // ya en marcha, o cancelada antes de empezar
        started = System.currentTimeMillis()
        stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
        next(context)
    }

    private fun next(context: Context) {
        val job = queue.getOrNull(index) ?: return
        val temporary = File(context.cacheDir, "exportando.mp4").apply { delete() }
        partial = temporary
        job.copy?.let { original ->
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(original)!!.use { input -> temporary.outputStream().use { input.copyTo(it) } }
                        publish(context, temporary, job.suffix)
                    }
                }
                if (!mutable.value.running) return@launch
                result.fold(
                    { name ->
                        sizes += "copia exacta del original"
                        advance(context, name)
                    },
                    { finish(context, "No se pudo guardar: ${it.message}" + done()) },
                )
            }
            return
        }
        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                progress?.cancel()
                val copied = exportResult.videoConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSMUXED
                // Un recorte solo vale si la optimización se aplicó (desde el inicio basta con haber copiado):
                // de otro modo podría empezar antes de lo elegido o salir con menos calidad.
                val trimmed = exportResult.optimizationResult == ExportResult.OPTIMIZATION_SUCCEEDED || job.fromStart && copied
                if (job.fallback != null && if (job.trim) !trimmed else !copied) return retry(context, job.fallback)
                if (job.trim && !copied) sizes += "recorte sin recodificar, salvo el primer tramo"
                if (job.hdr) sizes += if (androidx.media3.common.ColorInfo.isTransferHdr(exportResult.colorInfo)) "HDR conservado"
                    else "este teléfono convirtió el HDR a SDR"
                if (exportResult.videoConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSMUXED) sizes += "imagen sin recodificar"
                if (exportResult.audioConversionProcess == ExportResult.CONVERSION_PROCESS_TRANSMUXED) sizes += "sonido sin recodificar"
                val w = exportResult.width
                val h = exportResult.height
                if (w > 0 && h > 0) {
                    // El codificador puede guardar un video vertical como horizontal girado: se comparan los lados.
                    val changed = job.width > 0 && (minOf(w, h) != minOf(job.width, job.height) || maxOf(w, h) != maxOf(job.width, job.height))
                    sizes += "$w×$h" + if (changed) " (ojo: pediste ${job.width}×${job.height} y el celular no pudo)" else ""
                }
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching { publish(context, temporary, job.suffix) } }
                    if (!mutable.value.running) return@launch // se canceló mientras se guardaba
                    result.fold(
                        { advance(context, it) },
                        { finish(context, "No se pudo guardar: ${it.message}" + done()) },
                    )
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                progress?.cancel()
                temporary.delete()
                job.fallback?.let { return retry(context, it) }
                finish(context, "Falló la exportación: ${exportException.errorCodeName}" + done())
            }
        }
        try {
            val encoders = DefaultEncoderFactory.Builder(context)
            // Pedir un bitrate obliga a recodificar: solo se pide para las pistas que cambian.
            if (job.bitrate > 0) encoders.setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(job.bitrate).build())
            // Sin pedirlo, Media3 codifica el audio a 128 kbps aunque el original traiga más.
            if (job.audioBitrate > 0) encoders.setRequestedAudioEncoderSettings(
                androidx.media3.transformer.AudioEncoderSettings.Builder().setBitrate(job.audioBitrate).build())
            val builder = Transformer.Builder(context)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setUsePlatformDiagnostics(false)
                .setEncoderFactory(encoders.build())
                .addListener(listener)
            // Al copiar la imagen se conserva su códec (puede ser HEVC).
            if (job.bitrate > 0) builder.setVideoMimeType(job.videoMime)
            if (job.trim) builder.experimentalSetTrimOptimizationEnabled(true)
            val active = builder.build()
            transformer = active
            active.start(job.composition, temporary.absolutePath)
            progress = scope.launch {
                val holder = ProgressHolder()
                while (true) {
                    if (active.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        mutable.update { it.copy(percent = (index * 100 + holder.progress) / queue.size) }
                    }
                    delay(500)
                }
            }
        } catch (e: Exception) {
            job.fallback?.let { return retry(context, it) }
            finish(context, "Falló la exportación: ${e.message}")
        }
    }

    /** Repite el archivo actual recodificando. Se lanza aparte para no reiniciar Transformer desde su aviso. */
    private fun retry(context: Context, job: ExportJob) {
        queue = queue.toMutableList().also { it[index] = job }
        transformer = null
        scope.launch { if (mutable.value.running) next(context) }
    }

    private fun advance(context: Context, name: String) {
        saved += name
        if (++index < queue.size) next(context)
        else {
            val seconds = (System.currentTimeMillis() - started) / 1000
            finish(context, "Guardado en Películas/Adentro: ${saved.joinToString()} ($seconds s) · ${sizes.distinct().joinToString()}")
        }
    }

    fun cancel() {
        progress?.cancel()
        transformer?.cancel()
        transformer = null
        partial?.delete()
        mutable.value = ExportState(message = "Exportación cancelada" + done())
    }

    private fun done() = if (saved.isEmpty()) "" else " · Ya quedaron guardados ${saved.size}"

    private fun finish(context: Context, message: String) {
        transformer = null
        mutable.value = ExportState(percent = 100, message = message)
        notifyFinished(context, message)
    }

    private fun publish(context: Context, file: File, suffix: String): String {
        val name = "Adentro_$stamp$suffix.mp4"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Adentro")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val target = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: error("Android no permitió crear el archivo")
        try {
            resolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(target, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            throw e
        } finally {
            file.delete()
        }
        return name
    }
}

private const val RUNNING_CHANNEL = "exportando"
private const val DONE_CHANNEL = "exportado"
private const val CANCEL = "cancelar"

private fun openApp(context: Context): PendingIntent? =
    context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.let { PendingIntent.getActivity(context, 3, it, PendingIntent.FLAG_IMMUTABLE) }

private fun notifyFinished(context: Context, message: String) {
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(DONE_CHANNEL, "Exportación terminada", NotificationManager.IMPORTANCE_DEFAULT))
    manager.notify(
        4,
        Notification.Builder(context, DONE_CHANNEL)
            .setSmallIcon(R.drawable.ic_export)
            .setContentTitle("Editor")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build(),
    )
}

class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(RUNNING_CHANNEL, "Exportando", NotificationManager.IMPORTANCE_LOW))
        val type = if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        startForeground(3, notification(Exporter.state.value), type)
        if (intent?.action == CANCEL) Exporter.cancel() else Exporter.run(applicationContext)
        watcher?.cancel()
        watcher = scope.launch {
            while (Exporter.state.value.running) {
                manager.notify(3, notification(Exporter.state.value))
                delay(1000)
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Exporter.cancel()
        stopSelf()
    }

    private fun notification(state: ExportState): Notification {
        val cancel = PendingIntent.getService(
            this, 5, Intent(this, ExportService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, RUNNING_CHANNEL)
            .setSmallIcon(R.drawable.ic_export)
            .setContentTitle("Exportando video")
            .setProgress(100, state.percent, false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openApp(this))
            .addAction(Notification.Action.Builder(null, "Cancelar", cancel).build())
            .build()
    }
}

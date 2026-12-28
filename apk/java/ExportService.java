package io.github.drlight09.adentro;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.DocumentsContract;
import androidx.core.app.NotificationCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.SonicAudioProcessor;
import androidx.media3.common.Effect;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.effect.SpeedChangeEffect;
import androidx.media3.transformer.*;
import java.io.*;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/* Exporta fuera de la página: sigue aunque Android frene o cierre la pantalla. La página solo consulta el estado. */
public class ExportService extends Service {
    public static volatile String state = "idle", where = "", error = "", output = "";
    public static volatile int progress, width, height;
    private static final int ID = 2, DONE = 3;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Transformer transformer;
    private JSONObject job;
    /* un video por bloque: cola de trabajos que se hacen uno tras otro, sin depender de la página */
    private JSONArray parts;
    private int part;
    private final List<String> saved = new ArrayList<>();

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(); return START_NOT_STICKY; }
        if ("cancel".equals(intent.getAction())) {
            if (transformer != null) transformer.cancel();
            finish("idle");
            return START_NOT_STICKY;
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel("export", "Exportación", NotificationManager.IMPORTANCE_LOW));
        Notification first = note("Exportando tu video", "0 %", 0);
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(ID, first);
        try {
            JSONObject all = new JSONObject(intent.getStringExtra("job"));
            parts = all.optJSONArray("parts");
            if (parts == null) parts = new JSONArray().put(all);
            else for (int i = 0; i < parts.length(); i++)
                parts.getJSONObject(i).put("tree", all.optString("tree")).put("folder", all.optString("folder"));
            part = 0;
            saved.clear();
            start(parts.getJSONObject(0));
        }
        catch (Exception e) { fail(e); }
        return START_NOT_STICKY;
    }

    private void start(JSONObject j) throws Exception {
        job = j;
        output = new File(getCacheDir(), "export/salida.mp4").getPath();
        /* sin esta carpeta el muxer no puede crear el archivo («Muxer error»): con el selector nativo nadie copia nada a ella */
        new File(output).getParentFile().mkdirs();
        new File(output).delete();
        JSONArray clips = j.getJSONArray("clips");
        List<EditedMediaItem> items = new ArrayList<>();
        for (int i = 0; i < clips.length(); i++) {
            JSONObject c = clips.getJSONObject(i);
            float speed = (float) c.optDouble("speed", 1);
            boolean whole = j.optBoolean("whole");   // comprimir o convertir: el archivo entero, sin tocar el audio
            MediaItem.Builder item = new MediaItem.Builder().setUri(c.getString("uri"));
            if (!whole) item.setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(Math.round(c.getDouble("in") * 1000))
                .setEndPositionMs(Math.round(c.getDouble("out") * 1000)).build());
            MediaItem media = item.build();
            List<AudioProcessor> audio = new ArrayList<>();
            SonicAudioProcessor sonic = new SonicAudioProcessor();
            sonic.setOutputSampleRateHz(48000);
            sonic.setSpeed(speed);
            if (!whole) audio.add(sonic);
            List<Effect> video = new ArrayList<>();
            int turn = c.optInt("turn", 0);
            if (turn != 0) video.add(new ScaleAndRotateTransformation.Builder().setRotationDegrees(-90f * turn).build());
            if (c.optBoolean("flip")) video.add(new ScaleAndRotateTransformation.Builder().setScale(-1f, 1f).build());
            JSONObject crop = c.optJSONObject("crop");   // fracciones del cuadro ya girado; Media3 usa -1..1 con Y hacia arriba
            if (crop != null) {
                float x = (float) crop.getDouble("x"), y = (float) crop.getDouble("y");
                float w = (float) crop.getDouble("w"), h = (float) crop.getDouble("h");
                video.add(new androidx.media3.effect.Crop(2 * x - 1, Math.min(1f, 2 * (x + w) - 1), Math.max(-1f, 1 - 2 * (y + h)), 1 - 2 * y));
            }
            if (speed != 1f) video.add(new SpeedChangeEffect(speed));
            if (j.optInt("width") > 0) video.add(Presentation.createForWidthAndHeight(j.getInt("width"), j.getInt("height"),
                j.optBoolean("fill") ? Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP : Presentation.LAYOUT_SCALE_TO_FIT));
            items.add(new EditedMediaItem.Builder(media).setRemoveAudio(c.optBoolean("mute"))
                .setEffects(new Effects(audio, video)).build());
        }
        Composition composition = new Composition.Builder(new EditedMediaItemSequence.Builder(items).build())
            .experimentalSetForceAudioTrack(!j.optBoolean("whole")).build();
        Transformer.Builder builder = new Transformer.Builder(this).setUsePlatformDiagnostics(false);   // sin métricas al sistema
        if (j.optInt("videoBitrate") > 0) builder.setEncoderFactory(new DefaultEncoderFactory.Builder(this)
            .setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(j.getInt("videoBitrate")).build()).build());
        transformer = builder.setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(new Transformer.Listener() {
                @Override public void onCompleted(Composition c, ExportResult r) {
                    width = r.width; height = r.height;
                    new Thread(() -> publish()).start();
                }
                @Override public void onError(Composition c, ExportResult r, ExportException e) { fail(e); }
            }).build();
        transformer.start(composition, output);
        main.removeCallbacksAndMessages(null);
        tick();
    }

    private void tick() {
        main.postDelayed(() -> {
            if (!"running".equals(state)) return;
            ProgressHolder holder = new ProgressHolder();
            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                progress = (part * 100 + holder.progress) / parts.length();
                getSystemService(NotificationManager.class).notify(ID, note("Exportando tu video", progress + " %", progress));
            }
            tick();
        }, 700);
    }

    /* copia el resultado a la carpeta elegida o a Documentos/Adentro */
    private void publish() {
        try {
            String name = job.getString("name"), tree = job.optString("tree");
            OutputStream out;
            String place;
            if (!tree.isEmpty()) {
                Uri root = Uri.parse(tree);
                Uri dir = DocumentsContract.buildDocumentUriUsingTree(root, DocumentsContract.getTreeDocumentId(root));
                out = getContentResolver().openOutputStream(DocumentsContract.createDocument(getContentResolver(), dir, "video/mp4", name));
                place = job.optString("folder") + "/" + name;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Adentro");
                dir.mkdirs();
                String stem = name.replaceFirst("\\.mp4$", "");
                File file = new File(dir, name);
                for (int n = 2; file.exists(); n++) file = new File(dir, stem + " (" + n + ").mp4");
                out = new FileOutputStream(file);
                place = "Documentos/Adentro/" + file.getName();
            }
            try (InputStream in = new FileInputStream(output); OutputStream target = out) {
                byte[] buffer = new byte[1 << 20];
                for (int n; (n = in.read(buffer)) > 0; ) target.write(buffer, 0, n);
            }
            main.post(() -> next(place));
        } catch (Exception e) { main.post(() -> fail(e)); }
    }

    private void next(String place) {
        if (!"running".equals(state)) return;   // cancelado mientras se guardaba
        saved.add(place);
        if (++part < parts.length()) {
            try { start(parts.getJSONObject(part)); }
            catch (Exception e) { fail(e); }
            return;
        }
        where = String.join("\n", saved);
        tell(saved.size() > 1 ? "Tus " + saved.size() + " videos están listos" : "Tu video está listo",
            saved.size() > 1 ? "Ya están guardados." : "Guardado en " + where);
        finish("done");
    }

    private void fail(Exception e) {
        android.util.Log.e("Adentro", "Exportación", e);
        Throwable root = e;
        while (root.getCause() != null) root = root.getCause();
        error = e.getMessage() + (root == e ? "" : " · " + root.getMessage());
        if (parts != null && parts.length() > 1)
            error = "Video " + (part + 1) + " de " + parts.length() + ": " + error + (saved.isEmpty() ? "" : " · Ya quedaron guardados " + saved.size() + ".");
        tell("No se pudo exportar", "Abre la app para ver qué pasó.");
        finish("error");
    }

    private void finish(String next) {
        state = next;
        stopForeground(true);
        stopSelf();
    }

    private void tell(String title, String text) {
        getSystemService(NotificationManager.class).notify(DONE, note(title, text, -1));
    }

    private Notification note(String title, String text, int percent) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
            getPackageManager().getLaunchIntentForPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, "export")
            .setSmallIcon(getResources().getIdentifier("ic_stat_adentro", "drawable", getPackageName()))
            .setContentTitle(title).setContentText(text).setContentIntent(open).setOnlyAlertOnce(true);
        if (percent >= 0) b.setOngoing(true).setProgress(100, percent, false);
        else b.setAutoCancel(true);
        return b.build();
    }
}

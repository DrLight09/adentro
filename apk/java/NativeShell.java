package io.github.drlight09.adentro;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

/* Pantalla principal, menú inferior, galería y visor nativos. Las herramientas siguen en la web. */
class NativeShell {
    interface Host {
        void web(String buttonId, Runnable ready);
        void js(String code);
        void canBack(boolean yes);
        void openInTools(Uri uri, String mime);
        void insetBottom(int px);
        void nativeShown(String tab);
    }
    private static final int BG = 0xFF110F14, CARD = 0xFF1C1922, INK = 0xFFF4F1EA, MUTED = 0xFFB9B4C4, ACCENT = 0xFFFF6B4A;
    private final Activity a;
    private final Host host;
    private final Gallery lib;
    private final LinearLayout root, bar;
    private final FrameLayout body;
    private final List<long[]> media = new ArrayList<>();   // {id, es video}
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private final LruCache<Long, Bitmap> cache = new LruCache<Long, Bitmap>(48 * 1024 * 1024) {
        protected int sizeOf(Long k, Bitmap b) { return b.getByteCount(); }
    };
    private String tab = "gallery", folder = null;
    private int kind = -1;                 // -1 todo, 0 fotos, 1 videos
    private boolean waitingPermission, dirty = true;
    private LinearLayout tools;
    private final java.util.LinkedHashSet<Long> picked = new java.util.LinkedHashSet<>();
    private final Map<Long, String> times = new HashMap<>();
    private final List<long[]> all = new ArrayList<>();
    private final Map<Long, String> folders = new HashMap<>();

    NativeShell(Activity activity, Host h) {
        a = activity; host = h;
        root = column();
        lib = new Gallery(a, new Gallery.Host() {
            public void open(java.util.List<long[]> items, int index) { media.clear(); media.addAll(items); view(index); }
            public void settings() { show("settings"); }
            public void duplicates() { show("web"); host.web("folder", () -> {}); }
            public void canBack(boolean yes) { host.canBack(yes); }
        });
        body = new FrameLayout(a);
        body.setBackgroundColor(BG);
        body.setClickable(true);
        bar = new LinearLayout(a);
        bar.setBackgroundColor(CARD);
        item("gallery", "Galería"); item("web", "Herramientas"); item("projects", "Proyectos");
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        root.setOnApplyWindowInsetsListener((v, i) -> {
            body.setPadding(0, i.getSystemWindowInsetTop(), 0, 0);
            bar.setPadding(0, 0, 0, i.getSystemWindowInsetBottom());
            return i;
        });
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> host.insetBottom(b - t));
        a.addContentView(root, new ViewGroup.LayoutParams(-1, -1));
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        return t;
    }
    private void item(String id, String label) {
        TextView t = text(label, 12, MUTED);
        t.setCompoundDrawablesWithIntrinsicBounds(null, new Icon(id, MUTED), null, null);
        t.setCompoundDrawablePadding(dp(4)); t.setPadding(0, dp(10), 0, dp(6));
        t.setTag(id); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(60));
        android.util.TypedValue touch = new android.util.TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, touch, true);
        t.setBackgroundResource(touch.resourceId);   // respuesta visible al tocar
        t.setOnClickListener(v -> { lib.reset(); show(id.equals("web") ? "tools" : id); });
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void mark(String id) {
        for (int i = 0; i < bar.getChildCount(); i++) {
            TextView t = (TextView) bar.getChildAt(i);
            boolean on = id.equals(t.getTag());
            t.setTextColor(on ? ACCENT : MUTED);
            t.setCompoundDrawablesWithIntrinsicBounds(null, new Icon((String) t.getTag(), on ? ACCENT : MUTED), null, null);
            t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    void show(String id) {
        tab = id;
        mark(id);
        if (id.equals("tools")) {
            mark("web");
            body.setVisibility(View.VISIBLE);
            tools();
        } else if (id.equals("settings")) {
            body.setVisibility(View.VISIBLE);
            settings(null);
            host.js("window.Visor.nativeSettings()");
        } else if (id.equals("projects")) {
            body.setVisibility(View.VISIBLE);
            projects(null);
            host.js("window.Visor.nativeProjects()");
        } else if (id.equals("gallery")) {
            // nunca GONE: sin el cuerpo la barra sube arriba del todo
            body.setVisibility(View.VISIBLE);
            body.removeAllViews();
            gallery();
        } else {
            // la pantalla anterior se queda hasta que la web esté lista: sin destello negro
            host.web(id.equals("web") ? "home" : id, () -> body.postDelayed(() -> {
                if (!tab.equals(id)) return;
                body.setVisibility(View.INVISIBLE);
                body.removeAllViews();
            }, 120));
        }
        host.nativeShown(id);
    }

    /* Proyectos: data == null mientras la web lee lo guardado */
    void projects(org.json.JSONObject data) {
        if (!tab.equals("projects")) return;
        body.setVisibility(View.VISIBLE);
        body.removeAllViews();
        LinearLayout list = column();
        list.setPadding(dp(16), dp(12), dp(16), dp(24));
        list.addView(text("Proyectos", 28, INK));
        org.json.JSONArray items = data == null ? null : data.optJSONArray("items");
        if (items == null) list.addView(text("Leyendo…", 14, MUTED));
        else if (data.has("error")) list.addView(text("No pude leer los proyectos: " + data.optString("error"), 14, ACCENT));
        else if (items.length() == 0) list.addView(text("Lo que edites o guardes aparecerá aquí.", 14, MUTED));
        for (int i = 0; items != null && i < items.length(); i++) row(list, items.optJSONObject(i));
        card(list, "Importar o guardar archivos", "Carpetas, archivos .adentro y la bandeja actual", () -> {
            host.web("projects", () -> { body.setVisibility(View.INVISIBLE); body.removeAllViews(); });
        });
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(list);
        body.addView(scroll);
    }

    private void row(LinearLayout list, org.json.JSONObject o) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, 0);
        android.widget.ImageView img = new android.widget.ImageView(a);
        img.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        img.setBackgroundColor(CARD);
        String thumb = o.optString("thumb");
        if (thumb.contains(",")) {
            byte[] b = android.util.Base64.decode(thumb.substring(thumb.indexOf(',') + 1), android.util.Base64.DEFAULT);
            img.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(b, 0, b.length));
        }
        r.addView(img, new LinearLayout.LayoutParams(dp(64), dp(80)));
        LinearLayout c = column();
        c.setPadding(dp(14), 0, dp(8), 0);
        c.addView(text(o.optString("name"), 17, INK));
        c.addView(text(o.optString("sub"), 13, MUTED));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        TextView more = text("⋮", 24, MUTED);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription("Opciones");
        r.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        r.setOnClickListener(v -> {
            boolean draft = o.optString("kind").equals("draft");
            act("open", o, "");
            body.setVisibility(View.INVISIBLE);
        });
        more.setOnClickListener(v -> options(o));
        list.addView(r);
    }

    private void options(org.json.JSONObject o) {
        String[] names = o.optString("kind").equals("draft")
            ? new String[] { "Renombrar", "Borrar", "Duplicar" } : new String[] { "Renombrar", "Borrar" };
        new android.app.AlertDialog.Builder(a).setTitle(o.optString("name")).setItems(names, (d, w) -> {
            if (w == 2) act("copy", o, "");
            else if (w == 1) new android.app.AlertDialog.Builder(a).setMessage("¿Borrar «" + o.optString("name") + "»? No se puede deshacer.")
                .setPositiveButton("Borrar", (x, y) -> act("delete", o, "")).setNegativeButton("Cancelar", null).show();
            else {
                android.widget.EditText in = new android.widget.EditText(a);
                in.setText(o.optString("name"));
                new android.app.AlertDialog.Builder(a).setTitle("Renombrar").setView(in)
                    .setPositiveButton("Guardar", (x, y) -> {
                        String v = in.getText().toString().trim();
                        if (!v.isEmpty()) act("rename", o, v);
                    }).setNegativeButton("Cancelar", null).show();
            }
        }).show();
    }

    private void act(String action, org.json.JSONObject o, String value) {
        String q = org.json.JSONObject.quote(value);
        host.js("window.Visor.nativeProjects('" + action + "'," + org.json.JSONObject.quote(o.optString("kind")) + ","
            + org.json.JSONObject.quote(o.optString("id")) + "," + q + ")");
    }

    /* Herramientas: primero qué archivo; después, solo lo que se puede hacer con él */
    private void tools() {
        body.removeAllViews();
        LinearLayout list = column();
        list.setPadding(dp(16), dp(12), dp(16), dp(24));
        list.addView(text("Herramientas", 28, INK));
        list.addView(text("¿Con qué quieres trabajar?", 14, MUTED));
        String[][] kinds = { { "Videos", "Editar, unir, comprimir, convertir", "video/*" },
            { "Fotos e imágenes", "Editar, convertir, comparar, datos", "image/*" },
            { "PDF", "Unir, organizar y más", "application/pdf" },
            { "Otros archivos", "Documentos, audio, SVG, Markdown", "*/*" } };
        for (String[] k : kinds) card(list, k[0], k[1], () -> {
            body.setVisibility(View.INVISIBLE);
            host.js("window.Visor.nativeTools('pick'," + org.json.JSONObject.quote(k[2]) + ")");
        });
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(list);
        body.addView(scroll);
    }

    /* sin acciones = se canceló: se vuelve a la pantalla en la que se estaba */
    void offer(org.json.JSONObject data) {
        org.json.JSONArray actions = data.optJSONArray("actions");
        if (actions == null) { show(tab); return; }
        String[] names = new String[actions.length()];
        for (int i = 0; i < names.length; i++) names[i] = actions.optJSONObject(i).optString("label");
        android.app.AlertDialog.Builder sheet = new android.app.AlertDialog.Builder(a).setTitle(data.optString("title"))
            .setOnCancelListener(d -> show(tab));
        if (names.length == 0) sheet.setMessage("No hay herramientas para este tipo de archivo.").setPositiveButton("Cerrar", (d, w) -> show(tab));
        else sheet.setItems(names, (d, w) -> {
            mark("web");
            body.setVisibility(View.INVISIBLE);
            host.js("window.Visor.nativeTools('run'," + org.json.JSONObject.quote(actions.optJSONObject(w).optString("id")) + ")");
        });
        sheet.show();
    }

    /* un editor ocupa toda la pantalla: sin barra de secciones hasta que se cierre */
    void immersive(boolean on) {
        root.setVisibility(on ? View.GONE : View.VISIBLE);
        host.insetBottom(on ? 0 : bar.getHeight());
    }

    /* Ajustes: data == null mientras la web lee los valores */
    void settings(org.json.JSONObject data) {
        if (!tab.equals("settings")) return;
        body.removeAllViews();
        LinearLayout list = column();
        list.setPadding(dp(16), dp(12), dp(16), dp(24));
        list.addView(text("Ajustes", 28, INK));
        org.json.JSONArray items = data == null ? null : data.optJSONArray("items");
        if (items == null) list.addView(text("Leyendo…", 14, MUTED));
        else if (!data.optString("error").isEmpty()) list.addView(text(data.optString("error"), 14, ACCENT));
        for (int i = 0; items != null && i < items.length(); i++) setting(list, items.optJSONObject(i));
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.addView(list);
        body.addView(scroll);
    }

    private void setting(LinearLayout list, org.json.JSONObject o) {
        String type = o.optString("type"), id = o.optString("id"), title = o.optString("title");
        if (type.equals("group")) {
            TextView t = text(title, 14, ACCENT);
            t.setPadding(0, dp(24), 0, dp(4));
            list.addView(t);
            return;
        }
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(12), 0, dp(12));
        r.setMinimumHeight(dp(56));
        LinearLayout c = column();
        c.addView(text(title, 17, INK));
        c.addView(text(o.optString("sub"), 13, MUTED));
        r.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
        if (type.equals("switch")) {
            android.widget.Switch s = new android.widget.Switch(a);
            s.setChecked(o.optBoolean("on"));
            s.setOnCheckedChangeListener((v, on) -> set(id, String.valueOf(on)));
            r.addView(s);
            r.setOnClickListener(v -> s.toggle());
        } else if (type.equals("choice")) {
            org.json.JSONArray options = o.optJSONArray("options");
            String[] names = new String[options.length()];
            for (int i = 0; i < names.length; i++) names[i] = options.optString(i);
            r.setOnClickListener(v -> new android.app.AlertDialog.Builder(a).setTitle(title)
                .setItems(names, (d, w) -> set(id, names[w])).show());
        } else if (id.equals("projects")) {
            r.setOnClickListener(v -> show("projects"));
        } else if (!id.isEmpty()) {
            String ask = o.optString("ask");
            r.setOnClickListener(v -> {
                if (ask.isEmpty()) set(id, "");
                else new android.app.AlertDialog.Builder(a).setTitle(title).setMessage(ask)
                    .setPositiveButton("Borrar", (d, w) -> set(id, "")).setNegativeButton("Cancelar", null).show();
            });
        }
        list.addView(r);
    }

    private void set(String id, String value) {
        host.js("window.Visor.nativeSettings(" + org.json.JSONObject.quote(id) + "," + org.json.JSONObject.quote(value) + ")");
    }

    void refresh() { if (tab.equals("gallery")) show("gallery"); }
    void resume() {
        if (waitingPermission) refresh();
        else if (tab.equals("gallery")) lib.reload();
    }
    void back() { if (!tab.equals("gallery") || !lib.back()) show("gallery"); }
    private boolean granted(String p) { return a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void card(LinearLayout list, String title, String sub, Runnable run) {
        LinearLayout c = column();
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(CARD); g.setCornerRadius(dp(18));
        c.setBackground(g);
        c.addView(text(title, 18, INK));
        c.addView(text(sub, 13, MUTED));
        c.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(14);
        list.addView(c, p);
    }

    private String[] permissions() {
        if (Build.VERSION.SDK_INT >= 34) return new String[] { "android.permission.READ_MEDIA_IMAGES",
            "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED" };
        return Build.VERSION.SDK_INT >= 33
            ? new String[] { "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO" }
            : new String[] { "android.permission.READ_EXTERNAL_STORAGE" };
    }
    private static Uri uri(long[] m) {
        return ContentUris.withAppendedId(m[1] == 1 ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, m[0]);
    }

    private TextView chip(LinearLayout row, String label, boolean on, Runnable run) {
        TextView t = text(label, 14, on ? BG : INK);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(on ? ACCENT : CARD); g.setCornerRadius(dp(20));
        t.setBackground(g);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(dp(6), dp(8), 0, dp(8));
        row.addView(t, p);
        return t;
    }

    private void thumb(ImageView img, long[] m) { lib.thumb(img, m); }

    private void gallery() {
        boolean full = granted(permissions()[0]) || (Build.VERSION.SDK_INT >= 33 && granted(permissions()[1]));
        boolean partial = !full && Build.VERSION.SDK_INT >= 34 && granted(permissions()[2]);
        waitingPermission = !full && !partial;
        SharedPreferences prefs = a.getSharedPreferences("galeria", 0);
        if (waitingPermission) {
            Runnable ask = () -> a.requestPermissions(permissions(), 71);
            if (!prefs.getBoolean("asked", false)) { prefs.edit().putBoolean("asked", true).apply(); ask.run(); }
            TextView t = text("Para mostrar tus fotos y videos, Adentro necesita tu permiso. No salen del teléfono.\n\nPermitir acceso", 16, INK);
            t.setGravity(Gravity.CENTER); t.setPadding(dp(32), 0, dp(32), 0);
            t.setOnClickListener(v -> {   // si Android ya no muestra la pregunta, solo quedan sus ajustes
                if (!a.shouldShowRequestPermissionRationale(permissions()[0]))
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + a.getPackageName())));
                else ask.run();
            });
            body.addView(t, new FrameLayout.LayoutParams(-1, -1));
            return;
        }
        body.addView(lib.view(partial, () -> a.requestPermissions(permissions(), 71)));
    }

    /* visor a pantalla completa */
    private void view(int start) {
        Dialog d = new Dialog(a, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout page = column();
        FrameLayout stage = new FrameLayout(a);
        LinearLayout actions = new LinearLayout(a);
        TextView exit = text("‹  Volver", 18, INK);
        exit.setPadding(dp(20), dp(14), dp(20), dp(14));
        exit.setOnClickListener(x -> d.dismiss());
        page.addView(exit, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout pager = new FrameLayout(a);
        pager.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        page.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(actions);
        int[] at = { start };
        boolean[] mute = { false };
        float[] down = { 0, 0 };
        Runnable[] draw = { null };
        ImageView peek = new ImageView(a);
        peek.setVisibility(View.INVISIBLE);
        View.OnTouchListener swipe = (v, e) -> {
            float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
            int w = Math.max(1, stage.getWidth()), next = at[0] + (dx < 0 ? 1 : -1);
            boolean can = next >= 0 && next < media.size();
            if (e.getAction() == MotionEvent.ACTION_DOWN) { down[0] = e.getRawX(); down[1] = e.getRawY(); }
            else if (e.getAction() == MotionEvent.ACTION_MOVE && Math.abs(dx) > dp(8)) {
                stage.setTranslationX(can ? dx : dx / 3);
                peek.setVisibility(can ? View.VISIBLE : View.INVISIBLE);
                if (can) {
                    if (!Long.valueOf(media.get(next)[0]).equals(peek.getTag())) thumb(peek, media.get(next));
                    peek.setTranslationX(dx < 0 ? dx + w : dx - w);
                }
            } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                if (can && Math.abs(dx) > w / 4) {
                    peek.animate().translationX(0).setDuration(180);
                    stage.animate().translationX(dx < 0 ? -w : w).setDuration(180).withEndAction(() -> {
                        at[0] = next;
                        draw[0].run();
                        stage.setTranslationX(0);
                        peek.postDelayed(() -> peek.setVisibility(View.INVISIBLE), 250);
                    });
                } else {
                    stage.animate().translationX(0).setDuration(150);
                    peek.animate().translationX(dx < 0 ? w : -w).setDuration(150);
                    if (Math.abs(dx) < dp(8) && Math.abs(dy) < dp(8) && stage.getChildAt(0) instanceof VideoView) {
                        VideoView p = (VideoView) stage.getChildAt(0);
                        if (p.isPlaying()) p.pause(); else p.start();
                    }
                }
            }
            return true;
        };
        stage.setOnTouchListener(swipe);
        draw[0] = () -> {
            long[] m = media.get(at[0]);
            stage.removeAllViews();
            FrameLayout.LayoutParams middle = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            if (m[1] == 1) {
                VideoView v = new VideoView(a);
                SeekBar seek = new SeekBar(a);
                ImageView speaker = new ImageView(a);
                android.media.MediaPlayer[] player = { null };
                speaker.setImageDrawable(new Icon(mute[0] ? "mute" : "sound", INK));
                speaker.setPadding(dp(16), dp(16), dp(16), dp(16));
                speaker.setOnClickListener(x -> {
                    mute[0] = !mute[0];
                    speaker.setImageDrawable(new Icon(mute[0] ? "mute" : "sound", INK));
                    if (player[0] != null) player[0].setVolume(mute[0] ? 0 : 1, mute[0] ? 0 : 1);
                });
                v.setOnPreparedListener(mp -> {
                    player[0] = mp;
                    if (mute[0]) mp.setVolume(0, 0);
                    seek.setMax(mp.getDuration());
                    v.start();
                });
                seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    public void onProgressChanged(SeekBar b, int ms, boolean user) { if (user) v.seekTo(ms); }
                    public void onStartTrackingTouch(SeekBar b) {}
                    public void onStopTrackingTouch(SeekBar b) {}
                });
                seek.post(new Runnable() {
                    public void run() {
                        if (!seek.isAttachedToWindow()) return;
                        seek.setProgress(v.getCurrentPosition());
                        seek.postDelayed(this, 250);
                    }
                });
                v.setVideoURI(uri(m));
                middle.height = -2;
                stage.addView(v, middle);
                stage.addView(speaker, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END));
                FrameLayout.LayoutParams low = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
                low.bottomMargin = dp(12);
                stage.addView(seek, low);
            } else {
                ImageView img = new ImageView(a);
                img.setTag(m[0]);
                img.setImageBitmap(cache.get(m[0]));
                stage.addView(img, middle);
                io.execute(() -> {
                    try {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        try (java.io.InputStream in = a.getContentResolver().openInputStream(uri(m))) { BitmapFactory.decodeStream(in, null, o); }
                        o.inSampleSize = 1;
                        while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 2560) o.inSampleSize *= 2;
                        o.inJustDecodeBounds = false;
                        try (java.io.InputStream in = a.getContentResolver().openInputStream(uri(m))) {
                            Bitmap full = BitmapFactory.decodeStream(in, null, o);
                            int turn = 0;
                            try (Cursor c = a.getContentResolver().query(uri(m), new String[] { "orientation" }, null, null, null)) {
                                if (c != null && c.moveToFirst()) turn = c.getInt(0);
                            }
                            Matrix spin = new Matrix();
                            spin.postRotate(turn);
                            Bitmap b = full == null || turn == 0 ? full : Bitmap.createBitmap(full, 0, 0, full.getWidth(), full.getHeight(), spin, true);
                            img.post(() -> img.setImageBitmap(b));
                        }
                    } catch (Exception e) {
                        android.util.Log.e("Adentro", "No pude abrir la imagen", e);
                    }
                });
            }
        };
        String[] names = { "Compartir", "Herramientas" };
        for (int n = 0; n < names.length; n++) {
            int which = n;
            TextView t = text(names[n], 14, INK);
            t.setGravity(Gravity.CENTER); t.setMinHeight(dp(56));
            t.setOnClickListener(v -> {
                long[] m = media.get(at[0]);
                String mime = a.getContentResolver().getType(uri(m));
                if (which == 0) {
                    a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(mime)
                        .putExtra(Intent.EXTRA_STREAM, uri(m)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir"));
                } else {
                    d.dismiss();
                    show("web");
                    host.openInTools(uri(m), mime);
                }
            });
            actions.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        pager.addView(peek, new FrameLayout.LayoutParams(-1, -1));
        draw[0].run();
        d.getWindow().setWindowAnimations(android.R.style.Animation_Dialog);
        d.setContentView(page);
        d.show();
    }

    /* iconos de línea en una rejilla de 24 */
    private class Icon extends android.graphics.drawable.Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        Icon(String id, int color) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2); paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            if (id.equals("home")) { line(3,11, 12,3, 21,11); line(5,10, 5,21, 19,21, 19,10); }
            else if (id.equals("gallery")) { line(3,4, 21,4, 21,20, 3,20, 3,4); line(3,17, 9,11, 15,17, 18,14, 21,17); }
            else if (id.equals("web")) for (int x = 4; x < 20; x += 9) for (int y = 4; y < 20; y += 9) line(x,y, x+7,y, x+7,y+7, x,y+7, x,y);
            else if (id.equals("projects")) line(3,6, 9,6, 11,8, 21,8, 21,19, 3,19, 3,6);
            else if (id.equals("settings")) { line(4,7, 20,7); line(4,17, 20,17); path.addCircle(9,7,2.5f,Path.Direction.CW); path.addCircle(15,17,2.5f,Path.Direction.CW); }
            else {
                line(3,9, 7,9, 12,5, 12,19, 7,15, 3,15, 3,9);
                if (id.equals("sound")) { line(16,9, 18,12, 16,15); line(19,6, 22,12, 19,18); }
                else { line(16,9, 22,15); line(22,9, 16,15); }
            }
        }
        private void line(float... p) {
            path.moveTo(p[0], p[1]);
            for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
        }
        public void draw(Canvas c) {
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
            c.drawPath(path, paint);
            c.restore();
        }
        public int getIntrinsicWidth() { return dp(24); }
        public int getIntrinsicHeight() { return dp(24); }
        public void setAlpha(int x) { paint.setAlpha(x); }
        public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }
        public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

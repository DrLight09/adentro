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
        void openInTools(Uri uri, String mime);
        void insetBottom(int px);
        void nativeShown(String tab);
    }
    private static final int BG = 0xFF110F14, CARD = 0xFF1C1922, INK = 0xFFF4F1EA, MUTED = 0xFFB9B4C4, ACCENT = 0xFFFF6B4A;
    private final Activity a;
    private final Host host;
    private final LinearLayout root, bar;
    private final FrameLayout body;
    private final List<long[]> media = new ArrayList<>();   // {id, es video}
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private final LruCache<Long, Bitmap> cache = new LruCache<Long, Bitmap>(48 * 1024 * 1024) {
        protected int sizeOf(Long k, Bitmap b) { return b.getByteCount(); }
    };
    private String tab = "home", folder = null;
    private int kind = -1;                 // -1 todo, 0 fotos, 1 videos
    private boolean waitingPermission, stale;
    private final java.util.LinkedHashSet<Long> picked = new java.util.LinkedHashSet<>();
    private final Map<Long, String> times = new HashMap<>();
    private final List<long[]> all = new ArrayList<>();
    private final Map<Long, String> folders = new HashMap<>();

    NativeShell(Activity activity, Host h) {
        a = activity; host = h;
        root = column();
        body = new FrameLayout(a);
        body.setBackgroundColor(BG);
        body.setClickable(true);
        bar = new LinearLayout(a);
        bar.setBackgroundColor(CARD);
        item("home", "Inicio"); item("gallery", "Galería"); item("web", "Herramientas"); item("projects", "Proyectos"); item("settings", "Ajustes");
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
        t.setOnClickListener(v -> show(id));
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
        boolean own = id.equals("home") || id.equals("gallery");
        if (own) {
            // nunca GONE: sin el cuerpo la barra sube arriba del todo
            body.setVisibility(View.VISIBLE);
            body.removeAllViews();
            if (id.equals("home")) home(); else gallery();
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

    void refresh() { if (tab.equals("gallery")) show("gallery"); }
    void resume() { if (waitingPermission || stale) { stale = false; refresh(); } }
    private boolean granted(String p) { return a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    private void home() {
        LinearLayout list = column();
        list.setPadding(dp(20), dp(20), dp(20), dp(20));
        list.addView(text("Adentro", 28, INK));
        card(list, "Galería", "Tus fotos y videos", () -> show("gallery"));
        card(list, "Herramientas", "Abrir archivos: datos ocultos, PDF, video…", () -> show("web"));
        card(list, "Duplicados y comparar", "Buscar repetidos en una carpeta", () -> { show("web"); host.web("folder", () -> {}); });
        ScrollView s = new ScrollView(a);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(list);
        body.addView(s);
    }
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

    private void load() {
        all.clear(); folders.clear();
        String[] cols = { "_id", "media_type", "_data" };
        try (Cursor c = a.getContentResolver().query(MediaStore.Files.getContentUri("external"), cols,
                "media_type IN (1,3)", null, "date_modified DESC")) {
            while (c != null && c.moveToNext()) {
                all.add(new long[] { c.getLong(0), c.getInt(1) == 3 ? 1 : 0 });
                String path = c.getString(2);
                java.io.File up = path == null ? null : new java.io.File(path).getParentFile();
                folders.put(c.getLong(0), up == null ? "Otros" : up.getName());
            }
        } catch (Exception e) {
            android.util.Log.e("Adentro", "No pude leer la galería", e);
        }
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

    private void pickFolder() {
        List<String> names = new ArrayList<>(new TreeSet<>(folders.values()));
        names.add(0, "Todas las carpetas");
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setItems(names.toArray(new String[0]), (d, i) -> { folder = i == 0 ? null : names.get(i); show("gallery"); }).show();
    }

    private void gallery() {
        boolean full = granted(permissions()[0]) || (Build.VERSION.SDK_INT >= 33 && granted(permissions()[1]));
        boolean partial = !full && Build.VERSION.SDK_INT >= 34 && granted(permissions()[2]);
        waitingPermission = !full && !partial;
        SharedPreferences prefs = a.getSharedPreferences("galeria", 0);
        if (waitingPermission) {
            boolean asked = prefs.getBoolean("asked", false);
            Runnable ask = () -> a.requestPermissions(permissions(), 71);
            if (!asked) { prefs.edit().putBoolean("asked", true).apply(); ask.run(); }
            TextView t = text("Para mostrar tus fotos y videos, Adentro necesita tu permiso. No salen del teléfono.\n\nPermitir acceso", 16, INK);
            t.setGravity(Gravity.CENTER); t.setPadding(dp(32), 0, dp(32), 0);
            t.setOnClickListener(v -> {   // si Android ya no muestra la pregunta, solo quedan sus ajustes
                if (prefs.getBoolean("asked", false) && !a.shouldShowRequestPermissionRationale(permissions()[0]))
                    a.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + a.getPackageName())));
                else ask.run();
            });
            body.addView(t, new FrameLayout.LayoutParams(-1, -1));
            return;
        }
        load();
        media.clear();
        for (long[] m : all)
            if ((kind < 0 || kind == m[1]) && (folder == null || folder.equals(folders.get(m[0])))) media.add(m);
        LinearLayout page = column(), chips = new LinearLayout(a);
        String[] names = { "Todo", "Fotos", "Videos" };
        for (int i = 0; i < 3; i++) {
            int k = i - 1;
            chip(chips, names[i], kind == k, () -> { kind = k; show("gallery"); });
        }
        chip(chips, folder == null ? "Carpetas" : folder, folder != null, this::pickFolder);
        HorizontalScrollView scroll = new HorizontalScrollView(a);
        scroll.addView(chips);
        page.addView(scroll);
        if (partial) chip(page, "Acceso parcial: elegir más", false, () -> a.requestPermissions(permissions(), 71));
        if (!picked.isEmpty()) {
            LinearLayout tools = new LinearLayout(a);
            chip(tools, "Cancelar", false, () -> { picked.clear(); show("gallery"); });
            chip(tools, "Compartir (" + picked.size() + ")", true, this::sharePicked);
            if (Build.VERSION.SDK_INT >= 30) chip(tools, "Borrar", false, this::deletePicked);
            page.addView(tools);
        }
        body.addView(page);
        if (media.isEmpty()) {
            TextView t = text("No hay nada que mostrar", 16, MUTED);
            t.setGravity(Gravity.CENTER);
            page.addView(t, new LinearLayout.LayoutParams(-1, -1));
            return;
        }
        GridView grid = new GridView(a);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(2)); grid.setVerticalSpacing(dp(2));
        grid.setOverScrollMode(View.OVER_SCROLL_NEVER);
        int side = a.getResources().getDisplayMetrics().widthPixels / 3;
        grid.setAdapter(new BaseAdapter() {
            public int getCount() { return media.size(); }
            public Object getItem(int i) { return media.get(i); }
            public long getItemId(int i) { return media.get(i)[0]; }
            public View getView(int i, View old, ViewGroup parent) {
                FrameLayout cell = (FrameLayout) old;
                if (cell == null) {
                    cell = new FrameLayout(a);
                    cell.setLayoutParams(new AbsListView.LayoutParams(-1, side));
                    ImageView img = new ImageView(a);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    img.setBackgroundColor(CARD);
                    cell.addView(img, new FrameLayout.LayoutParams(-1, -1));
                    TextView play = text("▶", 14, Color.WHITE);
                    play.setPadding(dp(6), 0, 0, dp(4));
                    cell.addView(play, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM));
                }
                long[] m = media.get(i);
                cell.getChildAt(1).setVisibility(m[1] == 1 ? View.VISIBLE : View.GONE);
                ((TextView) cell.getChildAt(1)).setText("▶ " + time(m[0]));
                if (picked.contains(m[0])) cell.getChildAt(1).setVisibility(View.VISIBLE);
                if (picked.contains(m[0])) ((TextView) cell.getChildAt(1)).setText("✓ Elegido");
                cell.setAlpha(picked.contains(m[0]) ? .5f : 1);
                thumb((ImageView) cell.getChildAt(0), m);
                return cell;
            }
        });
        grid.setOnItemClickListener((g, v, i, id) -> { if (picked.isEmpty()) view(i); else pick(i, grid); });
        grid.setOnItemLongClickListener((g, v, i, id) -> { pick(i, grid); return true; });
        page.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void pick(int i, GridView grid) {
        long id = media.get(i)[0];
        if (!picked.remove(id)) picked.add(id);
        int at = grid.getFirstVisiblePosition();
        show("gallery");
        ViewGroup page = (ViewGroup) body.getChildAt(0);
        ((GridView) page.getChildAt(page.getChildCount() - 1)).setSelection(at);
    }
    private java.util.ArrayList<Uri> pickedUris() {
        java.util.ArrayList<Uri> out = new java.util.ArrayList<>();
        for (long[] m : all) if (picked.contains(m[0])) out.add(uri(m));
        return out;
    }
    private void sharePicked() {
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, pickedUris()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir"));
    }
    private void deletePicked() {   // Android pide la confirmación
        try {
            android.app.PendingIntent ask = (android.app.PendingIntent) MediaStore.class
                .getMethod("createDeleteRequest", ContentResolver.class, java.util.Collection.class)
                .invoke(null, a.getContentResolver(), pickedUris());
            stale = true;
            picked.clear();
            a.startIntentSenderForResult(ask.getIntentSender(), 72, null, 0, 0, 0);
        } catch (Exception e) { android.util.Log.e("Adentro", "No pude borrar", e); }
    }
    private String time(long id) {
        if (!times.containsKey(id)) {
            try (Cursor c = a.getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    new String[] { "_id", "duration" }, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    long s = c.getLong(1) / 1000;
                    times.put(c.getLong(0), s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60);
                }
            }
        }
        String t = times.get(id);
        return t == null ? "" : t;
    }

    private void thumb(ImageView img, long[] m) {
        img.setTag(m[0]);
        Bitmap hit = cache.get(m[0]);
        img.setImageBitmap(hit);
        if (hit != null) return;
        io.execute(() -> {
            if (!Long.valueOf(m[0]).equals(img.getTag())) return;   // la casilla ya muestra otra
            ContentResolver r = a.getContentResolver();
            Bitmap b = m[1] == 1
                ? MediaStore.Video.Thumbnails.getThumbnail(r, m[0], MediaStore.Video.Thumbnails.MINI_KIND, null)
                : MediaStore.Images.Thumbnails.getThumbnail(r, m[0], MediaStore.Images.Thumbnails.MINI_KIND, null);
            if (b == null) return;
            cache.put(m[0], b);
            img.post(() -> { if (Long.valueOf(m[0]).equals(img.getTag())) img.setImageBitmap(b); });
        });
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

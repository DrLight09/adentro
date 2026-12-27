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
        void web(String buttonId);       // muestra la web y pulsa ese botón de su menú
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
    private String tab = "home";

    NativeShell(Activity activity, Host h) {
        a = activity; host = h;
        root = column();
        body = new FrameLayout(a);
        body.setBackgroundColor(BG);
        body.setClickable(true);
        bar = new LinearLayout(a);
        bar.setBackgroundColor(CARD);
        item("home", "Inicio"); item("gallery", "Galería"); item("projects", "Proyectos"); item("settings", "Ajustes");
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
        TextView t = text(label, 13, MUTED);
        t.setTag(id); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(60));
        t.setOnClickListener(v -> show(id));
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
    }
    private void mark(String id) {
        for (int i = 0; i < bar.getChildCount(); i++) {
            TextView t = (TextView) bar.getChildAt(i);
            boolean on = id.equals(t.getTag());
            t.setTextColor(on ? ACCENT : MUTED);
            t.setTypeface(null, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    void show(String id) {
        tab = id;
        mark(id);
        boolean own = id.equals("home") || id.equals("gallery");
        body.setVisibility(own ? View.VISIBLE : View.GONE);
        body.removeAllViews();
        if (id.equals("home")) home();
        else if (id.equals("gallery")) gallery();
        else if (!id.equals("web")) host.web(id);
        host.nativeShown(id);
    }

    void refresh() { if (tab.equals("gallery")) show("gallery"); }

    private void home() {
        LinearLayout list = column();
        list.setPadding(dp(20), dp(20), dp(20), dp(20));
        list.addView(text("Adentro", 28, INK));
        card(list, "Galería", "Tus fotos y videos", () -> show("gallery"));
        card(list, "Herramientas", "Abrir archivos: datos ocultos, PDF, video…", () -> { show("web"); host.web("home"); });
        card(list, "Duplicados y comparar", "Buscar repetidos en una carpeta", () -> { show("web"); host.web("folder"); });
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
        return Build.VERSION.SDK_INT >= 33
            ? new String[] { "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO" }
            : new String[] { "android.permission.READ_EXTERNAL_STORAGE" };
    }
    private static Uri uri(long[] m) {
        return ContentUris.withAppendedId(m[1] == 1 ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, m[0]);
    }

    private void load() {
        media.clear();
        String[] cols = { MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.MEDIA_TYPE };
        try (Cursor c = a.getContentResolver().query(MediaStore.Files.getContentUri("external"), cols,
                "media_type IN (1,3)", null, "date_modified DESC")) {
            while (c != null && c.moveToNext()) media.add(new long[] { c.getLong(0), c.getInt(1) == 3 ? 1 : 0 });
        } catch (Exception e) {
            android.util.Log.e("Adentro", "No pude leer la galería", e);
        }
    }

    private void gallery() {
        boolean allowed = false;   // con un solo permiso concedido ya se muestra lo que se pueda
        for (String p : permissions()) allowed |= a.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
        if (allowed) load(); else media.clear();
        if (media.isEmpty()) {
            TextView t = text(allowed ? "No hay fotos ni videos" : "Toca para permitir ver tus fotos y videos", 16, MUTED);
            t.setGravity(Gravity.CENTER);
            if (!allowed) t.setOnClickListener(v -> a.requestPermissions(permissions(), 71));
            body.addView(t, new FrameLayout.LayoutParams(-1, -1));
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
                thumb((ImageView) cell.getChildAt(0), m);
                return cell;
            }
        });
        grid.setOnItemClickListener((g, v, i, id) -> view(i));
        body.addView(grid);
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
        page.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        page.addView(actions);
        int[] at = { start };
        Runnable draw = () -> {
            long[] m = media.get(at[0]);
            stage.removeAllViews();
            FrameLayout.LayoutParams middle = new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER);
            if (m[1] == 1) {
                VideoView v = new VideoView(a);
                MediaController c = new MediaController(a);
                c.setAnchorView(v);
                v.setMediaController(c);
                v.setVideoURI(uri(m));
                middle.height = -2;
                stage.addView(v, middle);
                v.start();
            } else {
                ImageView img = new ImageView(a);
                img.setTag(m[0]);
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
        String[] names = { "Anterior", "Compartir", "Herramientas", "Siguiente" };
        for (int n = 0; n < names.length; n++) {
            int which = n;
            TextView t = text(names[n], 14, INK);
            t.setGravity(Gravity.CENTER); t.setMinHeight(dp(56));
            t.setOnClickListener(v -> {
                long[] m = media.get(at[0]);
                String mime = a.getContentResolver().getType(uri(m));
                if (which == 0 || which == 3) {
                    int next = at[0] + (which == 0 ? -1 : 1);
                    if (next >= 0 && next < media.size()) { at[0] = next; draw.run(); }
                } else if (which == 1) {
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
        draw.run();
        d.setContentView(page);
        d.show();
    }
}

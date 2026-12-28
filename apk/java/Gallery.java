package io.github.drlight09.adentro;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

/* Galería: «Fotos» (todo, por mes) y «Álbumes» (los del teléfono, sin copiar nada). */
class Gallery {
    interface Host {
        void open(List<long[]> items, int index);
        void settings();
        void duplicates();
        void canBack(boolean yes);
    }
    private static final int BG = 0xFF110F14, CARD = 0xFF1C1922, INK = 0xFFF4F1EA, MUTED = 0xFFB9B4C4, ACCENT = 0xFFFF6B4A;
    /* item: {id, es video, fecha ms, duración ms, favorito} */
    private static class Album {
        String name, sub = ""; final List<long[]> items = new ArrayList<>();
        Album(String n) { name = n; }
    }
    private final Activity a;
    private final Host host;
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    /* lo último pedido se carga primero: es lo que está en pantalla */
    private final ExecutorService thumbs = new ThreadPoolExecutor(3, 3, 0, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>() {
        @Override public boolean offer(Runnable r) { return offerFirst(r); }
    });
    private final LruCache<Long, Bitmap> cache = new LruCache<Long, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 6)) {
        protected int sizeOf(Long k, Bitmap b) { return b.getByteCount(); }
    };
    private Album all = new Album("Fotos"), open;
    private final List<Object> albums = new ArrayList<>();   // título (String) o Album
    private final Set<Long> picked = new HashSet<>();
    private LinearLayout page;
    private FrameLayout content;
    private ListView photos, shelves, detail;
    private int tab, signature;
    private boolean loaded, partial;
    private Runnable more;
    private android.os.Parcelable atPhotos, atShelves, atDetail;   // dónde quedó cada lista
    private BaseAdapter main;   // «Fotos» ya agrupada: cambiar de pestaña no la recalcula

    Gallery(Activity activity, Host h) { a = activity; host = h; }

    View view(boolean partialAccess, Runnable askMore) {
        partial = partialAccess; more = askMore;
        page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        render();
        reload();
        return page;
    }
    void reset() { open = null; picked.clear(); host.canBack(false); }
    boolean back() {
        if (!picked.isEmpty()) picked.clear();
        else if (open != null) open = null;
        else return false;
        render();
        return true;
    }

    void reload() {
        reader.execute(() -> {
            Album every = new Album("Fotos"), camera = new Album("Cámara"), videos = new Album("Videos"), favs = new Album("Favoritos");
            Map<String, Album> folders = new HashMap<>();
            try {
                read(false, every, folders, camera);
                read(true, every, folders, camera);
            } catch (Exception e) { android.util.Log.e("Adentro", "Galería", e); }
            Comparator<long[]> newest = (x, y) -> Long.compare(y[2], x[2]);
            every.items.sort(newest);
            for (long[] m : every.items) { if (m[1] == 1) videos.items.add(m); if (m[4] == 1) favs.items.add(m); }
            int sign = 1;
            for (long[] m : every.items) sign = 31 * sign + Arrays.hashCode(m);
            List<Album> rest = new ArrayList<>(folders.values());
            camera.items.sort(newest);
            for (Album f : rest) { f.items.sort(newest); sign = 31 * sign + (f.name + f.sub + f.items.size()).hashCode(); }
            rest.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
            List<Object> next = new ArrayList<>();
            next.add("Principales");
            for (Album s : new Album[] { camera, videos, favs }) if (!s.items.isEmpty()) next.add(s);
            if (!rest.isEmpty()) { next.add("En el teléfono"); next.addAll(rest); }
            int result = sign;
            a.runOnUiThread(() -> {
                if (loaded && result == signature) return;
                loaded = true; signature = result; all = every; main = null;
                albums.clear(); albums.addAll(next);
                if (open != null) {
                    Album now = null;
                    for (Object o : next) if (o instanceof Album && key((Album) o).equals(key(open))) now = (Album) o;
                    open = now;
                }
                Set<Long> alive = new HashSet<>();
                for (long[] m : every.items) alive.add(m[0]);
                picked.retainAll(alive);
                render();
            });
        });
    }
    private static String key(Album x) { return x.name + "|" + x.sub; }

    private void read(boolean video, Album every, Map<String, Album> folders, Album camera) {
        Uri table = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
        List<String> cols = new ArrayList<>(Arrays.asList("_id", "datetaken", "date_modified", "bucket_id", "bucket_display_name",
            Build.VERSION.SDK_INT >= 29 ? "relative_path" : "_data"));
        if (video) cols.add("duration");
        if (Build.VERSION.SDK_INT >= 30) cols.add("is_favorite");
        try (Cursor c = a.getContentResolver().query(table, cols.toArray(new String[0]), null, null, null)) {
            while (c != null && c.moveToNext()) {
                long date = c.getLong(1) > 0 ? c.getLong(1) : c.getLong(2) * 1000;
                int fav = c.getColumnIndex("is_favorite"), dur = c.getColumnIndex("duration");
                long[] m = { c.getLong(0), video ? 1 : 0, date, dur < 0 ? 0 : c.getLong(dur), fav < 0 ? 0 : c.getInt(fav) };
                every.items.add(m);
                String path = String.valueOf(c.getString(5)), name = c.getString(4);
                if (Build.VERSION.SDK_INT < 29) path = path.substring(0, path.lastIndexOf('/') + 1).replaceFirst("^/storage/emulated/0/", "");
                if (path.startsWith("DCIM/Camera/")) { camera.items.add(m); continue; }
                Album f = folders.get(c.getString(3));
                if (f == null) { folders.put(c.getString(3), f = new Album(name == null ? "Almacenamiento" : name)); f.sub = path; }
                f.items.add(m);
            }
        }
    }

    private int dp(int v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }
    private int width() { return a.getResources().getDisplayMetrics().widthPixels; }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(a); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private TextView action(LinearLayout row, String label, String says, int color, Runnable run) {
        TextView t = text(label, label.length() < 3 ? 22 : 15, color);
        t.setGravity(Gravity.CENTER); t.setMinWidth(dp(48)); t.setMinHeight(dp(48));
        t.setPadding(dp(10), 0, dp(10), 0); t.setContentDescription(says);
        t.setOnClickListener(v -> run.run());
        row.addView(t);
        return t;
    }

    private void render() {
        if (page == null) return;
        if (photos != null) atPhotos = photos.onSaveInstanceState();
        if (shelves != null) atShelves = shelves.onSaveInstanceState();
        if (detail != null) atDetail = detail.onSaveInstanceState();
        page.removeAllViews();
        host.canBack(open != null || !picked.isEmpty());
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(8), dp(4), dp(4), dp(4));
        if (!picked.isEmpty()) {
            action(head, "✕", "Cancelar selección", INK, this::back);
            head.addView(text(picked.size() + " elegidos", 20, INK), new LinearLayout.LayoutParams(0, -2, 1));
            action(head, "Compartir", "Compartir", ACCENT, this::share);
            if (Build.VERSION.SDK_INT >= 30) action(head, "Borrar", "Borrar", ACCENT, this::delete);
        } else {
            if (open != null) action(head, "‹", "Volver a Álbumes", INK, this::back);
            TextView title = text(open == null ? "Galería" : open.name, open == null ? 28 : 22, INK);
            title.setSingleLine(); title.setPadding(dp(8), 0, 0, 0);
            head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            if (open == null) action(head, "⚙", "Ajustes", INK, host::settings);
        }
        page.addView(head);
        if (open == null) {
            LinearLayout tabs = new LinearLayout(a);
            tabs.setPadding(dp(16), 0, dp(16), dp(8));
            String[] names = { "Fotos", "Álbumes" };
            for (int i = 0; i < 2; i++) {
                int k = i;
                TextView t = action(tabs, names[i], names[i], tab == i ? BG : MUTED, () -> { tab = k; render(); });
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setColor(tab == i ? INK : CARD); g.setCornerRadius(dp(24));
                t.setBackground(g);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(44), 1);
                p.setMargins(dp(3), 0, dp(3), 0);
                t.setLayoutParams(p);
            }
            page.addView(tabs);
        }
        if (partial) {
            TextView t = text("Acceso parcial. Toca para elegir más fotos.", 13, ACCENT);
            t.setPadding(dp(16), dp(8), dp(16), dp(8)); t.setOnClickListener(v -> more.run());
            page.addView(t);
        }
        content = new FrameLayout(a);
        page.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        photos = shelves = detail = null;
        if (!loaded || all.items.isEmpty() && open == null && tab == 0) {
            TextView t = text(loaded ? "Aún no hay fotos ni videos." : "Cargando…", 16, MUTED);
            t.setGravity(Gravity.CENTER);
            content.addView(t, new FrameLayout.LayoutParams(-1, -1));
        } else if (open != null) detail = show(timeline(open.items), atDetail);
        else if (tab == 0) {
            if (main == null) main = timeline(all.items);
            photos = show(main, atPhotos);
        }
        else shelves = show(shelfList(), atShelves);
    }
    private ListView show(BaseAdapter adapter, android.os.Parcelable at) {
        ListView list = new ListView(a);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setFastScrollEnabled(true);
        list.setAdapter(adapter);
        if (at != null) list.onRestoreInstanceState(at);
        content.addView(list);
        return list;
    }
    private abstract static class Rows extends BaseAdapter {
        final List<Object> rows = new ArrayList<>();   // String = título; int[] = {desde, cuántos}
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i) instanceof String ? 0 : 1; }
    }
    private TextView title(View old, String s) {
        TextView t = old != null ? (TextView) old : text("", 16, INK);
        t.setPadding(dp(16), dp(18), dp(16), dp(8));
        t.setText(s);
        return t;
    }

    private BaseAdapter timeline(List<long[]> items) {
        int cols = Math.max(3, width() / dp(120)), side = width() / cols;
        SimpleDateFormat month = new SimpleDateFormat("LLLL yyyy", new Locale("es"));
        Rows r = new Rows() {
            public View getView(int i, View old, ViewGroup parent) {
                if (rows.get(i) instanceof String) return title(old, (String) rows.get(i));
                LinearLayout row = old != null ? (LinearLayout) old : new LinearLayout(a);
                if (old == null) for (int k = 0; k < cols; k++) {
                    FrameLayout cell = new FrameLayout(a);
                    cell.setPadding(dp(1), dp(1), dp(1), dp(1));
                    ImageView img = new ImageView(a);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    cell.addView(img, new FrameLayout.LayoutParams(-1, -1));
                    TextView badge = text("", 12, Color.WHITE);
                    badge.setShadowLayer(4, 0, 0, Color.BLACK);
                    badge.setPadding(dp(5), 0, dp(5), dp(3));
                    cell.addView(badge, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM));
                    row.addView(cell, new LinearLayout.LayoutParams(side, side));
                }
                int[] span = (int[]) rows.get(i);
                for (int k = 0; k < cols; k++) {
                    FrameLayout cell = (FrameLayout) row.getChildAt(k);
                    cell.setVisibility(k < span[1] ? View.VISIBLE : View.INVISIBLE);
                    if (k >= span[1]) continue;
                    int at = span[0] + k;
                    long[] m = items.get(at);
                    ImageView img = (ImageView) cell.getChildAt(0);
                    boolean on = picked.contains(m[0]);
                    img.setAlpha(on ? .4f : 1);
                    thumb(img, m);
                    long s = m[3] / 1000;
                    ((TextView) cell.getChildAt(1)).setText(on ? "✓" : m[1] == 1 ? String.format(Locale.ROOT, "▶ %d:%02d", s / 60, s % 60) : "");
                    cell.setContentDescription(m[1] == 1 ? "Video" : "Foto");
                    cell.setOnClickListener(v -> { if (picked.isEmpty()) host.open(items, at); else pick(m[0]); });
                    cell.setOnLongClickListener(v -> { pick(m[0]); return true; });
                }
                return row;
            }
        };
        Calendar day = Calendar.getInstance();
        int last = -1;
        int[] span = null;
        for (int i = 0; i < items.size(); i++) {
            day.setTimeInMillis(items.get(i)[2]);
            int now = day.get(Calendar.YEAR) * 12 + day.get(Calendar.MONTH);
            if (now != last) {
                String s = month.format(day.getTime());
                r.rows.add(s.substring(0, 1).toUpperCase() + s.substring(1));
                last = now; span = null;
            }
            if (span == null || span[1] == cols) r.rows.add(span = new int[] { i, 0 });
            span[1]++;
        }
        return r;
    }
    private void pick(long id) {
        if (!picked.remove(id)) picked.add(id);
        render();
    }

    private BaseAdapter shelfList() {
        int cols = Math.max(2, width() / dp(180)), side = (width() - dp(24)) / cols;
        Rows r = new Rows() {
            public View getView(int i, View old, ViewGroup parent) {
                if (rows.get(i) instanceof String) return title(old, (String) rows.get(i));
                LinearLayout row = old != null ? (LinearLayout) old : new LinearLayout(a);
                row.removeAllViews();
                row.setPadding(dp(12), 0, dp(12), 0);
                int[] span = (int[]) rows.get(i);
                for (int k = 0; k < span[1]; k++) {
                    Object o = albums.get(span[0] + k);
                    if (!(o instanceof Album)) continue;
                    Album album = (Album) o;
                    LinearLayout card = new LinearLayout(a);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(dp(4), dp(4), dp(4), dp(10));
                    ImageView img = new ImageView(a);
                    img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                    g.setColor(CARD); g.setCornerRadius(dp(14));
                    img.setBackground(g);
                    img.setClipToOutline(true);
                    card.addView(img, new LinearLayout.LayoutParams(-1, side - dp(8)));
                    TextView name = text(album.name, 15, INK);
                    name.setSingleLine();
                    card.addView(name);
                    TextView sub = text(album.items.size() + (album.sub.isEmpty() ? "" : " · " + album.sub), 12, MUTED);
                    sub.setSingleLine(); sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                    card.addView(sub);
                    thumb(img, album.items.get(0));
                    card.setOnClickListener(v -> { open = album; detail = null; atDetail = null; render(); });
                    row.addView(card, new LinearLayout.LayoutParams(side, -2));
                }
                return row;
            }
        };
        int[] span = null;
        for (int i = 0; i < albums.size(); i++) {
            if (albums.get(i) instanceof String) { r.rows.add(albums.get(i)); span = null; continue; }
            if (span == null || span[1] == cols) r.rows.add(span = new int[] { i, 0 });
            span[1]++;
        }
        r.rows.add("Utilidades");
        r.rows.add(new int[] { 0, -1 });
        return new Rows() {
            { rows.addAll(r.rows); }
            public View getView(int i, View old, ViewGroup parent) {
                Object o = rows.get(i);
                if (o instanceof int[] && ((int[]) o)[1] < 0) {
                    TextView t = text("Buscar duplicados\nLibera espacio revisando copias", 15, INK);
                    t.setPadding(dp(16), dp(12), dp(16), dp(28));
                    t.setOnClickListener(v -> host.duplicates());
                    return t;
                }
                return r.getView(i, old, parent);
            }
            @Override public int getViewTypeCount() { return 3; }
            @Override public int getItemViewType(int i) {
                Object o = rows.get(i);
                return o instanceof String ? 0 : ((int[]) o)[1] < 0 ? 2 : 1;
            }
        };
    }

    void thumb(ImageView img, long[] m) {
        img.setTag(m[0]);
        Bitmap hit = cache.get(m[0]);
        img.setImageBitmap(hit);
        if (hit != null) return;
        thumbs.execute(() -> {
            if (!Long.valueOf(m[0]).equals(img.getTag())) return;
            ContentResolver r = a.getContentResolver();
            Bitmap b = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) b = r.loadThumbnail(ContentUris.withAppendedId(m[1] == 1
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, m[0]),
                    new android.util.Size(360, 360), null);
                else b = m[1] == 1 ? MediaStore.Video.Thumbnails.getThumbnail(r, m[0], 1, null)
                    : MediaStore.Images.Thumbnails.getThumbnail(r, m[0], 1, null);
            } catch (Exception e) { android.util.Log.w("Adentro", "Sin miniatura " + m[0]); }
            if (b == null) return;
            cache.put(m[0], b);
            Bitmap made = b;
            img.post(() -> { if (Long.valueOf(m[0]).equals(img.getTag())) img.setImageBitmap(made); });
        });
    }

    private ArrayList<Uri> uris() {
        ArrayList<Uri> out = new ArrayList<>();
        for (long[] m : all.items) if (picked.contains(m[0])) out.add(ContentUris.withAppendedId(m[1] == 1
            ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, m[0]));
        return out;
    }
    private void share() {
        a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir"));
    }
    private void delete() {   // Android pide la confirmación; al volver se relee la biblioteca
        try {
            android.app.PendingIntent ask = (android.app.PendingIntent) MediaStore.class
                .getMethod("createDeleteRequest", ContentResolver.class, Collection.class)
                .invoke(null, a.getContentResolver(), uris());
            picked.clear();
            render();
            a.startIntentSenderForResult(ask.getIntentSender(), 72, null, 0, 0, 0);
        } catch (Exception e) { android.util.Log.e("Adentro", "No pude borrar", e); }
    }
}

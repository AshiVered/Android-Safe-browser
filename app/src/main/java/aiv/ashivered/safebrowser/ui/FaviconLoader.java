package aiv.ashivered.safebrowser.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Small dependency-free favicon loader: memory LRU + disk cache (7 days) + network.
 *
 * Source: the site's explicit "icon" from the catalog if present, otherwise a favicon
 * service that always returns PNG. Views whose icon fails to load keep their placeholder.
 */
public final class FaviconLoader {

    private static final String FAVICON_SERVICE = "https://www.google.com/s2/favicons?sz=128&domain=";
    private static final long DISK_TTL_MS = 7L * 24 * 60 * 60 * 1000;

    private static FaviconLoader instance;

    private final File diskDir;
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private final Set<String> failed = new HashSet<>();
    private final ExecutorService executor = Executors.newFixedThreadPool(4);
    private final Handler main = new Handler(Looper.getMainLooper());

    public static synchronized FaviconLoader get(@NonNull Context context) {
        if (instance == null) instance = new FaviconLoader(context.getApplicationContext());
        return instance;
    }

    private FaviconLoader(Context context) {
        diskDir = new File(context.getCacheDir(), "favicons");
        //noinspection ResultOfMethodCallIgnored
        diskDir.mkdirs();
    }

    @NonNull
    public static String iconUrlFor(@NonNull String host, @Nullable String explicitIcon) {
        if (explicitIcon != null && !explicitIcon.isEmpty()) return explicitIcon;
        return FAVICON_SERVICE + Uri.encode(host);
    }

    /**
     * Loads the icon into {@code target}. {@code placeholder} (e.g. a letter avatar) is shown
     * until the icon arrives and stays visible if loading fails.
     */
    public void load(@NonNull String url, @NonNull ImageView target, @Nullable View placeholder) {
        target.setTag(url);
        Bitmap cached = memory.get(url);
        if (cached != null) {
            show(target, placeholder, cached);
            return;
        }
        target.setImageDrawable(null);
        target.setVisibility(View.INVISIBLE);
        if (placeholder != null) placeholder.setVisibility(View.VISIBLE);
        synchronized (failed) {
            if (failed.contains(url)) return;
        }
        executor.execute(() -> {
            Bitmap bmp = fetch(url);
            if (bmp == null) return;
            memory.put(url, bmp);
            main.post(() -> {
                if (url.equals(target.getTag())) show(target, placeholder, bmp);
            });
        });
    }

    private static void show(ImageView target, @Nullable View placeholder, Bitmap bmp) {
        target.setImageBitmap(bmp);
        target.setVisibility(View.VISIBLE);
        if (placeholder != null) placeholder.setVisibility(View.INVISIBLE);
    }

    @Nullable
    private Bitmap fetch(String url) {
        File file = new File(diskDir, sha1(url));
        boolean fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < DISK_TTL_MS;
        if (fresh) {
            Bitmap b = decode(file);
            if (b != null) return b;
        }
        try {
            byte[] data = download(url);
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (b == null || b.getWidth() < 8) return file.exists() ? decode(file) : null;
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(data);
            }
            return b;
        } catch (IOException e) {
            return file.exists() ? decode(file) : null; // stale copy beats nothing
        }
    }

    @Nullable
    private static Bitmap decode(File file) {
        try (InputStream in = new FileInputStream(file)) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            return null;
        }
    }

    private byte[] download(String address) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        conn.setConnectTimeout(8_000);
        conn.setReadTimeout(8_000);
        conn.setInstanceFollowRedirects(true);
        try {
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                // The server answered: no icon. Network errors are not remembered, so they retry.
                synchronized (failed) { failed.add(address); }
                throw new IOException("HTTP " + conn.getResponseCode());
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    bos.write(buf, 0, n);
                    if (bos.size() > 512 * 1024) throw new IOException("icon too large");
                }
                return bos.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    private static String sha1(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}

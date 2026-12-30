package aiv.ashivered.safebrowser.catalog;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads the catalog using "stale-while-revalidate":
 * <ol>
 *   <li>Delivers the last cached copy immediately (or the copy bundled in assets on first run),
 *       so the home screen and the whitelist are ready without waiting for the network.</li>
 *   <li>Fetches the server copy; if it parsed and differs from what was delivered, caches it
 *       and delivers it again.</li>
 * </ol>
 * Callbacks always run on the main thread.
 */
public final class CatalogRepository {

    public interface Listener {
        void onCatalog(@NonNull Catalog catalog, boolean fromNetwork);

        /** Only called when the network fetch failed (a cached/bundled copy is still in use). */
        void onNetworkError();
    }

    private static final String TAG = "CatalogRepository";
    private static final String CACHE_FILE = "catalog.json";
    private static final String BUNDLED_ASSET = "catalog.json";

    private final Context appContext;
    private final String remoteUrl;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    public CatalogRepository(@NonNull Context context, @NonNull String remoteUrl) {
        this.appContext = context.getApplicationContext();
        this.remoteUrl = remoteUrl;
    }

    public void load(@NonNull Listener listener) {
        executor.execute(() -> {
            String local = readCache();
            if (local == null) local = readAsset();
            Catalog localCatalog = tryParse(local);
            if (localCatalog != null) {
                main.post(() -> listener.onCatalog(localCatalog, false));
            }

            String remote;
            try {
                remote = download(remoteUrl);
            } catch (IOException e) {
                Log.w(TAG, "Catalog fetch failed: " + e.getMessage());
                main.post(listener::onNetworkError);
                return;
            }
            if (remote.equals(local)) return; // nothing new
            Catalog remoteCatalog = tryParse(remote);
            if (remoteCatalog == null) {
                main.post(listener::onNetworkError);
                return;
            }
            writeCache(remote);
            main.post(() -> listener.onCatalog(remoteCatalog, true));
        });
    }

    private static Catalog tryParse(String json) {
        if (json == null) return null;
        try {
            return Catalog.parse(json);
        } catch (Exception e) {
            Log.e(TAG, "Catalog parse error: " + e.getMessage());
            return null;
        }
    }

    private static String download(String address) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(address).openConnection();
        conn.setConnectTimeout(10_000);
        conn.setReadTimeout(15_000);
        conn.setUseCaches(false);
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            int code = conn.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            try (InputStream in = conn.getInputStream()) {
                return readAll(in);
            }
        } finally {
            conn.disconnect();
        }
    }

    private String readCache() {
        File f = new File(appContext.getFilesDir(), CACHE_FILE);
        if (!f.exists()) return null;
        try (InputStream in = new java.io.FileInputStream(f)) {
            return readAll(in);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeCache(String json) {
        File tmp = new File(appContext.getFilesDir(), CACHE_FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.e(TAG, "Cache write failed: " + e.getMessage());
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(new File(appContext.getFilesDir(), CACHE_FILE));
    }

    private String readAsset() {
        try (InputStream in = appContext.getAssets().open(BUNDLED_ASSET)) {
            return readAll(in);
        } catch (IOException e) {
            return null;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}

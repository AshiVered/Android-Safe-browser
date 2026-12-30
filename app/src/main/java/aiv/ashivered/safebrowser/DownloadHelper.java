package aiv.ashivered.safebrowser;

import android.app.DownloadManager;
import android.content.Context;
import android.net.Uri;
import android.os.Environment;
import android.webkit.CookieManager;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.widget.Toast;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;

/** File downloads via Android's DownloadManager (moved unchanged out of MainActivity). */
final class DownloadHelper {

    private DownloadHelper() { }

    /**
     * Enqueues a file download using Android's DownloadManager.
     * Handles blob: and data: URIs gracefully (skips them).
     */
    static void download(Context context, String url, String contentDisposition, String mimeType) {
        if (url.startsWith("blob:") || url.startsWith("data:")) return;
        try {
            String filename = getBestFileName(url, contentDisposition, mimeType);
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
            request.setMimeType(mimeType);
            String cookies = CookieManager.getInstance().getCookie(url);
            if (cookies != null) request.addRequestHeader("Cookie", cookies);
            request.addRequestHeader("User-Agent",
                    "Mozilla/5.0 (Android 13; Mobile; rv:109.0) Gecko/109.0 Firefox/109.0");
            request.setTitle(filename);
            request.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename);
            DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
            if (dm != null) {
                dm.enqueue(request);
                Toast.makeText(context, context.getString(R.string.downloading) + " " + filename,
                        Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(context, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Priority: Content-Disposition (filename*=) → Content-Disposition (filename=) →
     *           URL path segment → URLUtil guess.
     */
    static String getBestFileName(String url, String contentDisposition, String mimeType) {
        String filename = null;
        if (contentDisposition != null && !contentDisposition.isEmpty()) {
            for (String part : contentDisposition.split(";")) {
                part = part.trim();
                if (part.toLowerCase().startsWith("filename*=")) {
                    String encoded = part.substring(10);
                    if (encoded.toLowerCase().startsWith("utf-8''")) encoded = encoded.substring(7);
                    try { filename = URLDecoder.decode(encoded, "UTF-8"); }
                    catch (UnsupportedEncodingException e) { filename = encoded; }
                    break;
                }
            }
            if (filename == null) {
                for (String part : contentDisposition.split(";")) {
                    part = part.trim();
                    if (part.toLowerCase().startsWith("filename=")) {
                        String name = part.substring(9).replace("\"", "").replace("'", "");
                        if (!name.isEmpty()) { filename = name; break; }
                    }
                }
            }
        }
        if (filename == null || filename.trim().isEmpty()) {
            try {
                String decoded = URLDecoder.decode(url, "UTF-8");
                if (decoded.contains("?")) decoded = decoded.substring(0, decoded.indexOf("?"));
                if (!decoded.endsWith("/")) filename = decoded.substring(decoded.lastIndexOf('/') + 1);
            } catch (UnsupportedEncodingException ignored) { }
        }
        if (filename == null || filename.trim().isEmpty()) {
            filename = URLUtil.guessFileName(url, contentDisposition, mimeType);
        }
        if (filename != null && !filename.contains(".")) {
            String ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
            if (ext != null) filename = filename + "." + ext;
        }
        return filename;
    }
}

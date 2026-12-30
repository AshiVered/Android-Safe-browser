package aiv.ashivered.safebrowser.catalog;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The approved-sites catalog, parsed from the server's catalog.json.
 *
 * <pre>
 * {
 *   "schema": 1,
 *   "categories": [
 *     { "id": "banks", "name": "בנקים", "news": false,
 *       "sites": [ { "name": "לאומי", "url": "https://www.leumi.co.il/",
 *                    "icon": "https://.../leumi.png" (optional),
 *                    "news": false (optional) } ] }
 *   ],
 *   "hosts": [ { "host": "apis.google.com", "news": false } ]
 * }
 * </pre>
 *
 * Every site's host is allowed automatically; "hosts" lists extra allowed hosts that are
 * not shown on the home screen (login pages, CDNs, APIs...). Entries flagged "news" are
 * dropped when the user blocks news sites. Host matching ignores a leading "www." and
 * allows sub-domains of an allowed host.
 */
public final class Catalog {

    public static final class Site {
        public final String name;
        public final String url;
        public final String host;
        @Nullable public final String icon;
        public final String categoryName;
        final boolean news;

        Site(String name, String url, String host, @Nullable String icon,
             String categoryName, boolean news) {
            this.name = name;
            this.url = url;
            this.host = host;
            this.icon = icon;
            this.categoryName = categoryName;
            this.news = news;
        }
    }

    public static final class Category {
        public final String id;
        public final String name;
        public final String icon;
        final boolean news;
        public final List<Site> sites;

        Category(String id, String name, String icon, boolean news, List<Site> sites) {
            this.id = id;
            this.name = name;
            this.icon = icon;
            this.news = news;
            this.sites = Collections.unmodifiableList(sites);
        }
    }

    private static final class HostEntry {
        final String host;
        final boolean news;

        HostEntry(String host, boolean news) {
            this.host = host;
            this.news = news;
        }
    }

    private final List<Category> allCategories;
    private final List<HostEntry> extraHosts;

    // Derived from the current news filter
    private List<Category> visibleCategories = Collections.emptyList();
    private final Set<String> allowedHosts = new HashSet<>();

    private Catalog(List<Category> categories, List<HostEntry> extraHosts) {
        this.allCategories = categories;
        this.extraHosts = extraHosts;
        applyNewsFilter(false);
    }

    @NonNull
    public static Catalog parse(@NonNull String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        List<Category> categories = new ArrayList<>();
        JSONArray cats = root.optJSONArray("categories");
        if (cats != null) {
            for (int i = 0; i < cats.length(); i++) {
                JSONObject c = cats.getJSONObject(i);
                String catName = c.optString("name", "");
                boolean catNews = c.optBoolean("news", false);
                List<Site> sites = new ArrayList<>();
                JSONArray arr = c.optJSONArray("sites");
                if (arr != null) {
                    for (int j = 0; j < arr.length(); j++) {
                        JSONObject s = arr.getJSONObject(j);
                        String url = s.optString("url", "");
                        String host = hostOf(url);
                        if (host == null) continue; // skip malformed entries
                        String icon = s.optString("icon", "");
                        sites.add(new Site(
                                s.optString("name", host), url, host,
                                icon.isEmpty() ? null : icon, catName,
                                catNews || s.optBoolean("news", false)));
                    }
                }
                categories.add(new Category(c.optString("id", "cat" + i), catName,
                        c.optString("icon", ""), catNews, sites));
            }
        }
        List<HostEntry> hosts = new ArrayList<>();
        JSONArray hs = root.optJSONArray("hosts");
        if (hs != null) {
            for (int i = 0; i < hs.length(); i++) {
                Object o = hs.get(i);
                if (o instanceof String) {
                    hosts.add(new HostEntry(normalize((String) o), false));
                } else if (o instanceof JSONObject) {
                    JSONObject h = (JSONObject) o;
                    String host = h.optString("host", "");
                    if (!host.isEmpty()) {
                        hosts.add(new HostEntry(normalize(host), h.optBoolean("news", false)));
                    }
                }
            }
        }
        return new Catalog(categories, hosts);
    }

    /** Rebuilds the visible categories and the allowed-host set. */
    public synchronized void applyNewsFilter(boolean blockNews) {
        allowedHosts.clear();
        List<Category> visible = new ArrayList<>();
        for (Category c : allCategories) {
            if (blockNews && c.news) continue;
            List<Site> sites = new ArrayList<>();
            for (Site s : c.sites) {
                if (blockNews && s.news) continue;
                sites.add(s);
                allowedHosts.add(s.host);
            }
            if (!sites.isEmpty()) {
                visible.add(new Category(c.id, c.name, c.icon, c.news, sites));
            }
        }
        for (HostEntry h : extraHosts) {
            if (blockNews && h.news) continue;
            allowedHosts.add(h.host);
        }
        visibleCategories = Collections.unmodifiableList(visible);
    }

    @NonNull
    public synchronized List<Category> getCategories() {
        return visibleCategories;
    }

    /** All visible sites, flattened, in display order. */
    @NonNull
    public synchronized List<Site> getAllSites() {
        List<Site> out = new ArrayList<>();
        for (Category c : visibleCategories) out.addAll(c.sites);
        return out;
    }

    /** True if the host (or one of its parent domains) is in the allowed set. */
    public synchronized boolean isHostAllowed(@Nullable String host) {
        return matches(host, allowedHosts);
    }

    public static boolean matches(@Nullable String host, @NonNull Set<String> allowed) {
        if (host == null) return false;
        String h = normalize(host);
        while (true) {
            if (allowed.contains(h)) return true;
            int dot = h.indexOf('.');
            if (dot < 0 || dot == h.length() - 1) return false;
            h = h.substring(dot + 1);
        }
    }

    @NonNull
    public static String normalize(@NonNull String host) {
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    @Nullable
    public static String hostOf(@Nullable String url) {
        if (url == null || url.isEmpty()) return null;
        try {
            String host = new URI(url.trim()).getHost();
            return host == null ? null : normalize(host);
        } catch (Exception e) {
            return null;
        }
    }
}

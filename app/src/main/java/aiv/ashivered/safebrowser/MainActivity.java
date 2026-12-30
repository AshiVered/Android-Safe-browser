package aiv.ashivered.safebrowser;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.text.HtmlCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebResponse;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import aiv.ashivered.safebrowser.catalog.Catalog;
import aiv.ashivered.safebrowser.catalog.CatalogRepository;
import aiv.ashivered.safebrowser.search.LocalCatalogSearch;
import aiv.ashivered.safebrowser.search.SearchResultsAdapter;
import aiv.ashivered.safebrowser.tabs.BrowserTab;
import aiv.ashivered.safebrowser.tabs.TabManager;
import aiv.ashivered.safebrowser.tabs.TabsSheet;
import aiv.ashivered.safebrowser.ui.FaviconLoader;
import aiv.ashivered.safebrowser.ui.TileAdapter;

/**
 * MainActivity – the single-Activity browser built on GeckoView (Mozilla Firefox engine).
 *
 * Responsibilities:
 *  1. Native home screen (categories → sites) built from the server catalog.json.
 *  2. Enforce the domain whitelist (from the same catalog) on every navigation, in every tab.
 *  3. Tabs: each tab owns a GeckoSession; one GeckoView shows the selected tab.
 *  4. Bottom bar: Home, Search (site and category names, on the device), Settings.
 *  5. Handle Android "default browser" intents (ACTION_VIEW with http/https).
 *  6. Block images/videos via an installable GeckoView Web Extension.
 *  7. Show a Terms of Use dialog on the very first launch.
 *  8. Download files via DownloadManager.
 */
public class MainActivity extends AppCompatActivity implements TabManager.Listener {

    // ─── GeckoView singletons ────────────────────────────────────────────────
    /** Singleton GeckoRuntime – must never be created more than once per process. */
    private static GeckoRuntime sRuntime;
    /** Singleton Web Extension that hides images/video (installed when photos=ON). */
    private static WebExtension sMediaBlockerExtension = null;

    private GeckoView geckoView;
    private ProgressBar progressBar;
    private Toolbar toolbar;
    private RecyclerView homeGrid;
    private View searchPanel;
    private EditText searchInput;
    private TextView searchEmpty;
    private BottomNavigationView bottomNav;
    @Nullable private TextView tabCountView;

    private TabManager tabs;
    private TileAdapter homeAdapter;
    private SearchResultsAdapter searchAdapter;
    private FaviconLoader favicons;
    private final Handler main = new Handler(Looper.getMainLooper());

    // ─── Screen state ────────────────────────────────────────────────────────
    /** Category currently opened on the home screen; null = the categories grid. */
    @Nullable private String openCategoryId;
    private boolean searchOpen = false;
    /** Guards the bottom bar listener while we change its selection from code. */
    private boolean syncingBottomNav = false;

    // ─── Catalog / whitelist ─────────────────────────────────────────────────
    private CatalogRepository catalogRepository;
    @Nullable private Catalog catalog;
    private final LocalCatalogSearch localSearch = new LocalCatalogSearch();
    private List<Catalog.Site> searchSites = new ArrayList<>();
    /** URL from an incoming VIEW intent, opened once the whitelist is available. */
    @Nullable private String pendingIncomingUrl;
    private boolean pendingFinishIfBlocked;

    /**
     * Hosts that are ALWAYS allowed regardless of the server whitelist.
     * Includes the app's own resources domain, feedback form, and infrastructure.
     */
    private static final Set<String> HARDCODED_HOSTS = new HashSet<String>() {{
        add("ashivered.github.io"); // catalog JSON + terms pages
        add("docs.google.com");     // feedback form
        add("forms.gle");           // Google Forms short URL
    }};

    private String blockedDomain = "";

    // ─── App preferences ─────────────────────────────────────────────────────
    private SharedPreferences sp;
    private static final String PREFS_NAME = "MyPrefsFile";
    private static final String KEY_ACCEPTED = "acceptedTerms";
    /** Tracks the "news" setting at last load so onResume can detect changes. */
    private boolean wasNoNews = false;

    // ─── Remote resource URLs ────────────────────────────────────────────────
    private static final String URL_CATALOG  = "https://ashivered.github.io/SafeBrowserResources/catalog.json";
    private static final String URL_TERMS    = "https://ashivered.github.io/SafeBrowserResources/terms";
    private static final String URL_FEEDBACK = "https://docs.google.com/forms/d/e/1FAIpQLScrkV2nmeszXD5kdeyIZT1Z4H3XeRx3r2W59Np_bO72Rjwhxw/viewform?usp=header";

    // ─────────────────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        sp = PreferenceManager.getDefaultSharedPreferences(this);
        geckoView = findViewById(R.id.geckoview);
        progressBar = findViewById(R.id.progress_bar);
        homeGrid = findViewById(R.id.home_grid);
        searchPanel = findViewById(R.id.search_panel);
        bottomNav = findViewById(R.id.bottom_nav);
        favicons = FaviconLoader.get(this);
        catalogRepository = new CatalogRepository(this, URL_CATALOG);

        if (sRuntime == null) {
            sRuntime = GeckoRuntime.create(this);
        }
        updateMediaBlocker();

        setupHome();
        setupSearch();
        setupBottomNav();

        tabs = new TabManager(this);
        tabs.add(newTab(), true);

        // Show Terms of Use dialog on very first launch
        SharedPreferences firstRunPrefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!firstRunPrefs.getBoolean(KEY_ACCEPTED, false)) {
            showTermsDialog();
        } else {
            start();
        }
    }

    /** Loads the catalog and opens the incoming URL (if launched as default browser). */
    private void start() {
        wasNoNews = sp.getBoolean("news", false);
        pendingIncomingUrl = getIncomingUrl(getIntent());
        pendingFinishIfBlocked = pendingIncomingUrl != null;
        catalogRepository.load(new CatalogRepository.Listener() {
            @Override
            public void onCatalog(@NonNull Catalog c, boolean fromNetwork) {
                onCatalogLoaded(c);
            }

            @Override
            public void onNetworkError() {
                if (catalog == null) {
                    Toast.makeText(MainActivity.this, R.string.error_loading_list,
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void onCatalogLoaded(@NonNull Catalog c) {
        c.applyNewsFilter(sp.getBoolean("news", false));
        catalog = c;
        localSearch.setCatalog(c);
        if (openCategoryId != null && findCategory(openCategoryId) == null) openCategoryId = null;
        renderHome();
        if (searchOpen) runSearch(searchInput.getText().toString());

        if (pendingIncomingUrl != null) {
            String url = pendingIncomingUrl;
            pendingIncomingUrl = null;
            handleIncomingUrl(url, pendingFinishIfBlocked);
        }
    }

    // ─── Terms of Use dialog ──────────────────────────────────────────────────

    /**
     * Shows the Terms of Use dialog on first launch.
     * Accept  → saves accepted flag, initialises the browser.
     * Decline → closes the app.
     */
    private void showTermsDialog() {
        CharSequence rawHtml = HtmlCompat.fromHtml(
                getString(R.string.terms_of_use_message),
                HtmlCompat.FROM_HTML_MODE_COMPACT);
        SpannableString spannable = new SpannableString(rawHtml);

        final AlertDialog[] dialogHolder = new AlertDialog[1];

        // Make the link open in our browser and move dialog to bottom
        ClickableSpan[] existingSpans = spannable.getSpans(0, spannable.length(), ClickableSpan.class);
        for (ClickableSpan span : existingSpans) {
            int start = spannable.getSpanStart(span);
            int end   = spannable.getSpanEnd(span);
            spannable.removeSpan(span);
            spannable.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    openInCurrentTab(URL_TERMS);

                    if (dialogHolder[0] != null && dialogHolder[0].getWindow() != null) {
                        dialogHolder[0].getWindow().setGravity(android.view.Gravity.BOTTOM);
                        dialogHolder[0].getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                    }
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.terms_of_use_title);
        builder.setCancelable(false);

        TextView messageView = new TextView(this);
        messageView.setText(spannable);
        messageView.setMovementMethod(LinkMovementMethod.getInstance());
        messageView.setTextSize(16);
        int p = dp(16);
        messageView.setPadding(p, p, p, p);
        builder.setView(messageView);

        builder.setPositiveButton(R.string.accept, (dialog, which) -> {
            getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putBoolean(KEY_ACCEPTED, true).apply();
            showHome();
            start();
        });
        builder.setNegativeButton(R.string.decline, (dialog, which) -> finish());

        dialogHolder[0] = builder.create();
        dialogHolder[0].show();
    }

    // ─── Native home screen ───────────────────────────────────────────────────

    private void setupHome() {
        homeAdapter = new TileAdapter(favicons, tile -> {
            if (tile.payload instanceof Catalog.Category) {
                openCategoryId = ((Catalog.Category) tile.payload).id;
                renderHome();
                homeGrid.scrollToPosition(0);
            } else if (tile.payload instanceof Catalog.Site) {
                openInCurrentTab(((Catalog.Site) tile.payload).url);
            }
        }, tile -> {
            if (tile.payload instanceof Catalog.Site) {
                openInNewTab(((Catalog.Site) tile.payload).url);
            }
        });
        homeGrid.setLayoutManager(new GridLayoutManager(this, TileAdapter.spanCountFor(homeGrid)));
        homeGrid.setAdapter(homeAdapter);
    }

    /** Fills the home grid with categories, or with the opened category's sites. */
    private void renderHome() {
        List<TileAdapter.Tile> tiles = new ArrayList<>();
        if (catalog != null) {
            Catalog.Category open = openCategoryId == null ? null : findCategory(openCategoryId);
            if (open == null) {
                openCategoryId = null;
                for (Catalog.Category c : catalog.getCategories()) {
                    tiles.add(new TileAdapter.Tile(c.name, null, c));
                }
            } else {
                for (Catalog.Site s : open.sites) {
                    tiles.add(siteTile(s));
                }
            }
        }
        homeAdapter.submit(tiles);
        updateChrome();
    }

    private TileAdapter.Tile siteTile(Catalog.Site s) {
        return new TileAdapter.Tile(s.name, FaviconLoader.iconUrlFor(s.host, s.icon), s);
    }

    @Nullable
    private Catalog.Category findCategory(@NonNull String id) {
        if (catalog == null) return null;
        for (Catalog.Category c : catalog.getCategories()) if (c.id.equals(id)) return c;
        return null;
    }

    // ─── Search ───────────────────────────────────────────────────────────────

    private void setupSearch() {
        searchInput = searchPanel.findViewById(R.id.search_input);
        searchEmpty = searchPanel.findViewById(R.id.search_empty);
        View clear = searchPanel.findViewById(R.id.search_clear);
        RecyclerView results = searchPanel.findViewById(R.id.search_results);

        searchAdapter = new SearchResultsAdapter(favicons, new SearchResultsAdapter.Actions() {
            @Override
            public void open(@NonNull String url) {
                openInCurrentTab(url);
            }

            @Override
            public void openInNewTab(@NonNull String url) {
                MainActivity.this.openInNewTab(url);
            }
        });
        int span = TileAdapter.spanCountFor(results);
        GridLayoutManager glm = new GridLayoutManager(this, span);
        glm.setSpanSizeLookup(searchAdapter.spanSizeLookup(span));
        results.setLayoutManager(glm);
        results.setAdapter(searchAdapter);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                runSearch(s.toString());
            }
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard(); // results already update while typing
                return true;
            }
            return false;
        });
        clear.setOnClickListener(v -> searchInput.setText(""));
    }

    /** Site names and categories are matched instantly, on the device. */
    private void runSearch(@NonNull String query) {
        localSearch.search(query, (q, sites) -> searchSites = sites);
        renderSearch(query);
    }

    private void renderSearch(@NonNull String query) {
        String q = query.trim();
        searchAdapter.submit(searchSites, getString(R.string.search_sites_header));
        if (q.isEmpty()) {
            searchEmpty.setText(R.string.search_intro);
            searchEmpty.setVisibility(View.VISIBLE);
        } else if (searchSites.isEmpty()) {
            searchEmpty.setText(getString(R.string.search_no_results, q));
            searchEmpty.setVisibility(View.VISIBLE);
        } else {
            searchEmpty.setVisibility(View.GONE);
        }
    }

    private void openSearch() {
        searchOpen = true;
        updateChrome();
        runSearch(searchInput.getText().toString());
        searchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
    }

    private void closeSearch() {
        searchOpen = false;
        hideKeyboard();
        updateChrome();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
    }

    // ─── Bottom bar ───────────────────────────────────────────────────────────

    private void setupBottomNav() {
        bottomNav.setOnItemSelectedListener(item -> {
            if (syncingBottomNav) return true;
            int id = item.getItemId();
            if (id == R.id.nav_home) {
                showHome();
                return true;
            } else if (id == R.id.nav_search) {
                openSearch();
                return true;
            } else if (id == R.id.nav_settings) {
                openSettings();
                return false; // settings is a separate screen; keep the current selection
            }
            return false;
        });
        // Tapping "Home" again while already home goes back to the categories grid
        bottomNav.setOnItemReselectedListener(item -> {
            if (item.getItemId() == R.id.nav_home) showHome();
        });
    }

    /** Shows the categories grid in the current tab (its web page stays in history). */
    private void showHome() {
        searchOpen = false;
        hideKeyboard();
        openCategoryId = null;
        BrowserTab tab = tabs.getCurrent();
        if (tab != null) tab.showingHome = true;
        renderHome();
        homeGrid.scrollToPosition(0);
    }

    /** Syncs visibility of home/search/web, the toolbar, progress bar and bottom bar. */
    private void updateChrome() {
        BrowserTab tab = tabs == null ? null : tabs.getCurrent();
        boolean web = tab != null && !tab.showingHome && !searchOpen;

        geckoView.setVisibility(web ? View.VISIBLE : View.GONE);
        homeGrid.setVisibility(!web && !searchOpen ? View.VISIBLE : View.GONE);
        searchPanel.setVisibility(searchOpen ? View.VISIBLE : View.GONE);
        progressBar.setVisibility(web && tab.progress < 100 ? View.VISIBLE : View.GONE);

        // Toolbar keeps the app name; the subtitle shows where we are
        String subtitle = null;
        if (web) {
            subtitle = Catalog.hostOf(tab.url);
        } else if (!searchOpen && openCategoryId != null) {
            Catalog.Category c = findCategory(openCategoryId);
            if (c != null) subtitle = c.name;
        }
        toolbar.setSubtitle(subtitle);

        int selected = searchOpen ? R.id.nav_search : (web ? 0 : R.id.nav_home);
        syncingBottomNav = true;
        Menu menu = bottomNav.getMenu();
        if (selected == 0) {
            // While a web page is shown no bottom item is "current"
            menu.setGroupCheckable(0, true, false);
            for (int i = 0; i < menu.size(); i++) menu.getItem(i).setChecked(false);
            menu.setGroupCheckable(0, true, true);
        } else {
            menu.findItem(selected).setChecked(true);
        }
        syncingBottomNav = false;

        if (tabCountView != null && tabs != null) {
            tabCountView.setText(String.valueOf(tabs.size()));
        }
    }

    // ─── Tabs ─────────────────────────────────────────────────────────────────

    /** Creates a home tab with an open session. */
    private BrowserTab newTab() {
        GeckoSession session = new GeckoSession();
        BrowserTab tab = new BrowserTab(session);
        attachDelegates(tab);
        session.open(sRuntime);
        return tab;
    }

    private void openInCurrentTab(@NonNull String url) {
        BrowserTab tab = tabs.getCurrent();
        if (tab == null) return;
        if (tab.showingHome) tab.homeCategoryId = searchOpen ? null : openCategoryId;
        searchOpen = false;
        hideKeyboard();
        tab.showingHome = false;
        tab.hasPage = true;
        tab.url = url;
        tab.title = null;
        tab.session.loadUri(url);
        updateChrome();
    }

    private void openInNewTab(@NonNull String url) {
        if (!tabs.canAdd()) {
            Toast.makeText(this, getString(R.string.max_tabs_reached, TabManager.MAX_TABS),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        tabs.add(newTab(), true);
        openInCurrentTab(url);
    }

    private void openNewHomeTab() {
        if (!tabs.canAdd()) {
            Toast.makeText(this, getString(R.string.max_tabs_reached, TabManager.MAX_TABS),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        tabs.add(newTab(), true);
        showHome();
    }

    private void showTabsSheet() {
        new TabsSheet(this, tabs, new TabsSheet.Actions() {
            @Override
            public void onSelect(@NonNull BrowserTab tab) {
                searchOpen = false;
                tabs.select(tab);
                updateChrome();
            }

            @Override
            public void onClose(@NonNull BrowserTab tab) {
                tabs.close(tab);
            }

            @Override
            public void onNewTab() {
                openNewHomeTab();
            }
        }).show();
    }

    @Override
    public void onTabSelected(@NonNull BrowserTab tab, @Nullable BrowserTab previous) {
        if (previous != null) previous.session.setActive(false);
        attachToView(tab, 0);
        tab.session.setActive(true);
        updateChrome();
    }

    /**
     * Shows the tab's session in the GeckoView. A session returned from onNewSession is
     * opened by Gecko right after we return it, so we retry briefly until it is open.
     */
    private void attachToView(@NonNull BrowserTab tab, int attempt) {
        if (tabs.getCurrent() != tab) return;
        if (!tab.session.isOpen()) {
            if (attempt < 20) main.postDelayed(() -> attachToView(tab, attempt + 1), 50);
            return;
        }
        if (geckoView.getSession() != tab.session) {
            geckoView.releaseSession();
            geckoView.setSession(tab.session);
        }
    }

    @Override
    public void onTabClosed(@NonNull BrowserTab tab) {
        if (geckoView.getSession() == tab.session) geckoView.releaseSession();
        tab.session.close();
    }

    @Override
    public void onTabsChanged() {
        if (tabs.size() == 0) {
            tabs.add(newTab(), true); // always keep one tab
            showHome();
            return;
        }
        updateChrome();
    }

    /** Wires a tab's GeckoSession to its state and, when it is the current tab, to the UI. */
    private void attachDelegates(@NonNull BrowserTab tab) {
        GeckoSession session = tab.session;

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(@NonNull GeckoSession s, @NonNull String url) {
                tab.progress = 0;
                if (tab == tabs.getCurrent()) updateChrome();
            }

            @Override
            public void onProgressChange(@NonNull GeckoSession s, int progress) {
                tab.progress = progress;
            }

            @Override
            public void onPageStop(@NonNull GeckoSession s, boolean success) {
                tab.progress = 100;
                if (tab == tabs.getCurrent()) updateChrome();
            }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(@NonNull GeckoSession s, @Nullable String title) {
                tab.title = title;
            }

            @Override
            public void onCloseRequest(@NonNull GeckoSession s) {
                tabs.close(tab); // window.close()
            }

            @Override
            public void onExternalResponse(@NonNull GeckoSession s, @NonNull WebResponse response) {
                String contentDisposition = response.headers.get("Content-Disposition");
                String contentType        = response.headers.get("Content-Type");
                DownloadHelper.download(MainActivity.this, response.uri, contentDisposition, contentType);
            }
        });

        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Nullable
            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(@NonNull GeckoSession s,
                                                          @NonNull LoadRequest request) {
                return isUriAllowed(request.uri) ? GeckoResult.allow() : GeckoResult.deny();
            }

            @Nullable
            @Override
            public GeckoResult<GeckoSession> onNewSession(@NonNull GeckoSession s, @NonNull String uri) {
                // target="_blank" / window.open → new tab
                if (!isUriAllowed(uri)) return null;
                if (!tabs.canAdd()) {
                    // Too many tabs: open the link in the same tab instead
                    main.post(() -> s.loadUri(uri));
                    return null;
                }
                GeckoSession child = new GeckoSession(); // must be returned unopened
                BrowserTab childTab = new BrowserTab(child);
                childTab.showingHome = false;
                childTab.hasPage = true;
                childTab.url = uri;
                attachDelegates(childTab);
                main.post(() -> {
                    searchOpen = false;
                    tabs.add(childTab, true);
                });
                return GeckoResult.fromValue(child);
            }

            @Override
            public void onLocationChange(@NonNull GeckoSession s, @Nullable String url,
                                         @NonNull List<org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission> perms,
                                         @NonNull Boolean hasUserGesture) {
                if (url == null || url.startsWith("about:")) return;
                tab.url = url;
                if (tab == tabs.getCurrent()) updateChrome();
            }

            @Override
            public void onCanGoBack(@NonNull GeckoSession s, boolean canGoBack) {
                tab.canGoBack = canGoBack;
            }

            @Override
            public void onCanGoForward(@NonNull GeckoSession s, boolean canGoForward) {
                tab.canGoForward = canGoForward;
            }
        });
    }

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    /**
     * Called when returning from SettingsActivity.
     * Re-applies the "block news" filter (no refetch needed: the catalog marks news entries)
     * and syncs the media-blocker extension.
     */
    @Override
    protected void onResume() {
        super.onResume();
        sp = PreferenceManager.getDefaultSharedPreferences(this);
        updateMediaBlocker();
        boolean noNews = sp.getBoolean("news", false);
        if (noNews != wasNoNews) {
            wasNoNews = noNews;
            if (catalog != null) catalog.applyNewsFilter(noNews);
            localSearch.setCatalog(catalog);
            showHome();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String url = getIncomingUrl(intent);
        if (url == null) return;
        if (catalog == null) {
            pendingIncomingUrl = url;
            pendingFinishIfBlocked = false;
        } else {
            handleIncomingUrl(url, false);
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation is handled in-place (tabs must survive it); recompute grid columns
        ((GridLayoutManager) homeGrid.getLayoutManager()).setSpanCount(TileAdapter.spanCountFor(homeGrid));
        RecyclerView results = searchPanel.findViewById(R.id.search_results);
        GridLayoutManager glm = (GridLayoutManager) results.getLayoutManager();
        int span = TileAdapter.spanCountFor(results);
        glm.setSpanCount(span);
        glm.setSpanSizeLookup(searchAdapter.spanSizeLookup(span));
    }

    // ─── Media Blocker (GeckoView Web Extension) ──────────────────────────────

    /**
     * Installs or uninstalls the media-blocker extension based on the "photos" setting.
     * Extension files: assets/media_blocker/manifest.json + content.js
     */
    private void updateMediaBlocker() {
        boolean blockMedia = sp.getBoolean("photos", false);
        if (sRuntime == null) return;

        if (blockMedia && sMediaBlockerExtension == null) {
            sRuntime.getWebExtensionController()
                    .installBuiltIn("resource://android/assets/media_blocker/")
                    .then(extension -> {
                        sMediaBlockerExtension = extension;
                        return null;
                    }, e -> {
                        Log.e("MediaBlocker", "Install failed: " + e.getMessage());
                        return null;
                    });
        } else if (!blockMedia && sMediaBlockerExtension != null) {
            sRuntime.getWebExtensionController()
                    .uninstall(sMediaBlockerExtension)
                    .then(unused -> {
                        sMediaBlockerExtension = null;
                        return null;
                    }, e -> {
                        Log.e("MediaBlocker", "Uninstall failed: " + e.getMessage());
                        return null;
                    });
        }
    }

    // ─── Default Browser – incoming URL handling ──────────────────────────────

    /** Returns the URL from an ACTION_VIEW intent, or null if launched normally. */
    @Nullable
    private static String getIncomingUrl(@Nullable Intent intent) {
        if (intent != null
                && Intent.ACTION_VIEW.equals(intent.getAction())
                && intent.getData() != null) {
            return intent.getData().toString();
        }
        return null;
    }

    /**
     * Allowed → opens it (in the current tab on cold start, in a new tab otherwise).
     * Blocked → block toast; on cold start also closes the activity (previous behaviour).
     */
    private void handleIncomingUrl(@NonNull String url, boolean coldStart) {
        if (isUriAllowed(url)) {
            BrowserTab current = tabs.getCurrent();
            if (coldStart || current == null || (current.showingHome && !current.hasPage)) {
                openInCurrentTab(url);
            } else {
                openInNewTab(url);
            }
        } else if (coldStart) {
            finish();
        }
    }

    // ─── 3-dot Overflow Menu ──────────────────────────────────────────────────

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        MenuItem tabsItem = menu.findItem(R.id.menu_tabs);
        View action = tabsItem.getActionView();
        if (action != null) {
            tabCountView = action.findViewById(R.id.tab_count);
            action.setOnClickListener(v -> showTabsSheet());
            updateChrome();
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_tabs) {
            showTabsSheet();
            return true;
        } else if (id == R.id.menu_new_tab) {
            openNewHomeTab();
            return true;
        } else if (id == R.id.menu_feedback) {
            openInCurrentTab(URL_FEEDBACK);
            return true;
        } else if (id == R.id.menu_share) {
            shareApp();
            return true;
        } else if (id == R.id.menu_about) {
            startActivity(new Intent(this, AboutActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** Opens a system share sheet to share the app. */
    private void shareApp() {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("text/plain");
        shareIntent.putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text));
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share)));
    }

    // ─── Settings password gate ───────────────────────────────────────────────

    private void openSettings() {
        if (PasswordUtils.isSettingsLockEnabled(this)) {
            promptForPasswordAndOpenSettings();
        } else {
            startActivity(new Intent(this, SettingsActivity.class));
        }
    }

    /**
     * Shows a password dialog before opening SettingsActivity.
     * Only displayed when lock_settings is enabled in SharedPreferences.
     */
    private void promptForPasswordAndOpenSettings() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(R.string.enter_password_title);
        builder.setMessage(R.string.settings_locked);
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint(R.string.password_hint);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(p, p, p, p);
        input.setLayoutParams(lp);
        container.addView(input);
        builder.setView(container);
        builder.setPositiveButton(R.string.enter, null);
        builder.setNegativeButton(R.string.cancel, (d, w) -> d.cancel());
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (PasswordUtils.checkPassword(this, input.getText().toString())) {
                    dialog.dismiss();
                    startActivity(new Intent(this, SettingsActivity.class));
                } else {
                    input.setError(getString(R.string.incorrect_password));
                }
            });
        });
        dialog.show();
    }

    // ─── Blocking / whitelist ─────────────────────────────────────────────────

    /** Checks a URI against the whitelist; shows the block toast when denied. */
    private boolean isUriAllowed(@NonNull String uriStr) {
        // Always allow internal URIs (javascript:, about:, data:)
        if (uriStr.startsWith("javascript:") || uriStr.startsWith("about:")
                || uriStr.startsWith("data:")) {
            return true;
        }
        String host = Catalog.hostOf(uriStr);
        if (host != null && (Catalog.matches(host, HARDCODED_HOSTS)
                || (catalog != null && catalog.isHostAllowed(host)))) {
            return true;
        }
        blockedDomain = host != null ? host : uriStr;
        runOnUiThread(this::blockString);
        return false;
    }

    /**
     * Shows a toast when a blocked domain is navigated to.
     * If the "show URL" setting is on, the domain name is included in the message.
     */
    public void blockString() {
        boolean showUrl = sp.getBoolean("URL", false);
        if (showUrl && !blockedDomain.isEmpty()) {
            Toast.makeText(this, blockedDomain + " — " + getString(R.string.blocked_page),
                    Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, R.string.blocked_page, Toast.LENGTH_LONG).show();
        }
    }

    // ─── Navigation ───────────────────────────────────────────────────────────

    /**
     * Back: search → close it; web page → history, then home; category → categories;
     * categories grid → exit (as before).
     */
    @Override
    public void onBackPressed() {
        BrowserTab tab = tabs.getCurrent();
        if (searchOpen) {
            closeSearch();
        } else if (tab != null && !tab.showingHome) {
            if (tab.canGoBack) {
                tab.session.goBack();
            } else {
                // Back to where the page was opened from, like the old web home page
                tab.showingHome = true;
                openCategoryId = tab.homeCategoryId;
                renderHome();
            }
        } else if (openCategoryId != null) {
            openCategoryId = null;
            renderHome();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}

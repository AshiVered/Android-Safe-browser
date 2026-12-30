package aiv.ashivered.safebrowser.tabs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.mozilla.geckoview.GeckoSession;

/** One browser tab: a GeckoSession plus the UI state we show for it. */
public final class BrowserTab {

    private static long nextId = 1;

    public final long id = nextId++;
    @NonNull public final GeckoSession session;

    /** True while the tab shows our native home screen instead of a web page. */
    public boolean showingHome = true;
    /** Category the page was opened from; "back" returns to it. Null = categories grid. */
    @Nullable public String homeCategoryId;
    /** True once any page was loaded in this tab (so "back" from home can return to it). */
    public boolean hasPage = false;
    @Nullable public String url;
    @Nullable public String title;
    public boolean canGoBack;
    public boolean canGoForward;
    public int progress = 100;

    public BrowserTab(@NonNull GeckoSession session) {
        this.session = session;
    }
}

package aiv.ashivered.safebrowser.tabs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Ordered list of tabs + which one is selected. Owns no UI; the Activity listens. */
public final class TabManager {

    public static final int MAX_TABS = 10;

    public interface Listener {
        void onTabSelected(@NonNull BrowserTab tab, @Nullable BrowserTab previous);

        void onTabClosed(@NonNull BrowserTab tab);

        void onTabsChanged();
    }

    private final List<BrowserTab> tabs = new ArrayList<>();
    private int current = -1;
    private final Listener listener;

    public TabManager(@NonNull Listener listener) {
        this.listener = listener;
    }

    public boolean canAdd() {
        return tabs.size() < MAX_TABS;
    }

    public void add(@NonNull BrowserTab tab, boolean select) {
        int insertAt = current < 0 ? tabs.size() : current + 1;
        tabs.add(insertAt, tab);
        // Inserting right after the current tab never shifts the current index.
        if (select || current < 0) select(insertAt);
        listener.onTabsChanged();
    }

    public void select(int index) {
        if (index < 0 || index >= tabs.size()) return;
        BrowserTab previous = current >= 0 && current < tabs.size() ? tabs.get(current) : null;
        current = index;
        BrowserTab now = tabs.get(index);
        if (now != previous) listener.onTabSelected(now, previous);
    }

    public void select(@NonNull BrowserTab tab) {
        select(tabs.indexOf(tab));
    }

    public void close(@NonNull BrowserTab tab) {
        int idx = tabs.indexOf(tab);
        if (idx < 0) return;
        boolean wasCurrent = idx == current;
        tabs.remove(idx);
        listener.onTabClosed(tab);
        if (tabs.isEmpty()) {
            current = -1;
        } else if (wasCurrent) {
            current = -1;
            select(Math.min(idx, tabs.size() - 1));
        } else if (idx < current) {
            current--;
        }
        listener.onTabsChanged();
    }

    @Nullable
    public BrowserTab getCurrent() {
        return current >= 0 && current < tabs.size() ? tabs.get(current) : null;
    }

    @NonNull
    public List<BrowserTab> getTabs() {
        return Collections.unmodifiableList(tabs);
    }

    public int size() {
        return tabs.size();
    }

    @Nullable
    public BrowserTab findBySession(@NonNull Object session) {
        for (BrowserTab t : tabs) if (t.session == session) return t;
        return null;
    }
}

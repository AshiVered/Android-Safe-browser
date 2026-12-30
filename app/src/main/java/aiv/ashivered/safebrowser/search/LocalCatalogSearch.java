package aiv.ashivered.safebrowser.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import aiv.ashivered.safebrowser.catalog.Catalog;

/** Instant, offline search over the catalog: site name, category name and host. */
public final class LocalCatalogSearch implements SearchProvider {

    @Nullable private Catalog catalog;

    public void setCatalog(@Nullable Catalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public void search(@NonNull String query, @NonNull Callback callback) {
        String q = fold(query);
        List<Catalog.Site> nameHits = new ArrayList<>();
        List<Catalog.Site> otherHits = new ArrayList<>();
        if (catalog != null && !q.isEmpty()) {
            for (Catalog.Site s : catalog.getAllSites()) {
                if (fold(s.name).contains(q)) {
                    nameHits.add(s);              // name matches rank first
                } else if (fold(s.categoryName).contains(q) || s.host.contains(q)) {
                    otherHits.add(s);
                }
            }
        }
        nameHits.addAll(otherHits);
        callback.onResults(query, nameHits);
    }

    static String fold(String s) {
        return HebrewText.fold(s);
    }
}

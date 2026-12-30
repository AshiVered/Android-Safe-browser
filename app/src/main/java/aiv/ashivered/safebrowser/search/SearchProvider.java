package aiv.ashivered.safebrowser.search;

import androidx.annotation.NonNull;

import java.util.List;

import aiv.ashivered.safebrowser.catalog.Catalog;

/**
 * Pluggable search backend. Today: {@link LocalCatalogSearch} (names/categories/hosts).
 */
public interface SearchProvider {

    interface Callback {
        /** Always delivered on the main thread. */
        void onResults(@NonNull String query, @NonNull List<Catalog.Site> results);
    }

    void search(@NonNull String query, @NonNull Callback callback);
}

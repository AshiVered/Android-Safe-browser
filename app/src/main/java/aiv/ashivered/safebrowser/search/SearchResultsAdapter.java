package aiv.ashivered.safebrowser.search;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import aiv.ashivered.safebrowser.R;
import aiv.ashivered.safebrowser.catalog.Catalog;
import aiv.ashivered.safebrowser.ui.FaviconLoader;

/** Search screen list: a header, then the matching sites as home-style tiles. */
public final class SearchResultsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Actions {
        void open(@NonNull String url);

        void openInNewTab(@NonNull String url);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SITE = 1;

    private final List<Object> items = new ArrayList<>();
    private final FaviconLoader favicons;
    private final Actions actions;

    public SearchResultsAdapter(@NonNull FaviconLoader favicons, @NonNull Actions actions) {
        this.favicons = favicons;
        this.actions = actions;
    }

    /** {@code sitesHeader} is shown above the sites; pass null to omit it. */
    @SuppressLint("NotifyDataSetChanged")
    public void submit(@NonNull List<Catalog.Site> sites, String sitesHeader) {
        items.clear();
        if (!sites.isEmpty() && sitesHeader != null) items.add(sitesHeader);
        items.addAll(sites);
        notifyDataSetChanged();
    }

    public GridLayoutManager.SpanSizeLookup spanSizeLookup(int spanCount) {
        return new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return getItemViewType(position) == TYPE_SITE ? 1 : spanCount;
            }
        };
    }

    @Override
    public int getItemViewType(int position) {
        Object o = items.get(position);
        return items.get(position) instanceof Catalog.Site ? TYPE_SITE : TYPE_HEADER;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        int layout = viewType == TYPE_SITE ? R.layout.item_tile : R.layout.item_search_header;
        return new RecyclerView.ViewHolder(inf.inflate(layout, parent, false)) { };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
        Object o = items.get(position);
        View v = h.itemView;
        if (o instanceof Catalog.Site) {
            Catalog.Site s = (Catalog.Site) o;
            ((TextView) v.findViewById(R.id.tile_title)).setText(s.name);
            favicons.load(FaviconLoader.iconUrlFor(s.host, s.icon), v.findViewById(R.id.tile_icon), null);
            bindClicks(v, s.url);
        } else {
            ((TextView) v).setText((String) o);
        }
    }

    private void bindClicks(View v, String url) {
        v.setOnClickListener(x -> actions.open(url));
        v.setOnLongClickListener(x -> {
            actions.openInNewTab(url);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return items.size();
    }
}

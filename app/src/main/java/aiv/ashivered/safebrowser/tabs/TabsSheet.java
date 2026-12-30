package aiv.ashivered.safebrowser.tabs;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.card.MaterialCardView;

import aiv.ashivered.safebrowser.R;
import aiv.ashivered.safebrowser.catalog.Catalog;
import aiv.ashivered.safebrowser.ui.FaviconLoader;

/** Bottom sheet listing open tabs: tap to switch, X to close, "New tab" button. */
public final class TabsSheet {

    public interface Actions {
        void onSelect(@NonNull BrowserTab tab);

        void onClose(@NonNull BrowserTab tab);

        void onNewTab();
    }

    private final BottomSheetDialog dialog;
    private final TabManager tabs;
    private final Adapter adapter = new Adapter();
    private final TextView title;
    private final Actions actions;
    private final FaviconLoader favicons;

    public TabsSheet(@NonNull Context context, @NonNull TabManager tabs, @NonNull Actions actions) {
        this.tabs = tabs;
        this.actions = actions;
        this.favicons = FaviconLoader.get(context);
        dialog = new BottomSheetDialog(context);
        View root = LayoutInflater.from(context).inflate(R.layout.sheet_tabs, null, false);
        title = root.findViewById(R.id.tabs_title);
        RecyclerView list = root.findViewById(R.id.tabs_list);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter);
        root.findViewById(R.id.tabs_new).setOnClickListener(v -> {
            dialog.dismiss();
            actions.onNewTab();
        });
        dialog.setContentView(root);
        refresh();
    }

    public void show() {
        dialog.show();
    }

    @SuppressLint("NotifyDataSetChanged")
    private void refresh() {
        title.setText(title.getContext().getString(R.string.tabs_title, tabs.size()));
        adapter.notifyDataSetChanged();
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_tab, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            BrowserTab tab = tabs.getTabs().get(position);
            Context c = h.itemView.getContext();
            boolean home = tab.showingHome || tab.url == null;
            String host = home ? null : Catalog.hostOf(tab.url);
            h.title.setText(home ? c.getString(R.string.home_tab_title)
                    : (tab.title != null && !tab.title.isEmpty() ? tab.title : host));
            h.url.setText(home ? "" : host);
            h.url.setVisibility(home ? View.GONE : View.VISIBLE);
            if (host != null) {
                favicons.load(FaviconLoader.iconUrlFor(host, null), h.icon, null);
            } else {
                h.icon.setTag(null);
                h.icon.setImageResource(R.drawable.ic_home);
                h.icon.setVisibility(View.VISIBLE);
            }
            // The selected tab uses the legacy ":hover" colour
            ((MaterialCardView) h.itemView).setCardBackgroundColor(c.getColor(
                    tab == tabs.getCurrent() ? R.color.tile_background_pressed : R.color.tile_background));
            h.itemView.setOnClickListener(v -> {
                dialog.dismiss();
                actions.onSelect(tab);
            });
            h.close.setOnClickListener(v -> {
                actions.onClose(tab);
                if (tabs.size() <= 1 && tabs.getCurrent() != null && tabs.getCurrent().showingHome) {
                    dialog.dismiss();
                } else {
                    refresh();
                }
            });
        }

        @Override
        public int getItemCount() {
            return tabs.size();
        }
    }

    private static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;
        final TextView url;
        final View close;

        Holder(View v) {
            super(v);
            icon = v.findViewById(R.id.tab_icon);
            title = v.findViewById(R.id.tab_title);
            url = v.findViewById(R.id.tab_url);
            close = v.findViewById(R.id.tab_close);
        }
    }
}

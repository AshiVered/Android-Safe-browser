package aiv.ashivered.safebrowser.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import aiv.ashivered.safebrowser.R;

/** Grid of legacy-style ".grid-item" tiles. A tile may carry a favicon above its title. */
public final class TileAdapter extends RecyclerView.Adapter<TileAdapter.Holder> {

    public static final class Tile {
        public final String title;
        @Nullable public final String iconUrl;
        public final Object payload;

        public Tile(String title, @Nullable String iconUrl, Object payload) {
            this.title = title;
            this.iconUrl = iconUrl;
            this.payload = payload;
        }
    }

    public interface OnTileClick {
        void onClick(@NonNull Tile tile);
    }

    private final List<Tile> tiles = new ArrayList<>();
    private final OnTileClick onClick;
    @Nullable private final OnTileClick onLongClick;
    private final FaviconLoader favicons;

    public TileAdapter(@NonNull FaviconLoader favicons, @NonNull OnTileClick onClick,
                       @Nullable OnTileClick onLongClick) {
        this.favicons = favicons;
        this.onClick = onClick;
        this.onLongClick = onLongClick;
    }

    @SuppressWarnings("NotifyDataSetChanged")
    public void submit(@NonNull List<Tile> newTiles) {
        tiles.clear();
        tiles.addAll(newTiles);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_tile, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Tile t = tiles.get(position);
        h.title.setText(t.title);
        if (t.iconUrl != null) {
            favicons.load(t.iconUrl, h.icon, null); // stays INVISIBLE (space reserved) until loaded
        } else {
            h.icon.setTag(null);
            h.icon.setVisibility(View.GONE);         // category tiles: text only, like the web page
        }
        h.itemView.setOnClickListener(v -> onClick.onClick(t));
        if (onLongClick != null) {
            h.itemView.setOnLongClickListener(v -> {
                onLongClick.onClick(t);
                return true;
            });
        }
    }

    @Override
    public int getItemCount() {
        return tiles.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView title;

        Holder(View v) {
            super(v);
            icon = v.findViewById(R.id.tile_icon);
            title = v.findViewById(R.id.tile_title);
        }
    }

    /** CSS "repeat(auto-fit, minmax(150px, 1fr))" with 20px padding and gap. */
    public static int spanCountFor(@NonNull View container) {
        float density = container.getResources().getDisplayMetrics().density;
        int widthDp = (int) (container.getResources().getDisplayMetrics().widthPixels / density);
        int columns = (widthDp - 20 * 2 + 20) / (150 + 20);
        return Math.max(1, columns);
    }
}

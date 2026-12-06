package it.tugaia56.obsidian.tiles;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.Toast;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.utils.EmojiDrawable;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
import it.tugaia56.obsidian.utils.QsFolderIcons;
import it.tugaia56.obsidian.utils.QsFolders;

/**
 * Riquadro "cartella" della tendina: si aggiunge con la matita come ogni riquadro. Il tocco lo prende il modulo dentro
 * SystemUI (QsFolderMod), che apre la finestrella con i riquadri scelti; qui restano solo nome e aspetto.
 */
public abstract class FolderTileService extends TileService {

    protected abstract int index();

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        String name = "";
        try {
            name = ObsidianPrefs.getString(QsFolders.nameKey(index()), "");
        } catch (Throwable ignored) {}
        tile.setLabel(name.isEmpty() ? getString(QsFolders.defaultName(index())) : name);
        tile.setIcon(icon());
        tile.setState(Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    /** Simbolo scelto o mini icone del contenuto; i quattro pallini se la cartella e' vuota. */
    private Icon icon() {
        try {
            String symbol = ObsidianPrefs.getString(QsFolders.iconKey(index()), "");
            Bitmap bitmap = symbol.isEmpty() ? null : QsFolderIcons.symbol(symbol, 96);
            if (symbol.startsWith(QsFolders.EMOJI)) {
                EmojiDrawable emoji = new EmojiDrawable(symbol.substring(QsFolders.EMOJI.length()), 96);
                bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
                emoji.setBounds(0, 0, 96, 96);
                emoji.draw(new Canvas(bitmap));
            }
            if (bitmap == null) bitmap = QsFolderIcons.mini(this, QsFolders.split(ObsidianPrefs.getString(QsFolders.tilesKey(index()), "")), 96);
            if (bitmap != null) return Icon.createWithBitmap(bitmap);
        } catch (Throwable t) {
            Log.w("Oxydian", "folder icon", t);
        }
        return Icon.createWithResource(this, R.drawable.ic_qs_folder);
    }

    @Override
    public void onClick() {
        super.onClick();
        // si arriva qui solo se il modulo non e' attivo in SystemUI
        Toast.makeText(this, R.string.qs_folder_needs_module, Toast.LENGTH_LONG).show();
    }

    public static final class One extends FolderTileService {
        @Override protected int index() { return 1; }
    }

    public static final class Two extends FolderTileService {
        @Override protected int index() { return 2; }
    }

    public static final class Three extends FolderTileService {
        @Override protected int index() { return 3; }
    }

    public static final class Four extends FolderTileService {
        @Override protected int index() { return 4; }
    }

    public static final class Five extends FolderTileService {
        @Override protected int index() { return 5; }
    }

    public static final class Six extends FolderTileService {
        @Override protected int index() { return 6; }
    }

    public static final class Seven extends FolderTileService {
        @Override protected int index() { return 7; }
    }

    public static final class Eight extends FolderTileService {
        @Override protected int index() { return 8; }
    }
}

package it.tugaia56.obsidian.tiles;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.utils.ObsidianPrefs;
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
        tile.setState(Tile.STATE_INACTIVE);
        tile.updateTile();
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
}

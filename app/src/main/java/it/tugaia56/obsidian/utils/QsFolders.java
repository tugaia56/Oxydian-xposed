package it.tugaia56.obsidian.utils;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;

/**
 * Cartelle della tendina: chiavi e riquadri sceglibili, usati sia dalla pagina del modulo sia da SystemUI
 * (qui niente ObsidianPrefs: la classe deve poter essere caricata anche dentro SystemUI).
 */
public final class QsFolders {

    public static final int COUNT = 4;

    /** Riquadri di sistema sceglibili: nome interno di SystemUI e scritta da mostrare, nello stesso ordine. */
    public static final String[] SPECS = {
            "wifi", "cell", "bt", "flashlight", "nfc", "location", "hotspot", "airplane", "dnd", "rotation",
            "darkmode", "screenshot", "screenrecord", "lockscreen", "calculator", "qr_code_scanner", "wallet",
            "controls", "shutdown"
    };

    public static final int[] LABELS = {
            R.string.qs_folder_t_wifi, R.string.qs_folder_t_cell, R.string.qs_folder_t_bt,
            R.string.qs_folder_t_flashlight, R.string.qs_folder_t_nfc, R.string.qs_folder_t_location,
            R.string.qs_folder_t_hotspot, R.string.qs_folder_t_airplane, R.string.qs_folder_t_dnd,
            R.string.qs_folder_t_rotation, R.string.qs_folder_t_darkmode, R.string.qs_folder_t_screenshot,
            R.string.qs_folder_t_screenrecord, R.string.qs_folder_t_lockscreen, R.string.qs_folder_t_calculator,
            R.string.qs_folder_t_qr, R.string.qs_folder_t_wallet, R.string.qs_folder_t_controls,
            R.string.qs_folder_t_shutdown
    };

    /** Richiesta "aggiungi la cartella alla tendina", dal modulo a SystemUI (QsFolderMod). */
    public static final String ACTION_ADD = "it.tugaia56.obsidian.ADD_FOLDER_TILE";
    public static final String EXTRA_INDEX = "index";
    public static final int ADD_NO_ANSWER = 0, ADDED = 1, ALREADY_THERE = 2;

    /** Interruttore "togli dalla tendina i riquadri che stanno in una cartella". */
    public static final String HIDE_KEY = "qs_folder_hide";
    /** Nel riquadro grande: le mini icone del contenuto al posto del nome. */
    public static final String BIG_ICONS_KEY = "qs_folder_big_icons";

    private static final String[] SERVICES = {"One", "Two", "Three", "Four"};

    /** Nome completo del riquadro della cartella (classe di FolderTileService). */
    public static String service(int index) {
        return "it.tugaia56.obsidian.tiles.FolderTileService$" + SERVICES[index - 1];
    }

    /** Davanti all'emoji nella scelta dell'icona ("emoji:..."). */
    public static final String EMOJI = "emoji:";

    /** La parola mostrata accanto a un simbolo di QsFolderIcons. */
    public static int symbolName(String key) {
        switch (key) {
            case "home": return R.string.qs_symbol_home;
            case "car": return R.string.qs_symbol_car;
            case "work": return R.string.qs_symbol_work;
            case "star": return R.string.qs_symbol_star;
            case "heart": return R.string.qs_symbol_heart;
            case "music": return R.string.qs_symbol_music;
            case "moon": return R.string.qs_symbol_moon;
            case "bolt": return R.string.qs_symbol_bolt;
            case "net": return R.string.qs_symbol_net;
            case "tools": return R.string.qs_symbol_tools;
            case "shield": return R.string.qs_symbol_shield;
            case "phone": return R.string.qs_symbol_phone;
            default: return R.string.qs_symbol_extra;
        }
    }

    private static final int[] DEFAULT_NAMES = {
            R.string.qs_tile_folder1, R.string.qs_tile_folder2, R.string.qs_tile_folder3, R.string.qs_tile_folder4
    };

    private QsFolders() {}

    /** @param index da 1 a {@link #COUNT} */
    public static String nameKey(int index) {
        return "qs_folder" + index + "_name";
    }

    public static String tilesKey(int index) {
        return "qs_folder" + index + "_tiles";
    }

    /** Vuoto = mini icone dei riquadri contenuti, altrimenti il nome di un simbolo di QsFolderIcons. */
    public static String iconKey(int index) {
        return "qs_folder" + index + "_icon";
    }

    /** "Cartella 1"... quando non e' stato scelto un nome. */
    public static int defaultName(int index) {
        return DEFAULT_NAMES[index - 1];
    }

    /** L'elenco salvato (separato da virgole), nell'ordine in cui i riquadri sono stati spuntati. */
    public static List<String> split(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw.split(",")) {
            if (!s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }
}

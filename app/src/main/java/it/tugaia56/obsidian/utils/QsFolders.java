package it.tugaia56.obsidian.utils;

import java.util.ArrayList;
import java.util.List;

import it.tugaia56.obsidian.R;

/**
 * Cartelle della tendina: chiavi e riquadri sceglibili, usati sia dalla pagina del modulo sia da SystemUI
 * (qui niente ObsidianPrefs: la classe deve poter essere caricata anche dentro SystemUI).
 */
public final class QsFolders {

    public static final int COUNT = 8;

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

    /** Al posto del riquadro musica due cartelle grandi (la 1 e la 2): affiancate, oppure una sopra l'altra. */
    public static final String MEDIA_KEY = "qs_folder_media";
    public static final String MEDIA_STACK_KEY = "qs_folder_media_stack";
    /** Le due cartelle grandi al posto della musica: numero da 1 a {@link #COUNT} (salvato come testo). */
    public static final String MEDIA_FIRST_KEY = "qs_folder_media_first";
    public static final String MEDIA_SECOND_KEY = "qs_folder_media_second";

    /** @param slot 0 = prima (sinistra o sopra), 1 = seconda */
    public static int mediaFolder(android.content.SharedPreferences prefs, int slot) {
        try {
            int n = Integer.parseInt(prefs.getString(slot == 0 ? MEDIA_FIRST_KEY : MEDIA_SECOND_KEY, String.valueOf(slot + 1)));
            return n >= 1 && n <= COUNT ? n : slot + 1;
        } catch (RuntimeException e) {
            return slot + 1;
        }
    }

    private static final String[] SERVICES = {"One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"};

    /** Nome completo del riquadro della cartella (classe di FolderTileService). */
    public static String service(int index) {
        return "it.tugaia56.obsidian.tiles.FolderTileService$" + SERVICES[index - 1];
    }

    /**
     * Le cartelle che stanno gia' grandi al posto della musica non si possono aggiungere anche come riquadri piccoli:
     * il loro servizio esce dall'elenco dei riquadri disponibili (le altre cartelle restano). Con l'interruttore spento
     * tornano tutte.
     */
    public static void syncMediaTiles(android.content.Context context, android.content.SharedPreferences prefs) {
        boolean media = prefs.getBoolean(MEDIA_KEY, false);
        android.content.pm.PackageManager pm = context.getPackageManager();
        for (int i = 1; i <= COUNT; i++) {
            boolean big = media && (i == mediaFolder(prefs, 0) || i == mediaFolder(prefs, 1));
            android.content.ComponentName name = new android.content.ComponentName(context.getPackageName(), service(i));
            int wanted = big ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT;
            try {
                if (pm.getComponentEnabledSetting(name) != wanted) {
                    pm.setComponentEnabledSetting(name, wanted, android.content.pm.PackageManager.DONT_KILL_APP);
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** I riquadri Luminosita' e Volume hanno senso solo nella tendina di OxygenOS: si accendono solo la'. */
    public static void syncSliderTiles(android.content.Context context, boolean oxygenOs) {
        android.content.pm.PackageManager pm = context.getPackageManager();
        for (String name : new String[]{"Brightness", "Volume"}) {
            android.content.ComponentName component = new android.content.ComponentName(
                    context.getPackageName(), "it.tugaia56.obsidian.tiles.SliderTileService$" + name);
            int wanted = oxygenOs ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            try {
                if (pm.getComponentEnabledSetting(component) != wanted) {
                    pm.setComponentEnabledSetting(component, wanted, android.content.pm.PackageManager.DONT_KILL_APP);
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Nella tendina resta il riquadro dello stile scelto in Menu' accensione (Lista o Riquadri); con lo stile spento si vedono tutti e due. */
    public static void syncRebootTiles(android.content.Context context) {
        android.content.pm.PackageManager pm = context.getPackageManager();
        boolean on = it.tugaia56.obsidian.utils.ObsidianPrefs.getBoolean("show_advanced_reboot", false);
        boolean grid = it.tugaia56.obsidian.utils.ObsidianPrefs.getBoolean("advanced_reboot_grid_style", false);
        String[] names = {"RebootTileService", "RebootListTileService"};
        boolean[] show = {!on || grid, !on || !grid};
        for (int i = 0; i < names.length; i++) {
            android.content.ComponentName component = new android.content.ComponentName(
                    context.getPackageName(), "it.tugaia56.obsidian.tiles." + names[i]);
            int wanted = show[i] ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                    : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
            try {
                if (pm.getComponentEnabledSetting(component) != wanted) {
                    pm.setComponentEnabledSetting(component, wanted, android.content.pm.PackageManager.DONT_KILL_APP);
                }
            } catch (RuntimeException ignored) {
            }
        }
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
            R.string.qs_tile_folder1, R.string.qs_tile_folder2, R.string.qs_tile_folder3, R.string.qs_tile_folder4,
            R.string.qs_tile_folder5, R.string.qs_tile_folder6, R.string.qs_tile_folder7, R.string.qs_tile_folder8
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

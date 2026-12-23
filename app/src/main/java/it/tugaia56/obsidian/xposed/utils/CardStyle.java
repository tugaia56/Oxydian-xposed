package it.tugaia56.obsidian.xposed.utils;

import android.content.Context;
import android.content.res.Resources;
import android.provider.Settings;

/**
 * Stile delle card, scelta unica per tutte le app (la stessa di Oxydian Theme): con bordo accento, oppure senza bordo in tre
 * tinte.
 */
public final class CardStyle {

    /** 0 = card col bordo; 1, 2, 3 = senza bordo, scuro / medio / chiaro. */
    public static final String KEY = "oxy_card_borderless";

    private static final String[] FILLS = {"button_material_dark", "holo_light_primary_dark", "holo_primary_dark"};

    private CardStyle() {}

    public static int mode(Context context) {
        try {
            int mode = Settings.Global.getInt(context.getContentResolver(), KEY, 0);
            return mode < 0 || mode > FILLS.length ? 0 : mode;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static boolean borderless(Context context) { return mode(context) > 0; }

    /** Colore (opaco) delle card senza bordo, preso dalle risorse dell'app (con gli overlay del Theme). */
    public static int fill(Context context) {
        String name = FILLS[Math.max(1, mode(context)) - 1];
        try {
            int id = Resources.getSystem().getIdentifier(name, "color", "android");
            return context.getResources().getColor(id, null) | 0xFF000000;
        } catch (Throwable t) {
            return 0xFF242832;
        }
    }
}

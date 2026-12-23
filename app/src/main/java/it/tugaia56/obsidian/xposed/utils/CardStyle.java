package it.tugaia56.obsidian.xposed.utils;

import android.content.Context;
import android.provider.Settings;

/**
 * Scelta unica per tutte le app: card col bordo accento (sfondo del Theme) oppure card senza bordo (button_material_dark).
 * E' un valore di sistema, cosi' il Theme lo scrive e ogni app agganciata dal modulo lo legge senza permessi.
 */
public final class CardStyle {

    /** 1 = card senza bordo; assente o 0 = card col bordo. */
    public static final String KEY = "oxy_card_borderless";

    private CardStyle() {}

    public static boolean borderless(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), KEY, 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }
}

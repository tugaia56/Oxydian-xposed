package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;
import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllMethods;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.utils.AccentUtil;
import it.tugaia56.obsidian.xposed.utils.GradientBorder;

/**
 * Pannello "Aggiungi componenti" dell'editor della schermata di blocco di ColorOS: e' un plugin
 * (com.oplus.keyguard.style.widgets) caricato dentro l'app Sfondi. Sfondo del tema, e riquadri e righe
 * come le card con bordo accento. Vale solo col tema applicato e in modalita' scura, come le altre card.
 */
public class LockWidgetPanelMod extends XposedMods {

    private static final String IDS = "com.oplus.keyguard.style.widgets:id/";

    private boolean mThemeApplied;

    public LockWidgetPanelMod(Context context) { super(context); }

    @Override
    public void updatePrefs(String... key) {
        if (Xprefs != null) mThemeApplied = Xprefs.getBoolean("settings_theme_applied", false);
    }

    @Override
    public boolean listensTo(String packageName) { return LockRedOneMod.WALLPAPERS.equals(packageName); }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!listensTo(lp.packageName)) return;
        hookAllMethods(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                View view = (View) p.thisObject;
                if (!mThemeApplied || view.getId() == View.NO_ID || !isNight(view)) return;
                String name;
                try { name = view.getResources().getResourceName(view.getId()); }
                catch (Throwable unnamed) { return; }
                if (name == null || !name.startsWith(IDS)) return;
                // dopo il montaggio: il pannello rimette i suoi sfondi mentre si apre
                switch (name.substring(IDS.length())) {
                    case "design_bottom_sheet", "coui_panel_content_layout" -> view.post(() -> panel(view));
                    case "card_item_view" -> view.post(() -> tile(view));
                    case "group_title" -> view.post(() -> row(view));
                    default -> { }
                }
            }
        });
    }

    private static boolean isNight(View v) {
        return (v.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static float dp(View v, float value) { return value * v.getResources().getDisplayMetrics().density; }

    /** Lo "sfondo oxyt": quello scuro di sistema, che il Theme puo' cambiare. */
    private int background() { return mContext.getColor(android.R.color.system_background_dark); }

    private GradientDrawable card(View v, int fill, float radiusDp) {
        GradientDrawable card = new GradientDrawable();
        card.setColor(fill);
        card.setCornerRadius(dp(v, radiusDp));
        GradientBorder.setStroke(card, Math.round(dp(v, 1.5f)), AccentUtil.systemAccent());
        return card;
    }

    private void panel(View view) {
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(background() | 0xFF000000);
        float r = dp(view, 28);
        sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        keepPadding(view, sheet);
    }

    private void tile(View view) {
        view.setForeground(card(view, Color.TRANSPARENT, 18));
    }

    private void row(View title) {
        if (!(title.getParent() instanceof View row)) return;
        Drawable card = new InsetDrawable(card(row, background() | 0xFF000000, 18), 0, Math.round(dp(row, 3)), 0, Math.round(dp(row, 3)));
        keepPadding(row, card);
    }

    private static void keepPadding(View v, Drawable background) {
        int left = v.getPaddingLeft(), top = v.getPaddingTop(), right = v.getPaddingRight(), bottom = v.getPaddingBottom();
        v.setBackground(background);
        v.setPadding(left, top, right, bottom);
    }
}

package it.tugaia56.obsidian.xposed.hooks.contacts;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.view.View;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Sincronizzazione contatti (com.lb.contacts_sync): il riquadro della pubblicita' e' bianco, con le scritte gia' chiare
 * (illeggibili). Prende lo sfondo del Theme con il bordo accento. La pubblicita' resta al suo posto: si cambia solo il
 * colore del riquadro.
 */
public class ContactsSyncAdMod extends XposedMods {

    public static final String PKG = "com.lb.contacts_sync";

    public ContactsSyncAdMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    private static int color(Resources r, String name, int fallback) {
        int id = r.getIdentifier(name, "color", "android");
        return id != 0 ? r.getColor(id, null) : fallback;
    }

    private static void style(View card) {
        Resources r = card.getResources();
        int background = color(r, "background_dark", it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground());
        int accent = color(r, "accent_material_dark", 0xFF908DFF);
        try {
            XposedHelpers.callMethod(card, "setCardBackgroundColor", ColorStateList.valueOf(background));
            XposedHelpers.callMethod(card, "setStrokeColor", accent);
            XposedHelpers.callMethod(card, "setStrokeWidth", Math.round(1.5f * r.getDisplayMetrics().density));
        } catch (Throwable t) {
            card.setBackgroundColor(background);
            XposedBridge.log("[ Obsidian ] ContactsSyncAdMod: " + t);
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    View v = (View) param.thisObject;
                    int id = v.getId();
                    if (id == View.NO_ID) return;
                    Resources r = v.getResources();
                    boolean card = false;
                    // i vari riquadri della zona pubblicita': annunci propri, nativi, banner, attesa e "senza pubblicita'"
                    for (String name : new String[]{"houseAdViewContainer", "nativeAdViewContainer", "bannerAdViewContainer",
                            "loaderContainer", "fragment_ad__noAdsContainer"}) {
                        card |= id == r.getIdentifier(name, "id", PKG);
                    }
                    if (!card) return;
                    style(v);
                    v.post(() -> style(v));   // l'app lo ricolora dopo averlo riempito
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] ContactsSyncAdMod: " + t);
                }
            }
        });
        XposedBridge.log("[ Obsidian ] ContactsSyncAdMod: hooks installed in " + PKG);
    }
}

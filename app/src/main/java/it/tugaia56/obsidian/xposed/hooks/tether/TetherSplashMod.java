package it.tugaia56.obsidian.xposed.hooks.tether;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;
import android.view.ViewParent;
import android.widget.TextView;

import java.io.InputStream;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.ResourceManager;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * TP-Link Tether: il disegno chiaro della casa nella schermata di avvio sta in un pezzo separato dell'app (split), che un
 * overlay non puo' sostituire. Qui si mette lo sfondo del Theme con la stessa casa disegnata leggera, e la scritta bianca.
 */
public class TetherSplashMod extends XposedMods {

    public static final String PKG = "com.tplink.tether";
    private static final String OWN_PACKAGE = "it.tugaia56.oxydian";

    private BitmapDrawable house;

    public TetherSplashMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    /** La casa come velo bianco trasparente, presa dalle risorse del modulo. */
    private Drawable house(Resources app) {
        if (house == null) {
            android.content.res.Resources own = it.tugaia56.obsidian.xposed.bridge.ModuleResources.create(ResourceManager.modulePath);
            int id = own.getIdentifier("tether_house", "raw", OWN_PACKAGE);
            try (InputStream in = own.openRawResource(id)) {
                house = new BitmapDrawable(app, BitmapFactory.decodeStream(in));
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] TetherSplashMod: " + t);
            }
        }
        return house;
    }

    private void style(View slogan) {
        Resources r = slogan.getResources();
        int id = r.getIdentifier("background_dark", "color", "android");
        int background = id != 0 ? r.getColor(id, null) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground();
        if (slogan instanceof TextView) ((TextView) slogan).setTextColor(Color.WHITE);
        // lo sfondo con la casa e' quello del contenitore esterno della schermata
        for (ViewParent p = slogan.getParent(); p instanceof View; p = p.getParent()) {
            if (!p.getClass().getName().endsWith("CoordinatorLayout")) continue;
            Drawable drawing = house(r);
            ((View) p).setBackground(drawing == null ? new ColorDrawable(background)
                    : new LayerDrawable(new Drawable[]{new ColorDrawable(background), drawing}));
            return;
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
                    if (id == View.NO_ID || id != v.getResources().getIdentifier("slogan_tv", "id", PKG)) return;
                    style(v);
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] TetherSplashMod: " + t);
                }
            }
        });
        XposedBridge.log("[ Obsidian ] TetherSplashMod: hooks installed in " + PKG);
    }
}

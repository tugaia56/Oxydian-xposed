package it.tugaia56.obsidian.xposed.hooks.morphe;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.ResourceManager;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Italiano per l'app NexAlloy (ex ReVanced Xposed): i nomi e le descrizioni delle patch sono scritti nel codice, quindi
 * Oxydian Theme non puo' tradurli. Qui, solo dentro quell'app, ogni testo inglese conosciuto viene mostrato in italiano
 * (tabella res/raw/nexalloy_app_it.json). Le impostazioni dentro YouTube NexAlloy le ha gia' in italiano.
 * In piu' il menu a comparsa dell'app, quasi trasparente, prende lo sfondo del Theme con il bordo accento.
 */
public class NexAlloyAppItalianMod extends XposedMods {

    public static final String PKG = "io.github.chsbuffer.revancedxposed";
    private static final String OWN_PACKAGE = "it.tugaia56.oxydian";

    private final Map<String, String> table = new HashMap<>();

    public NexAlloyAppItalianMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    private void load() {
        try {
            android.content.res.Resources own = it.tugaia56.obsidian.xposed.bridge.ModuleResources.create(ResourceManager.modulePath);
            int id = own.getIdentifier("nexalloy_app_it", "raw", OWN_PACKAGE);
            try (InputStream in = own.openRawResource(id)) {
                JSONObject json = new JSONObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                for (Iterator<String> keys = json.keys(); keys.hasNext(); ) {
                    String k = keys.next();
                    table.put(k, json.getString(k));
                }
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] NexAlloyAppItalianMod: " + t);
        }
    }

    private String translate(String english) {
        String it = table.get(english);
        if (it != null) return it;
        // "Current version: x\nBuild Date: y": cambiano solo le due intestazioni
        if (english.startsWith("Current version:")) {
            return english.replace("Current version:", table.get("Current version:"))
                    .replace("Build Date:", table.get("Build Date:"));
        }
        return null;
    }

    /** Menu a comparsa: sfondo pieno del Theme con bordo accento (i margini interni restano quelli di prima). */
    private static void stylePopup(ViewGroup decor) {
        View content = decor.getChildAt(0);
        if (content == null || content.getBackground() == null) return;
        Context ctx = content.getContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int id = ctx.getResources().getIdentifier("accent_material_dark", "color", "android");
        int accent = id != 0 ? ctx.getColor(id) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(ctx.getColor(android.R.color.background_dark));
        it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(shape, Math.round(1.5f * density), accent);
        shape.setCornerRadius(14f * density);
        int l = content.getPaddingLeft(), t = content.getPaddingTop(), r = content.getPaddingRight(), b = content.getPaddingBottom();
        content.setBackground(shape);
        content.setPadding(l, t, r, b);
        content.setClipToOutline(true);
    }

    private void hookPopups() {
        XposedBridge.hookAllMethods(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (!param.thisObject.getClass().getName().endsWith("PopupWindow$PopupDecorView")) return;
                    ViewGroup decor = (ViewGroup) param.thisObject;
                    decor.post(() -> {
                        try {
                            stylePopup(decor);
                        } catch (Throwable ignored) {}
                    });
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] NexAlloyAppItalianMod popup: " + t);
                }
            }
        });
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        hookPopups();
        if (!"it".equals(Locale.getDefault().getLanguage())) return;
        load();
        if (table.isEmpty()) return;
        XposedBridge.hookAllMethods(TextView.class, "setText", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args.length == 0 || !(param.args[0] instanceof CharSequence)) return;
                String it = translate(param.args[0].toString().trim());
                if (it != null) param.args[0] = it;
            }
        });
        XposedBridge.log("[ Obsidian ] NexAlloyAppItalianMod: " + table.size() + " testi in " + PKG);
    }
}

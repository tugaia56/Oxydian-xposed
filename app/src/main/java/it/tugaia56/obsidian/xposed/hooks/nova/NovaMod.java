package it.tugaia56.obsidian.xposed.hooks.nova;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.utils.GradientBorder;

/**
 * Nova Launcher: il menu che si apre tenendo premuta un'icona ha i riquadri grigi (Nova schiarisce il colore del tema e
 * li disegna da se', quindi il Theme non basta). Qui prendono lo sfondo del Theme con il bordo accento.
 */
public class NovaMod extends XposedMods {

    public static final String PKG = "com.teslacoilsw.launcher";

    public NovaMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    /** Segna gli sfondi messi da noi, per non rifarli a ogni disegno. */
    private static final class CardBackground extends GradientDrawable {}

    private static int color(Resources r, String name, int fallback) {
        int id = r.getIdentifier(name, "color", "android");
        return id != 0 ? 0xFF000000 | r.getColor(id, null) : fallback;
    }

    private static int accent(Resources r) {
        int accent = color(r, "accent_material_dark", 0xFF908DFF);
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            String a = String.valueOf(it.tugaia56.obsidian.xposed.bridge.XposedHelpers
                    .callStaticMethod(sp, "get", "persist.oxytheme.accent", "")).trim();
            if (a.length() >= 6) accent = 0xFF000000 | (int) Long.parseLong(a.substring(a.length() - 6), 16);
        } catch (Throwable ignored) {}
        return accent;
    }

    private void style(View view, int depth, int minWidth, int minHeight) {
        float density = view.getResources().getDisplayMetrics().density;
        Drawable bg = view.getBackground();
        boolean big = view.getWidth() >= minWidth * density && view.getHeight() >= minHeight * density;
        // le RippleDrawable sono l'effetto al tocco: non si toccano
        if (big && bg != null && !(bg instanceof CardBackground) && !(bg instanceof android.graphics.drawable.RippleDrawable)) {
            CardBackground card = new CardBackground();
            Resources r = view.getResources();
            card.setColor(color(r, "background_dark", 0xFF1B2029));
            float[] radii = null;
            float radius = 24 * density;
            if (bg instanceof GradientDrawable) {
                GradientDrawable old = (GradientDrawable) bg;
                try { radii = old.getCornerRadii(); } catch (Throwable ignored) {}
                if (radii == null && old.getCornerRadius() > 0) radius = old.getCornerRadius();
            }
            if (radii != null) card.setCornerRadii(radii); else card.setCornerRadius(radius);
            GradientBorder.setStroke(card, Math.round(1.5f * density), accent(r));
            view.setBackgroundTintList(null);
            view.setBackground(card);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) style(group.getChildAt(i), depth + 1, minWidth, minHeight);
        }
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XposedBridge.hookAllMethods(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    final View popup = (View) param.thisObject;
                    final String name = popup.getClass().getName();
                    final boolean menu = name.endsWith("PopupContainerWithArrow");
                    // "Modifica collegamento" (e le altre finestre fluttuanti di Nova)
                    final boolean window = name.startsWith("com.teslacoilsw.") && name.endsWith("FloatingView");
                    if (!menu && !window) return;
                    final ViewTreeObserver.OnPreDrawListener listener = () -> {
                        try {
                            if (window) {
                                style(popup, 0, 240, 150);
                            } else if (popup instanceof ViewGroup) {
                                ViewGroup group = (ViewGroup) popup;
                                for (int i = 0; i < group.getChildCount(); i++) style(group.getChildAt(i), 1, 140, 40);
                            }
                        } catch (Throwable t) {
                            XposedBridge.log("[ Obsidian ] NovaMod: " + t);
                        }
                        return true;
                    };
                    popup.getViewTreeObserver().addOnPreDrawListener(listener);
                    popup.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                        @Override public void onViewAttachedToWindow(View v) {}
                        @Override public void onViewDetachedFromWindow(View v) {
                            v.getViewTreeObserver().removeOnPreDrawListener(listener);
                            v.removeOnAttachStateChangeListener(this);
                        }
                    });
                } catch (Throwable ignored) {}
            }
        });
        XposedBridge.log("[ Obsidian ] NovaMod: hooks installed in " + PKG);
    }
}

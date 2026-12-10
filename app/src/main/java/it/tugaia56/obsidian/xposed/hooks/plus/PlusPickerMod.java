package it.tugaia56.obsidian.xposed.hooks.plus;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.TabWidget;
import android.widget.TextView;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;

/**
 * Plus Messenger, finestra di scelta del colore, tutta nei colori del Theme: sfondo al posto del grigio con angoli
 * tondi e bordo accento, linguette accento, scritte bianche, Annulla e OK a pillola e separati. Parte dei colori li mette il
 * codice di Plus (i due tasti hanno il colore "opposto" a quello scelto) o sono fissi nel disegno, quindi un overlay
 * non basta: per questo e' tutto qui e non in Oxydian Theme. Si tocca solo quella finestra.
 */
public class PlusPickerMod extends XposedMods {

    public static final String PKG = "org.telegram.plus";

    private static final String PICKER = "org.telegram.ui.Components.ColorSelectorView";
    private static final String WATCHED = "oxy_plus_picker";
    private static final int WHITE = 0xFFFFFFFF;
    private static final int ERROR_RED = 0xFFFF0000;      // avviso "valore non valido": resta rosso
    private static final int STOCK_GREY = 0xFF9A9A9A;     // grigio di serie della finestra e della riga

    public PlusPickerMod(Context context) { super(context); }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return PKG.equals(packageName); }

    static int accent(Context ctx) {
        int id = ctx.getResources().getIdentifier("accent_material_dark", "color", "android");
        return id != 0 ? ctx.getColor(id) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
    }

    static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable shape(int fill, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        return d;
    }

    /** Finestra: sfondo del Theme, angoli tondi, bordo accento. Il margine interno tiene i tasti lontani dagli angoli. */
    private static void styleWindow(View window) {
        Context ctx = window.getContext();
        GradientDrawable d = shape(ctx.getColor(android.R.color.background_dark), dp(ctx, 16));
        it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(d, Math.max(1, dp(ctx, 1.5f)), accent(ctx));
        window.setBackground(d);
        int pad = dp(ctx, 8);
        window.setPadding(pad, pad, pad, pad);
    }

    /** Linguette HSV / RGB / HEX: quella scelta in accento pieno, le altre in accento leggero. */
    private static void styleTabs(TabWidget tabs) {
        Context ctx = tabs.getContext();
        int accent = accent(ctx);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            View tab = tabs.getChildAt(i);
            if (XposedHelpers.getAdditionalInstanceField(tab, WATCHED) != null) continue;
            XposedHelpers.setAdditionalInstanceField(tab, WATCHED, Boolean.TRUE);
            StateListDrawable states = new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_selected}, shape(accent, dp(ctx, 10)));
            states.addState(new int[]{android.R.attr.state_pressed}, shape(accent, dp(ctx, 10)));
            states.addState(new int[0], shape((accent & 0x00FFFFFF) | 0x26000000, dp(ctx, 10)));
            tab.setBackground(states);
        }
    }

    /** Tasti a pillola: si ritaglia il tasto, cosi' resta cosi' anche quando Plus ne cambia il colore. */
    private static void pill(View button) {
        // sotto la fila dei tasti c'e' un disegno a scacchi: con il ritaglio si vedrebbe, quindi si copre
        if (button.getParent() instanceof View && ((View) button.getParent()).getBackground() instanceof BitmapDrawable) {
            ((View) button.getParent()).setBackgroundColor(button.getContext().getColor(android.R.color.background_dark));
        }
        if (button.getClipToOutline()) return;
        button.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() / 2f);
            }
        });
        button.setClipToOutline(true);
    }

    private static void whiten(View v) {
        if (v instanceof TabWidget) styleTabs((TabWidget) v);
        if (v instanceof Button) pill(v);
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            int c = t.getCurrentTextColor();
            if (c != WHITE && c != ERROR_RED) {
                t.setTextColor(WHITE);
                // lo sfondo dei tasti e' il colore scelto: l'ombra tiene la scritta leggibile anche se e' chiaro
                if (t instanceof Button) t.setShadowLayer(6f, 0f, 0f, 0xCC000000);
            }
        } else if (v.getClass() == View.class) {
            Drawable bg = v.getBackground();
            // la riga fissa tra i due tasti prende il colore dello sfondo: diventa lo spazio che li separa
            if (bg instanceof ColorDrawable && ((ColorDrawable) bg).getColor() == STOCK_GREY) {
                v.setBackgroundColor(v.getContext().getColor(android.R.color.background_dark));
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) whiten(g.getChildAt(i));
        }
    }

    /** Plus ricolora i tasti a ogni cambio di colore e le linguette si creano dopo: si ricontrolla prima di disegnare. */
    private static void watch(View picker) {
        View root = picker.getRootView();
        if (XposedHelpers.getAdditionalInstanceField(root, WATCHED) != null) return;
        XposedHelpers.setAdditionalInstanceField(root, WATCHED, Boolean.TRUE);
        if (picker.getParent() instanceof View) styleWindow((View) picker.getParent());
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                try {
                    whiten(root);
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] PlusPickerMod: " + t);
                }
                return true;
            }
        });
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        XposedHelpers.findAndHookMethod(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    View v = (View) param.thisObject;
                    if (PICKER.equals(v.getClass().getName())) watch(v);
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] PlusPickerMod: " + t);
                }
            }
        });
        XposedBridge.log("[ Obsidian ] PlusPickerMod: hooks installed in " + PKG);
    }
}

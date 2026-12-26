package it.tugaia56.obsidian.xposed.hooks.youtube;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.ColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;

/**
 * YouTube e YT Music: icona e nome del tab selezionato nella barra in basso ("pivot_bar") in accento. L'app ricolora da
 * sola le icone e il nome non ha un colore proprio, quindi Oxydian Theme non basta. Gli altri tab restano come sono.
 */
public class YouTubeTabMod extends XposedMods {

    private static final String PKG_YOUTUBE = "com.google.android.youtube";
    private static final String PKG_MUSIC = "com.google.android.apps.youtube.music";

    private final WeakHashMap<View, ViewTreeObserver.OnPreDrawListener> bars = new WeakHashMap<>();
    private final WeakHashMap<TextView, ColorStateList> oldText = new WeakHashMap<>();
    private final WeakHashMap<ImageView, ColorFilter> ourFilters = new WeakHashMap<>();
    private int barId;
    private int filterColor;
    private ColorFilter filter;
    private int accentId;
    private boolean failed;

    public YouTubeTabMod(Context context) { super(context); }

    public static boolean handles(String packageName) {
        return PKG_YOUTUBE.equals(packageName) || PKG_MUSIC.equals(packageName);
    }

    @Override public void updatePrefs(String... Key) {}

    @Override public boolean listensTo(String packageName) { return handles(packageName); }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        final String pkg = lpparam.packageName;
        XposedBridge.hookAllMethods(View.class, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    View view = (View) param.thisObject;
                    if (view.getId() == View.NO_ID) return;
                    if (barId == 0) barId = view.getResources().getIdentifier("pivot_bar", "id", pkg);
                    if (view.getId() == barId && view instanceof ViewGroup) watch((ViewGroup) view);
                } catch (Throwable ignored) {}
            }
        });
    }

    private void watch(ViewGroup bar) {
        ViewTreeObserver.OnPreDrawListener listener = bars.get(bar);
        if (listener == null) {
            WeakReference<ViewGroup> ref = new WeakReference<>(bar);
            listener = () -> {
                ViewGroup b = ref.get();
                if (b != null) {
                    try {
                        colorBar(b);
                    } catch (Throwable t) {
                        if (!failed) XposedBridge.log("[ Obsidian ] YouTubeTabMod: " + t);   // una volta sola: gira a ogni disegno
                        failed = true;
                    }
                }
                return true;
            };
            bars.put(bar, listener);
        }
        bar.getViewTreeObserver().removeOnPreDrawListener(listener);
        bar.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    private void colorBar(ViewGroup bar) {
        ViewGroup row = bar;
        if (row.getChildCount() == 1 && row.getChildAt(0) instanceof ViewGroup) row = (ViewGroup) row.getChildAt(0);
        Context ctx = bar.getContext();
        if (accentId == 0) accentId = ctx.getResources().getIdentifier("accent_material_dark", "color", "android");
        int accent = accentId != 0 ? ctx.getColor(accentId) : it.tugaia56.obsidian.xposed.utils.AccentUtil.themeAccent(0xFF908DFF);
        if (filter == null || filterColor != accent) {
            filterColor = accent;
            filter = new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN);
        }
        boolean any = false;
        for (int i = 0; i < row.getChildCount(); i++) any |= isOn(row.getChildAt(i));
        // YT Music appena aperta non segna nessun tab finche' non se ne tocca uno: e' aperta sul primo (Home)
        boolean firstOnStart = !any && PKG_MUSIC.equals(ctx.getPackageName());
        for (int i = 0; i < row.getChildCount(); i++) {
            View tab = row.getChildAt(i);
            colorTab(tab, isOn(tab) || (firstOnStart && i == 0), accent);
        }
    }

    private static boolean isOn(View view) {
        if (view.isSelected() || view.isActivated()) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (isOn(group.getChildAt(i))) return true;
        }
        return false;
    }

    private void colorTab(View view, boolean on, int accent) {
        if (view instanceof TextView) {
            colorLabel((TextView) view, on, accent);
        } else if (view instanceof ImageView) {
            colorIcon((ImageView) view, on);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) colorTab(group.getChildAt(i), on, accent);
        }
    }

    /** Solo la scritta col nome del tab ("text" in YouTube, "text1" in YT Music): i numeri delle notifiche restano. */
    private void colorLabel(TextView label, boolean on, int accent) {
        String name = label.getId() == View.NO_ID ? "" : label.getResources().getResourceEntryName(label.getId());
        if (!"text".equals(name) && !"text1".equals(name)) return;
        if (on) {
            if (label.getCurrentTextColor() == accent) return;
            if (!oldText.containsKey(label)) oldText.put(label, label.getTextColors());
            label.setTextColor(accent);
        } else {
            ColorStateList old = oldText.remove(label);
            if (old != null) label.setTextColor(old);
        }
    }

    /** La foto del profilo (tab "Tu") non si colora. */
    private void colorIcon(ImageView icon, boolean on) {
        if (icon.getDrawable() instanceof BitmapDrawable) return;
        if (on) {
            if (icon.getColorFilter() == filter) return;
            ourFilters.put(icon, filter);
            icon.setColorFilter(filter);
        } else if (ourFilters.remove(icon) != null) {
            icon.clearColorFilter();
        }
    }
}

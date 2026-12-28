package it.tugaia56.obsidian.xposed.hooks.systemui;

import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;


import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_InitPackageResources;

import it.tugaia56.obsidian.utils.ColorUtils;
import it.tugaia56.obsidian.xposed.ResourceManager;

/**
 * Xposed hook: replaces SystemUI volume panel drawables with one of 8 DST RVD presets.
 *
 * Targets: com.android.systemui
 * Resources replaced:
 *   - more_row_stream_app / more_row_stream_system  (3-dots icon, shared by RVD+SVD)
 *   - systemui_icon_volume_double_ear_light          (ear icon, shared)
 *   - systemui_icon_volume_odi_captions / _disabled  (captions icons, shared)
 *   - systemui_icon_volume_app_adjust_bg             (bg shape, per-preset, programmatic)
 *   - systemui_icon_volume_single_app_adjust_bg      (bg shape, same color, programmatic)
 *   - volume_vertical_row_radius dimen               (12dp RVD / 8dp SVD)
 *
 * RVD preset ovals (DSTRVD*):
 *   DSTRVDAccent        → accent color solid
 *   DSTRVDAccentShade   → accent darkened by 20%
 *   DSTRVDDarkGray      → button_material_dark equivalent (bg + 30%)
 *   DSTRVDLightGray     → background_holo_dark equivalent (#FF1b1b1b)
 *   DSTRVDWhite         → white solid
 *   DSTRVDOutlined      → bg solid + accent stroke
 *   DSTRVDSemiTrasp     → #80000000 solid
 *   DSTRVDOutlinedTrasp → #80000000 + accent stroke
 *
 * SVD preset squares (DSTSVD*) — same 8 color variants, RECTANGLE + 8dp corners.
 */
public class DstRvdStyle {

    private static final String PKG_SYSTEMUI  = "com.android.systemui";
    private static final String PREF_RVD     = "DST_PRESET_RVD";
    private static final String PREF_SVD     = "DST_PRESET_SVD";
    private static final String PREF_ACCENT1 = "DST_ACCENT1";
    private static final String PREF_BG      = "DST_BACKGROUND";
    private static final String PREFS_FILE   =
        "/data/user_de/0/it.tugaia56.oxydian/shared_prefs/it.tugaia56.oxydian_preferences.xml";

    private static volatile String  sRvdPreset = null;
    private static volatile String  sSvdPreset = null;
    private static volatile boolean sGearColor = false;   // ingranaggio (ColorOS 17) con il colore dei due pulsanti
    private static volatile int     sBtnShape  = -1;   // 0 tonda ... 4 squadrata; -1 = dalla vecchia scelta
    private static volatile int     sBarShape  = 0;    // 0 = originale (tonda, raggio 23) ... 4 squadrata
    private static final float[] BAR_RADIUS = {0f, 18f, 13f, 8f, 3f};
    private static volatile int     sAccent    = 0xFF9C27B0;
    private static volatile int     sBg        = it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground();

    // ── Shared icon drawables (module res/ names → systemui target names) ────

    private static final String[][] SHARED_ICONS = {
        {"obs_rvd_more_row_stream_app",                  "more_row_stream_app"},
        {"obs_rvd_more_row_stream_system",               "more_row_stream_system"},
        {"obs_rvd_systemui_icon_volume_double_ear_light","systemui_icon_volume_double_ear_light"},
        {"obs_rvd_systemui_icon_volume_odi_captions",    "systemui_icon_volume_odi_captions"},
        {"obs_rvd_systemui_icon_volume_odi_captions_disabled",
                                                         "systemui_icon_volume_odi_captions_disabled"},
    };

    // ── Boot-time preload ────────────────────────────────────────────────────

    public static void preloadFromFile() {
        try {
            java.io.File f = new java.io.File(PREFS_FILE);
            if (!f.exists()) { preloadFromProps(); return; }
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.FileReader(f));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            String xml = sb.toString();

            sRvdPreset = parseStringContent(xml, PREF_RVD);
            sSvdPreset = parseStringContent(xml, PREF_SVD);
            sBtnShape  = parseInt(parseAttr(xml, "DST_VOL_BTN_SHAPE", "value"), -1);
            sGearColor = "true".equals(parseAttr(xml, "DST_VOL_GEAR_COLOR", "value"));
            sBarShape  = parseInt(parseAttr(xml, "DST_VOL_BAR_SHAPE", "value"), 0);
            sAccent    = parseInt(parseAttr(xml, PREF_ACCENT1, "value"), 0xFF9C27B0);
            sBg        = parseInt(parseAttr(xml, PREF_BG,      "value"), it.tugaia56.obsidian.xposed.utils.AccentUtil.themeBackground());
            XposedBridge.log("[ Obsidian ] DstRvdStyle.preload(file): rvd=" + sRvdPreset + " svd=" + sSvdPreset);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DstRvdStyle.preload(file) ERROR: " + t + " — trying props");
            preloadFromProps();
        }
    }

    /**
     * Fallback: reads persist.obsidian.dst.rvd/svd_preset via SystemProperties.
     * Called when the SharedPreferences XML is not accessible (SELinux blocks reads
     * in SystemUI after a UI restart where the Zygote fork inherited null statics).
     */
    private static void preloadFromProps() {
        try {
            Class<?> sp  = XposedHelpers.findClass("android.os.SystemProperties", null);
            String rvd   = (String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.rvd_preset", "");
            String svd   = (String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.svd_preset", "");
            String a1Str = (String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.a1",          "");
            String bgStr = (String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.bg",           "");
            XposedBridge.log("[ Obsidian ] DstRvdStyle.preloadFromProps: rvd='" + rvd + "' svd='" + svd + "'");
            sBtnShape  = parseInt((String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.vol_btn_shape", ""), -1);
            sGearColor = "1".equals(XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.vol_gear", ""));
            sBarShape  = parseInt((String) XposedHelpers.callStaticMethod(sp, "get", "persist.obsidian.dst.vol_bar_shape", ""), 0);
            if (rvd.isEmpty() && svd.isEmpty()) return;
            if (!rvd.isEmpty()) sRvdPreset = rvd;
            if (!svd.isEmpty()) sSvdPreset = svd;
            if (!a1Str.isEmpty()) {
                try { sAccent = Integer.parseInt(a1Str); } catch (NumberFormatException ignored) {}
            }
            if (!bgStr.isEmpty()) {
                try { sBg = Integer.parseInt(bgStr); } catch (NumberFormatException ignored) {}
            }
            XposedBridge.log("[ Obsidian ] DstRvdStyle.preload(props): rvd=" + sRvdPreset + " svd=" + sSvdPreset);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DstRvdStyle.preload(props) ERROR: " + t);
        }
    }

    // ── Called from ResourceManager.handleInitPackageResources ───────────────

    public static void applyPreloaded(XC_InitPackageResources.InitPackageResourcesParam rp) {
        if (!PKG_SYSTEMUI.equals(rp.packageName)) return;
        XposedBridge.log("[ Obsidian ] DstRvdStyle.applyPreloaded: CALLED for systemui");
        preloadFromFile();
        XposedBridge.log("[ Obsidian ] DstRvdStyle.applyPreloaded: after preload rvd=" + sRvdPreset + " svd=" + sSvdPreset);
        // forma della barra: si cambia solo se si sceglie una forma diversa da "Tonda", e non dipende dai pulsanti
        if (sBarShape > 0 && sBarShape < BAR_RADIUS.length) {
            it.tugaia56.obsidian.xposed.utils.DimenReplacer.replace(PKG_SYSTEMUI, "volume_vertical_row_radius", BAR_RADIUS[sBarShape]);
        }
        if (sRvdPreset == null && sSvdPreset == null && sBtnShape < 0) return;

        String modulePath = ResourceManager.modulePath;
        if (modulePath == null) return;

        final int accent = sAccent;
        final int bg     = sBg;

        // 1. Replace shared icon drawables (identical for RVD and SVD)
        android.content.res.Resources modRes =
            it.tugaia56.obsidian.xposed.bridge.ModuleResources.create(modulePath);

        for (String[] pair : SHARED_ICONS) {
            final String modName    = pair[0];
            final String targetName = pair[1];
            try {
                final int resId = modRes.getIdentifier(modName, "drawable", "it.tugaia56.oxydian");
                if (resId == 0) continue;
                it.tugaia56.obsidian.xposed.utils.DrawableReplacer.replace(PKG_SYSTEMUI, targetName,
                    new it.tugaia56.obsidian.xposed.utils.DrawableReplacer.Loader() {
                        @Override public Drawable newDrawable(android.content.res.Resources res, int id) {
                            try { return modRes.getDrawable(resId, null); }
                            catch (Throwable t) { return null; }
                        }
                    });
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] DstRvdStyle: error replacing " + targetName + ": " + t);
            }
        }

        // 2. fondo dei due pulsanti (Impostazioni e Sottotitoli): colore dalla scelta salvata, forma a parte
        final String preset = sSvdPreset != null ? sSvdPreset : sRvdPreset != null ? sRvdPreset : "DSTSVDSemiTrasp";
        final int shape = sBtnShape >= 0 ? sBtnShape : (preset.startsWith("DSTRVD") ? 0 : 3);
        it.tugaia56.obsidian.xposed.utils.DrawableReplacer.Loader loader = new it.tugaia56.obsidian.xposed.utils.DrawableReplacer.Loader() {
            @Override public Drawable newDrawable(android.content.res.Resources res, int id) {
                float density = res.getDisplayMetrics().density;
                if (density <= 0f) density = 3.0f;  // safe default
                return buildButton(preset.length() > 6 ? preset.substring(6) : "", shape, accent, bg, density);
            }
        };
        try {
            it.tugaia56.obsidian.xposed.utils.DrawableReplacer.replace(PKG_SYSTEMUI, "systemui_icon_volume_app_adjust_bg", loader);
            it.tugaia56.obsidian.xposed.utils.DrawableReplacer.replace(PKG_SYSTEMUI, "systemui_icon_volume_single_app_adjust_bg", loader);
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] DstRvdStyle: button drawable error: " + t);
        }
    }

    // ── Fondo dei pulsanti ──────────────────────────────────────────────────

    private static boolean sLazyLoaded;

    /**
     * ColorOS 17: sfondo del pulsante secondo la scelta fatta in "Pulsanti volume" (colore + forma), o null se non c'e'
     * una scelta. Il colore d'accento arriva dal chiamante (quello vero del momento).
     */
    public static Drawable chosenButton(float density, int accent) {
        if (sSvdPreset == null && sRvdPreset == null && !sLazyLoaded) {
            sLazyLoaded = true;
            preloadFromFile();
        }
        String preset = sSvdPreset != null ? sSvdPreset : sRvdPreset;
        boolean hasColor = preset != null && preset.length() > 6;
        if (!hasColor && sBtnShape < 0) return null;   // ne' colore ne' forma scelti: pulsante di serie
        // colore e forma sono scelte separate: solo forma = fondo scuro semitrasparente, solo colore = la forma
        // di serie di ColorOS (ovale a pillola, -1)
        String color = hasColor ? preset.substring(6) : "SemiTrasp";
        int shape = sBtnShape >= 0 ? sBtnShape : -1;
        return buildButton(color, shape, accent, sBg, density <= 0f ? 3f : density, true);
    }

    /** ColorOS 17: sfondo dell'ingranaggio con il colore dei due pulsanti (resta un cerchio), o null = di serie. */
    public static Drawable chosenGear(float density, int accent) {
        if (sSvdPreset == null && sRvdPreset == null && !sLazyLoaded) {
            sLazyLoaded = true;
            preloadFromFile();
        }
        if (!sGearColor) return null;
        String preset = sSvdPreset != null ? sSvdPreset : sRvdPreset;
        if (preset == null || preset.length() <= 6) return null;   // nessun colore scelto
        return buildButton(preset.substring(6), -1, accent, sBg, density <= 0f ? 3f : density, true);
    }

    /** Raggio in dp per le forme 1..4 (la 0 e' il cerchio). */
    private static final float[] SHAPE_RADIUS = {0f, 16f, 12f, 8f, 3f};

    /** Cerchio sempre rotondo: sul pulsante largo il cerchio ha il diametro dell'altezza e sta al centro. */
    private static final class CircleDrawable extends Drawable {
        private final GradientDrawable mInner;
        CircleDrawable(GradientDrawable inner) { mInner = inner; }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            int side = Math.min(b.width(), b.height());
            int l = b.left + (b.width() - side) / 2, t = b.top + (b.height() - side) / 2;
            mInner.setBounds(l, t, l + side, t + side);
            mInner.draw(c);
        }
        @Override public void setAlpha(int a) { mInner.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { mInner.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private static Drawable buildButton(String color, int shape, int accent, int bg, float density) {
        return buildButton(color, shape, accent, bg, density, false);
    }

    /** circle = prima forma come cerchio vero anche sui pulsanti non quadrati (ColorOS 17). */
    private static Drawable buildButton(String color, int shape, int accent, int bg, float density, boolean circle) {
        GradientDrawable d = new GradientDrawable();
        if (shape < 0 && circle) {   // forma di serie di ColorOS 17: ovale a pillola
            d.setShape(GradientDrawable.RECTANGLE);
            d.setCornerRadius(10000f);
        } else if (shape <= 0 || shape >= SHAPE_RADIUS.length) {
            d.setShape(GradientDrawable.OVAL);
        } else {
            d.setShape(GradientDrawable.RECTANGLE);
            d.setCornerRadius(SHAPE_RADIUS[shape] * density);
        }
        switch (color) {
            case "Accent":
                d.setColor(accent | 0xFF000000);
                break;
            case "AccentShade":
                d.setColor(ColorUtils.adjustColor(accent | 0xFF000000, -20));
                break;
            case "DarkGray":
                d.setColor(ColorUtils.adjustColor(bg | 0xFF000000, 30));
                break;
            case "LightGray":
                d.setColor(0xFF1b1b1b);
                break;
            case "White":
                d.setColor(0xFFFFFFFF);
                break;
            case "Outlined":
                d.setColor(bg | 0xFF000000);
                it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(d, Math.round(density), accent | 0xFF000000);
                break;
            case "SemiTrasp":
                d.setColor(0x80000000);
                break;
            case "OutlinedTrasp":
                d.setColor(0x80000000);
                it.tugaia56.obsidian.xposed.utils.GradientBorder.setStroke(d, Math.round(density), accent | 0xFF000000);
                break;
            default:
                return null;
        }
        return circle && (shape == 0 || shape >= SHAPE_RADIUS.length) ? new CircleDrawable(d) : d;
    }

    // ── XML parse helpers ────────────────────────────────────────────────────

    private static int parseInt(String s, int def) {
        if (s == null) return def;
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    private static String parseAttr(String xml, String name, String attr) {
        int idx = xml.indexOf("name=\"" + name + "\"");
        if (idx < 0) return null;
        String key = attr + "=\"";
        int s = xml.indexOf(key, idx);
        if (s < 0) return null;
        s += key.length();
        int e = xml.indexOf("\"", s);
        return e < 0 ? null : xml.substring(s, e);
    }

    private static String parseStringContent(String xml, String name) {
        String needle = "name=\"" + name + "\">";
        int idx = xml.indexOf(needle);
        if (idx < 0) return null;
        int s = idx + needle.length();
        int e = xml.indexOf("<", s);
        return e <= s ? null : xml.substring(s, e).trim();
    }
}

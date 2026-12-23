package it.tugaia56.obsidian.xposed.hooks.colorremap;

import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.utils.AccentUtil;
import it.tugaia56.obsidian.xposed.utils.CardStyle;

import it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper;

/**
 * Payload Dumper (Compose): usa i colori di sistema, che un overlay dell'app non puo' cambiare.
 * Card (surfaceVariant) -> sfondo del Theme con bordo accento, oppure button_material_dark senza bordo;
 * pillola del tab attivo (secondaryContainer) -> accento al 20%; la sua icona (onSecondaryContainer) -> accento.
 * I colori si leggono al momento, cosi' la regola resta giusta se si cambia tema.
 */
public class PayloadDumperMod extends XposedMods {

    public static final String PKG = "com.rhythmcache.payloaddumper";

    private static volatile boolean sReady;
    private static int sCard, sPill, sPage, sTile, sAccent;
    private static boolean sBorderless;

    public PayloadDumperMod(Context context) {
        super(context);
    }

    @Override
    public void updatePrefs(String... Key) {}

    @Override
    public boolean listensTo(String packageName) {
        return PKG.equals(packageName);
    }

    private static boolean night() {
        return (Resources.getSystem().getConfiguration().uiMode & 0x30) == 0x20;
    }

    private static int color(Resources res, String name) {
        return res.getColor(Resources.getSystem().getIdentifier(name, "color", "android"), null) & 0xFFFFFF;
    }

    private static boolean load() {
        if (sReady) return true;
        try {
            Application app = AndroidAppHelper.currentApplication();
            if (app == null) return false;
            Resources res = app.getResources();
            sCard = color(res, "system_surface_variant_dark");
            sPill = color(res, "system_secondary_container_dark");
            sPage = color(res, "background_dark");
            sTile = color(res, "button_material_dark");
            sAccent = AccentUtil.systemAccent() & 0xFFFFFF;
            sBorderless = CardStyle.borderless(app);
            sReady = true;
        } catch (Throwable ignored) {}
        return sReady;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!PKG.equals(lp.packageName)) return;
        final float dens = Resources.getSystem().getDisplayMetrics().density;
        final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f * dens);
        final RectF box = new RectF();

        XC_MethodHook shapes = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    Paint paint = (Paint) p.args[p.args.length - 1];
                    if (paint.getStyle() == Paint.Style.STROKE || !night() || !load()) return;
                    int c = paint.getColor(), rgb = c & 0xFFFFFF, alpha = c >>> 24;
                    if (rgb == sPill) {
                        p.setObjectExtra("old", c);
                        paint.setColor(((alpha * 0x33 / 0xFF) << 24) | sAccent);
                    } else if (rgb == sCard && bounds(p.args, box) && Math.min(box.width(), box.height()) >= 40 * dens) {
                        p.setObjectExtra("old", c);
                        p.setObjectExtra("card", !sBorderless);
                        paint.setColor((alpha << 24) | (sBorderless ? sTile : sPage));
                    }
                } catch (Throwable ignored) {}
            }

            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    Object old = p.getObjectExtra("old");
                    if (old == null) return;
                    Paint paint = (Paint) p.args[p.args.length - 1];
                    paint.setColor((Integer) old);
                    if (!Boolean.TRUE.equals(p.getObjectExtra("card"))) return;
                    stroke.setColor(0xFF000000 | sAccent);
                    Canvas canvas = (Canvas) p.thisObject;
                    float half = stroke.getStrokeWidth() / 2f;
                    Object a0 = p.args[0];
                    if (a0 instanceof Path) {
                        canvas.drawPath((Path) a0, stroke);
                        return;
                    }
                    if (!bounds(p.args, box)) return;
                    box.inset(half, half);
                    if (!p.method.getName().equals("drawRoundRect")) canvas.drawRect(box, stroke);
                    else if (a0 instanceof Float) canvas.drawRoundRect(box, (Float) p.args[4], (Float) p.args[5], stroke);
                    else canvas.drawRoundRect(box, (Float) p.args[1], (Float) p.args[2], stroke);
                } catch (Throwable ignored) {}
            }
        };

        // Icona del tab attivo (onSecondaryContainer): si cambia il colore di sistema alla fonte, cosi' le altre icone
        // bianche (per esempio quella del pulsante "Scegli file") restano come sono
        final int onPill = Resources.getSystem().getIdentifier("system_on_secondary_container_dark", "color", "android");
        // la scritta sotto l'icona attiva usa il "secondario" di sistema, un viola diverso dall'accento
        final int secondary = Resources.getSystem().getIdentifier("system_secondary_dark", "color", "android");
        XC_MethodHook tabColor = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam p) {
                try {
                    int id = (Integer) p.args[0];
                    if (id != 0 && (id == onPill || id == secondary)) p.setResult(AccentUtil.systemAccent() | 0xFF000000);
                } catch (Throwable ignored) {}
            }
        };

        try {
            Class<?> rc = XposedHelpers.findClass("android.graphics.BaseRecordingCanvas", lp.classLoader);
            XposedHelpers.findAndHookMethod(rc, "drawRoundRect", float.class, float.class, float.class, float.class, float.class, float.class, Paint.class, shapes);
            XposedHelpers.findAndHookMethod(rc, "drawRoundRect", RectF.class, float.class, float.class, Paint.class, shapes);
            XposedHelpers.findAndHookMethod(rc, "drawRect", float.class, float.class, float.class, float.class, Paint.class, shapes);
            XposedHelpers.findAndHookMethod(rc, "drawRect", RectF.class, Paint.class, shapes);
            XposedHelpers.findAndHookMethod(rc, "drawPath", Path.class, Paint.class, shapes);
            XposedHelpers.findAndHookMethod(Resources.class, "getColor", int.class, Resources.Theme.class, tabColor);
            XposedBridge.log("[ Obsidian ] PayloadDumperMod: agganciato");
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] PayloadDumperMod: " + t);
        }
    }

    /** Rettangolo della forma disegnata (coordinate, RectF o tracciato). */
    private static boolean bounds(Object[] args, RectF out) {
        Object a0 = args[0];
        if (a0 instanceof Float) out.set((Float) a0, (Float) args[1], (Float) args[2], (Float) args[3]);
        else if (a0 instanceof RectF) out.set((RectF) a0);
        else if (a0 instanceof Path) ((Path) a0).computeBounds(out, true);
        else return false;
        return true;
    }
}

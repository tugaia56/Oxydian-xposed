package it.tugaia56.obsidian.utils;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import androidx.core.graphics.PathParser;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Icone delle cartelle della tendina, disegnate bianche (la tendina le colora lei): le mini icone dei primi quattro
 * riquadri contenuti, oppure un simbolo scelto. Tracciati su griglia 24x24, forme delle Material Icons (Apache 2.0).
 */
public final class QsFolderIcons {

    /** Simboli sceglibili, nell'ordine della griglia. */
    public static final Map<String, String> SYMBOLS = new LinkedHashMap<>();
    private static final Map<String, String> TILES = new LinkedHashMap<>();

    private static final String WIFI = "M1,9l2,2c4.97,-4.97 13.03,-4.97 18,0l2,-2C16.93,2.93 7.08,2.93 1,9zM9,17l3,3 3,-3c-1.65,-1.66 -4.34,-1.66 -6,0zM5,13l2,2c2.76,-2.76 7.24,-2.76 10,0l2,-2C15.14,9.14 8.87,9.14 5,13z";
    private static final String MOON = "M12,3c-4.97,0 -9,4.03 -9,9s4.03,9 9,9 9,-4.03 9,-9c0,-0.46 -0.04,-0.92 -0.1,-1.36 -0.98,1.37 -2.58,2.26 -4.4,2.26 -2.98,0 -5.4,-2.42 -5.4,-5.4 0,-1.81 0.89,-3.42 2.26,-4.4C12.92,3.04 12.46,3 12,3z";

    static {
        SYMBOLS.put("home", "M10,20v-6h4v6h5v-8h3L12,3 2,12h3v8z");
        SYMBOLS.put("car", "M18.92,6.01C18.72,5.42 18.16,5 17.5,5h-11c-0.66,0 -1.21,0.42 -1.42,1.01L3,12v8c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-1h12v1c0,0.55 0.45,1 1,1h1c0.55,0 1,-0.45 1,-1v-8l-2.08,-5.99zM6.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5S5.67,13 6.5,13s1.5,0.67 1.5,1.5S7.33,16 6.5,16zM17.5,16c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zM5,11l1.5,-4.5h11L19,11L5,11z");
        SYMBOLS.put("work", "M20,6h-4V4c0,-1.11 -0.89,-2 -2,-2h-4c-1.11,0 -2,0.89 -2,2v2H4c-1.11,0 -1.99,0.89 -1.99,2L2,19c0,1.11 0.89,2 2,2h16c1.11,0 2,-0.89 2,-2V8c0,-1.11 -0.89,-2 -2,-2zM14,6h-4V4h4v2z");
        SYMBOLS.put("star", "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z");
        SYMBOLS.put("heart", "M12,21.35l-1.45,-1.32C5.4,15.36 2,12.28 2,8.5 2,5.42 4.42,3 7.5,3c1.74,0 3.41,0.81 4.5,2.09C13.09,3.81 14.76,3 16.5,3 19.58,3 22,5.42 22,8.5c0,3.78 -3.4,6.86 -8.55,11.54L12,21.35z");
        SYMBOLS.put("music", "M12,3v10.55c-0.59,-0.34 -1.27,-0.55 -2,-0.55 -2.21,0 -4,1.79 -4,4s1.79,4 4,4 4,-1.79 4,-4V7h4V3h-6z");
        SYMBOLS.put("moon", MOON);
        SYMBOLS.put("bolt", "M7,2v11h3v9l7,-12h-4l4,-8z");
        SYMBOLS.put("net", WIFI);
        SYMBOLS.put("tools", "M22.7,19l-9.1,-9.1c0.9,-2.3 0.4,-5 -1.5,-6.9 -2,-2 -5,-2.4 -7.4,-1.3L9,6 6,9 1.6,4.7C0.4,7.1 0.9,10.1 2.9,12.1c1.9,1.9 4.6,2.4 6.9,1.5l9.1,9.1c0.4,0.4 1,0.4 1.4,0l2.3,-2.3c0.5,-0.4 0.5,-1.1 0.1,-1.4z");
        SYMBOLS.put("shield", "M12,1L3,5v6c0,5.55 3.84,10.74 9,12 5.16,-1.26 9,-6.45 9,-12V5l-9,-4z");
        SYMBOLS.put("phone", "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z");

        SYMBOLS.put("extra", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM17,13h-4v4h-2v-4H7v-2h4V7h2v4h4v2z");

        TILES.put("wifi", WIFI);
        TILES.put("cell", "M2,22h20V2z");
        TILES.put("bt", "M17.71,7.71L12,2h-1v7.59L6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 11,14.41V22h1l5.71,-5.71 -4.3,-4.29 4.3,-4.29zM13,5.83l1.88,1.88L13,9.59V5.83zM14.88,16.29L13,18.17v-3.76l1.88,1.88z");
        TILES.put("flashlight", "M6,2h12v3H6zM6,7v1l2,3v11h8V11l2,-3V7H6zM12,15.5c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z");
        TILES.put("nfc", "M20,2H4c-1.1,0 -2,0.9 -2,2v16c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2zM20,20H4V4h16v16zM18,6h-5c-1.1,0 -2,0.9 -2,2v2.28c-0.6,0.35 -1,0.98 -1,1.72 0,1.1 0.9,2 2,2s2,-0.9 2,-2c0,-0.74 -0.4,-1.38 -1,-1.72V8h3v8H8V8h2V6H6v12h12V6z");
        TILES.put("location", "M12,2C8.13,2 5,5.13 5,9c0,5.25 7,13 7,13s7,-7.75 7,-13c0,-3.87 -3.13,-7 -7,-7zM12,11.5c-1.38,0 -2.5,-1.12 -2.5,-2.5s1.12,-2.5 2.5,-2.5 2.5,1.12 2.5,2.5 -1.12,2.5 -2.5,2.5z");
        TILES.put("hotspot", "M12,11c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM18,13c0,-3.31 -2.69,-6 -6,-6s-6,2.69 -6,6c0,2.22 1.21,4.15 3,5.19l1,-1.74c-1.19,-0.7 -2,-1.97 -2,-3.45 0,-2.21 1.79,-4 4,-4s4,1.79 4,4c0,1.48 -0.81,2.75 -2,3.45l1,1.74c1.79,-1.04 3,-2.97 3,-5.19zM12,3C6.48,3 2,7.48 2,13c0,3.7 2.01,6.92 4.99,8.65l1,-1.73C5.61,18.53 4,15.96 4,13c0,-4.42 3.58,-8 8,-8s8,3.58 8,8c0,2.96 -1.61,5.53 -4,6.92l1,1.73c2.99,-1.73 5,-4.95 5,-8.65 0,-5.52 -4.48,-10 -10,-10z");
        TILES.put("airplane", "M21,16v-2l-8,-5V3.5c0,-0.83 -0.67,-1.5 -1.5,-1.5S10,2.67 10,3.5V9l-8,5v2l8,-2.5V19l-2,1.5V22l3.5,-1 3.5,1v-1.5L13,19v-5.5l8,2.5z");
        TILES.put("dnd", "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM17,13H7v-2h10v2z");
        TILES.put("rotation", "M16.48,2.52c3.27,1.55 5.61,4.72 5.97,8.48h1.5C23.44,4.84 18.29,0 12,0l-0.66,0.03 3.81,3.81 1.33,-1.32zM10.23,1.75c-0.59,-0.59 -1.54,-0.59 -2.12,0L1.75,8.11c-0.59,0.59 -0.59,1.54 0,2.12l12.02,12.02c0.59,0.59 1.54,0.59 2.12,0l6.36,-6.36c0.59,-0.59 0.59,-1.54 0,-2.12L10.23,1.75zM14.83,21.19L2.81,9.17l6.36,-6.36 12.02,12.02 -6.36,6.36zM7.52,21.48C4.25,19.94 1.91,16.76 1.55,13H0.05C0.56,19.16 5.71,24 12,24l0.66,-0.03 -3.81,-3.81 -1.33,1.32z");
        TILES.put("darkmode", MOON);
        TILES.put("screenshot", "M3,5v4h2V5h4V3H5c-1.1,0 -2,0.9 -2,2zM5,15H3v4c0,1.1 0.9,2 2,2h4v-2H5v-4zM19,19h-4v2h4c1.1,0 2,-0.9 2,-2v-4h-2v4zM19,3h-4v2h4v4h2V5c0,-1.1 -0.9,-2 -2,-2z");
        TILES.put("screenrecord", "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z");
        TILES.put("lockscreen", "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2z");
        TILES.put("calculator", "M5,2h14v20H5zM7,4v5h10V4zM7,11h2.5v2.5H7zM10.75,11h2.5v2.5h-2.5zM14.5,11H17v2.5h-2.5zM7,16h2.5v2.5H7zM10.75,16h2.5v2.5h-2.5zM14.5,16H17v2.5h-2.5z");
        TILES.put("qr_code_scanner", "M3,3h8v8H3zM5,5v4h4V5zM13,3h8v8h-8zM15,5v4h4V5zM3,13h8v8H3zM5,15v4h4v-4zM13,13h3v3h-3zM18,13h3v3h-3zM16,16h2v2h-2zM13,18h3v3h-3zM18,18h3v3h-3z");
        TILES.put("wallet", "M21,18v1c0,1.1 -0.9,2 -2,2H5c-1.11,0 -2,-0.9 -2,-2V5c0,-1.1 0.89,-2 2,-2h14c1.1,0 2,0.9 2,2v1h-9c-1.11,0 -2,0.9 -2,2v8c0,1.1 0.89,2 2,2h9zM12,16h10V8H12v8zM16,13.5c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z");
        TILES.put("controls", "M3,17v2h6v-2H3zM3,5v2h10V5H3zM13,21v-2h8v-2h-8v-2h-2v6h2zM7,9v2H3v2h4v2h2V9H7zM21,13v-2H11v2h10zM15,9h2V7h4V5h-4V3h-2v6z");
        TILES.put("shutdown", "M13,3h-2v10h2V3zM17.83,5.17l-1.42,1.42C17.99,7.86 19,9.81 19,12c0,3.87 -3.13,7 -7,7s-7,-3.13 -7,-7c0,-2.19 1.01,-4.14 2.58,-5.42L6.17,5.17C4.23,6.82 3,9.26 3,12c0,4.97 4.03,9 9,9s9,-4.03 9,-9c0,-2.74 -1.23,-5.18 -3.17,-6.83z");
    }

    private QsFolderIcons() {}

    private static void draw(Canvas canvas, Paint paint, String data, String key, float x, float y, float side) {
        Path path = PathParser.createPathFromPathData(data);
        // calcolatrice e QR hanno i "buchi" disegnati come forme interne
        if ("calculator".equals(key) || "qr_code_scanner".equals(key)) path.setFillType(Path.FillType.EVEN_ODD);
        Matrix m = new Matrix();
        m.setScale(side / 24f, side / 24f);
        m.postTranslate(x, y);
        path.transform(m);
        canvas.drawPath(path, paint);
    }

    /** Come draw, ma senza i margini del disegno: la forma riempie tutta la casella. */
    private static void fill(Canvas canvas, Paint paint, String data, String key, RectF cell) {
        Path path = PathParser.createPathFromPathData(data);
        if ("calculator".equals(key) || "qr_code_scanner".equals(key)) path.setFillType(Path.FillType.EVEN_ODD);
        RectF bounds = new RectF();
        path.computeBounds(bounds, true);
        Matrix m = new Matrix();
        m.setRectToRect(bounds, cell, Matrix.ScaleToFit.CENTER);
        path.transform(m);
        canvas.drawPath(path, paint);
    }

    private static Paint paint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFFFFFFFF);
        return paint;
    }

    /** Il simbolo scelto, grande quanto l'icona; null se il nome non esiste. */
    public static Bitmap symbol(String key, int size) {
        String data = SYMBOLS.get(key);
        if (data == null) return null;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        draw(new Canvas(bitmap), paint(), data, key, 0, 0, size);
        return bitmap;
    }

    /** L'icona di un solo riquadro, senza margini; null se non la conosciamo. */
    public static Bitmap one(String spec, int size) {
        String data = TILES.get(spec);
        if (data == null) return null;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        fill(new Canvas(bitmap), paint(), data, spec, new RectF(0, 0, size, size));
        return bitmap;
    }

    /** Come one(spec, size), ma anche per i riquadri delle app ("custom(pacchetto/classe)"): l'icona del loro servizio, in bianco. */
    public static Bitmap one(Context context, String spec, int size) {
        Bitmap bitmap = one(spec, size);
        if (bitmap != null || context == null || !spec.startsWith("custom(") || !spec.endsWith(")")) return bitmap;
        try {
            ComponentName name = ComponentName.unflattenFromString(spec.substring(7, spec.length() - 1));
            if (name == null) return null;
            PackageManager pm = context.getPackageManager();
            ServiceInfo info = pm.getServiceInfo(name, 0);
            Drawable icon = info.loadIcon(pm).mutate();
            // l'icona del riquadro e' una sagoma: si colora di bianco; se manca c'e' solo quella dell'app, che resta com'e'
            if (info.icon != 0) {
                icon.setTint(0xFFFFFFFF);
                icon.setTintMode(PorterDuff.Mode.SRC_IN);
            }
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, size, size);
            icon.draw(new Canvas(out));
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Le mini icone dei primi quattro riquadri, a griglia; null se la cartella e' vuota. */
    public static Bitmap mini(List<String> specs, int size) {
        return mini(null, specs, size);
    }

    public static Bitmap mini(Context context, List<String> specs, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float gap = size * 0.06f, side = (size - gap) / 2f;
        int n = 0;
        for (String spec : specs) {
            Bitmap one = one(context, spec, Math.max(1, Math.round(side)));
            if (one == null) continue;
            canvas.drawBitmap(one, (n % 2) * (side + gap), (n / 2) * (side + gap), null);
            if (++n == 4) break;
        }
        return n == 0 ? null : bitmap;
    }
}

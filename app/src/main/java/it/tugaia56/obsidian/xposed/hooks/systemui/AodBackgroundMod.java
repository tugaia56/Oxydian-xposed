package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.utils.Constants.Packages.SYSTEM_UI;
import static it.tugaia56.obsidian.xposed.XPrefs.Xprefs;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.lang.ref.WeakReference;

import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;
import it.tugaia56.obsidian.xposed.utils.AccentUtil;

/**
 * Sfondo dell'AOD (colore o immagine, scurito). Si mette come sfondo del contenitore a tutto
 * schermo dell'AOD (AodRootLayout, il genitore di AodClockLayout): quel contenitore e' nascosto
 * sulla schermata di blocco, quindi lo sfondo si vede solo in AOD e non sposta niente.
 */
public class AodBackgroundMod extends XposedMods {

    private static final String KEY_MODE   = "aod_background_mode";   // "0" nessuno, "1" colore, "2" immagine
    private static final String KEY_COLOR  = "aod_background_color";
    private static final String KEY_DIM    = "aod_background_dim";    // 0..90 % di nero sopra
    private static final String IMAGE_PATH = ".obsidian/aod_background";

    private static final int MODE_NONE = 0, MODE_COLOR = 1, MODE_IMAGE = 2;

    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final Background mBackground = new Background();

    private int mMode;
    private int mColor = 0xFF000000;
    private int mDim = 50;
    private long mStamp;
    private boolean mLoading;
    private WeakReference<View> mLayout;

    public AodBackgroundMod(Context context) {
        super(context);
    }

    @Override
    public void updatePrefs(String... key) {
        if (Xprefs == null) return;
        try { mMode = Integer.parseInt(Xprefs.getString(KEY_MODE, "0")); } catch (Throwable t) { mMode = MODE_NONE; }
        int color = Xprefs.getInt(KEY_COLOR, 0xFF000000);
        if (Xprefs.getBoolean(KEY_COLOR + "_use_accent", true)) {
            color = Xprefs.getBoolean("DST_ACCENT1_on", false)
                    ? Xprefs.getInt("DST_ACCENT1", AccentUtil.themeAccent(0xFF908DFF))
                    : AccentUtil.systemAccent();
        }
        mColor = color | 0xFF000000;
        mDim = Xprefs.getInt(KEY_DIM, 50);
        mMain.post(this::apply);
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        Class<?> layout = XposedHelpers.findClassIfExists("com.oplus.systemui.aod.aodclock.off.AodClockLayout", lpparam.classLoader);
        if (layout == null) {
            layout = XposedHelpers.findClassIfExists("com.oplusos.systemui.aod.aodclock.off.AodClockLayout", lpparam.classLoader);
        }
        if (layout == null) return;
        XC_MethodHook hook = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof View view)) return;
                if (mLayout == null || mLayout.get() != view) mLayout = new WeakReference<>(view);
                if (mMode != MODE_NONE) mMain.post(AodBackgroundMod.this::apply);
            }
        };
        for (String method : new String[]{"initForAodApk", "performTimeUpdate", "showClock", "onAttachedToWindow", "setVisibility"}) {
            try {
                XposedBridge.hookAllMethods(layout, method, hook);
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] AodBackgroundMod: hook " + method + " failed: " + t);
            }
        }
    }

    private void apply() {
        View layout = mLayout == null ? null : mLayout.get();
        if (layout == null || !(layout.getParent() instanceof ViewGroup root)
                || !root.getClass().getName().endsWith("AodRootLayout")) return;
        if (mMode == MODE_NONE) {
            if (root.getBackground() == mBackground) root.setBackground(null);
            mBackground.bitmap = null;
            mStamp = 0;
            return;
        }
        if (mMode == MODE_IMAGE) loadImage();
        mBackground.color = mMode == MODE_COLOR ? mColor : 0xFF000000;
        mBackground.useBitmap = mMode == MODE_IMAGE;
        mBackground.dim = Math.max(0, Math.min(90, mDim));
        if (root.getBackground() != mBackground) root.setBackground(mBackground);
        mBackground.invalidateSelf();
    }

    /** Legge l'immagine fuori dal thread principale, ridotta alla grandezza dello schermo, solo se e' cambiata. */
    private void loadImage() {
        File file = new File(Environment.getExternalStorageDirectory(), IMAGE_PATH);
        long stamp = file.lastModified() * 31 + file.length();
        if (mLoading || stamp == mStamp || !file.exists()) return;
        mLoading = true;
        DisplayMetrics screen = mContext.getResources().getDisplayMetrics();
        new Thread(() -> {
            Bitmap bitmap = null;
            try {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                try (FileInputStream in = new FileInputStream(file)) { BitmapFactory.decodeStream(in, null, options); }
                int sample = 1;
                while (options.outWidth / (sample * 2) >= screen.widthPixels
                        && options.outHeight / (sample * 2) >= screen.heightPixels) sample *= 2;
                options.inJustDecodeBounds = false;
                options.inSampleSize = sample;
                try (FileInputStream in = new FileInputStream(file)) { bitmap = BitmapFactory.decodeStream(in, null, options); }
            } catch (Throwable t) {
                XposedBridge.log("[ Obsidian ] AodBackgroundMod: image not read: " + t);
            }
            Bitmap result = bitmap;
            mMain.post(() -> {
                mLoading = false;
                mStamp = stamp;
                mBackground.bitmap = result;
                mBackground.invalidateSelf();
            });
        }, "obs-aod-bg").start();
    }

    @Override
    public boolean listensTo(String packageName) {
        return SYSTEM_UI.equals(packageName);
    }

    /** Colore o immagine a riempimento, con un velo nero sopra. L'immagine si sposta di pochi
     *  pixel ogni minuto, per non lasciare ombre fisse sullo schermo. */
    private static class Background extends Drawable {
        int color = 0xFF000000;
        int dim = 50;
        boolean useBitmap;
        Bitmap bitmap;
        private final Paint mPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF mTarget = new RectF();

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            mPaint.setColor(color);
            canvas.drawRect(bounds, mPaint);
            if (useBitmap && bitmap != null) {
                float scale = Math.max(bounds.width() / (float) bitmap.getWidth(),
                        bounds.height() / (float) bitmap.getHeight()) * 1.03f;
                float width = bitmap.getWidth() * scale, height = bitmap.getHeight() * scale;
                float drift = ((System.currentTimeMillis() / 60000L) % 5L - 2) * bounds.width() * 0.004f;
                float left = bounds.exactCenterX() - width / 2f + drift;
                float top = bounds.exactCenterY() - height / 2f + drift;
                mTarget.set(left, top, left + width, top + height);
                mPaint.setColor(0xFF000000);
                canvas.drawBitmap(bitmap, null, mTarget, mPaint);
            }
            mPaint.setColor((dim * 255 / 100) << 24);
            canvas.drawRect(bounds, mPaint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(@Nullable ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}

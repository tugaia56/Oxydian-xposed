package it.tugaia56.obsidian.tiles;

import android.app.Dialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Icon;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import it.tugaia56.obsidian.R;
import it.tugaia56.obsidian.utils.ObsidianTheme;

/**
 * Riquadri "Luminosita'" e "Volume" della tendina: si aggiungono con la matita come ogni riquadro.
 * Un tocco apre una finestrella con la barra per regolare (stile Theme: sfondo scuro, bordo e cursore nell'accento).
 */
public abstract class SliderTileService extends TileService {

    private static final int STEPS = 1000;

    protected abstract boolean brightness();

    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        // il nome lungo (es. "Luminosita'") deve stare su una riga: lettere un po' piu' strette, stessa altezza
        String label = getString(brightness() ? R.string.qs_tile_slider_brightness_h : R.string.qs_tile_slider_volume_h);
        android.text.SpannableString text = new android.text.SpannableString(label);
        if (label.length() > 9) text.setSpan(new android.text.style.ScaleXSpan(0.88f), 0, label.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tile.setLabel(text);
        tile.setIcon(Icon.createWithResource(this, brightness() ? R.drawable.ic_qs_slider_brightness : R.drawable.ic_qs_slider_volume));
        tile.setState(Tile.STATE_INACTIVE);
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        try {
            if (brightness() && !Settings.System.canWrite(this)) {
                askWritePermission();
                return;
            }
            showDialog(buildDialog());
        } catch (Throwable t) {
            Log.w("Oxydian", "slider tile", t);
        }
    }

    /** La luminosita' si scrive nelle impostazioni di sistema: serve il permesso "Modifica impostazioni di sistema". */
    private void askWritePermission() {
        Toast.makeText(this, R.string.qs_tile_slider_needs_write, Toast.LENGTH_LONG).show();
        Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }

    private Dialog buildDialog() {
        final AudioManager audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        final int accent = ObsidianTheme.accentColor();
        final int min = brightness() ? brightnessMin() : 0;
        final int max = brightness() ? brightnessMax() : audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);

        Dialog dialog = new Dialog(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setMinimumWidth(Math.round(210 * dp));
        int pad = Math.round(28 * dp);
        box.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText(brightness() ? R.string.qs_tile_slider_brightness : R.string.qs_tile_slider_volume);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        // barra alta e larga: si trascina dal basso verso l'alto, come quella di sistema
        VerticalBar bar = new VerticalBar(this, accent, 28 * dp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(88 * dp), Math.round(360 * dp));
        lp.topMargin = Math.round(20 * dp);
        lp.bottomMargin = Math.round(20 * dp);
        box.addView(bar, lp);

        TextView percent = new TextView(this);
        percent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        percent.setGravity(Gravity.CENTER);
        box.addView(percent);

        float start = brightness() ? toStep(currentBrightness(min), min, max) / (float) STEPS
                : (max <= 0 ? 0f : audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max);
        bar.setLevel(start);
        percent.setText(percentText(Math.round(start * 100), 100));
        bar.setListener(level -> {
            percent.setText(percentText(Math.round(level * 100), 100));
            try {
                if (brightness()) {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS,
                            fromStep(Math.round(level * STEPS), min, max));
                } else {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(level * max), 0);
                }
            } catch (Throwable t) {
                Log.w("Oxydian", "slider tile set", t);
            }
        });

        dialog.setContentView(box);
        ObsidianTheme.themeDialog(dialog);
        return dialog;
    }

    /** Barra verticale: fondo nell'accento tenue, riempimento pieno dal basso fino al dito. */
    private static final class VerticalBar extends View {
        interface Listener { void onLevel(float level); }

        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final float radius;
        private float level;
        private Listener listener;

        VerticalBar(Context context, int accent, float radius) {
            super(context);
            this.radius = radius;
            back.setColor((accent & 0x00FFFFFF) | 0x40000000);
            fill.setColor(accent);
        }

        void setListener(Listener l) { listener = l; }

        void setLevel(float l) {
            level = Math.max(0f, Math.min(1f, l));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            clip.reset();
            clip.addRoundRect(new RectF(0, 0, w, h), radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(0, 0, w, h, back);
            canvas.drawRect(0, h * (1f - level), w, h, fill);
            canvas.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (getHeight() == 0) return false;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    setLevel(1f - e.getY() / getHeight());
                    if (listener != null) listener.onLevel(level);
                    return true;
                default:
                    return true;
            }
        }
    }

    private static String percentText(int progress, int max) {
        return (max <= 0 ? 0 : Math.round(progress * 100f / max)) + "%";
    }

    /** La luminosita' non e' lineare per l'occhio: la barra segue una curva quadratica, come la barra di sistema. */
    private static int fromStep(int step, int min, int max) {
        float f = step / (float) STEPS;
        return Math.max(min, Math.min(max, Math.round(min + (max - min) * f * f)));
    }

    private static int toStep(int value, int min, int max) {
        if (max <= min) return 0;
        float f = (value - min) / (float) (max - min);
        return Math.round((float) Math.sqrt(Math.max(0f, Math.min(1f, f))) * STEPS);
    }

    private int currentBrightness(int min) {
        return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, min);
    }

    // OxygenOS scrive la luminosita' tra 6 e 8191, Android pulito tra 0 e 255: il limite arriva dal sistema
    private int brightnessMin() {
        float[] range = brightnessRange();
        if (range != null && range[1] > 255f) return Math.round(range[0]);
        return systemInt("config_screenBrightnessSettingMinimum", 1);
    }

    private int brightnessMax() {
        float[] range = brightnessRange();
        if (range != null && range[1] > 255f) return Math.round(range[1]);
        return systemInt("config_screenBrightnessSettingMaximum", 255);
    }

    /** Minimo e massimo che il sistema usa davvero (BrightnessInfo e' nascosto: si legge con la reflection). */
    private float[] brightnessRange() {
        try {
            DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
            android.view.Display d = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY);
            Object info = d.getClass().getMethod("getBrightnessInfo").invoke(d);
            if (info == null) return null;
            return new float[]{info.getClass().getField("brightnessMinimum").getFloat(info),
                    info.getClass().getField("brightnessMaximum").getFloat(info)};
        } catch (Throwable t) {
            return null;
        }
    }

    private static int systemInt(String name, int fallback) {
        try {
            int id = android.content.res.Resources.getSystem().getIdentifier(name, "integer", "android");
            return id == 0 ? fallback : android.content.res.Resources.getSystem().getInteger(id);
        } catch (Throwable t) {
            return fallback;
        }
    }

    public static final class Brightness extends SliderTileService {
        @Override protected boolean brightness() { return true; }
    }

    public static final class Volume extends SliderTileService {
        @Override protected boolean brightness() { return false; }
    }
}

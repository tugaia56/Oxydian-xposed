package it.tugaia56.obsidian.utils;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.core.content.res.ResourcesCompat;

import java.util.Calendar;
import java.util.Locale;

import it.tugaia56.obsidian.R;

/**
 * Orologi "speciali" dell'AOD, disegnati a mano (niente immagini): Orbite, Anello di luce,
 * Eclisse, Cartellini, Numeri vuoti, Linea. Sono View Java e non layout XML perche' SystemUI
 * non sa risolvere le nostre classi dal LayoutInflater. Tutto e' disegnato su una griglia
 * larga 440 unita' e poi scalato.
 */
public class AodArtClockView extends View {

    /** Numero del primo stile speciale (dopo i digitali e gli analogici). */
    public static final int FIRST = 132;
    public static final int COUNT = 6;

    private static final int ORBITS = 0, RING = 1, ECLIPSE = 2, CARDS = 3, OUTLINE = 4, TIMELINE = 5;
    private static final float[] HEIGHT = {535f, 555f, 500f, 270f, 370f, 335f};
    private static final int[] NAMES = {R.string.aod_art_orbits, R.string.aod_art_ring, R.string.aod_art_eclipse,
            R.string.aod_art_cards, R.string.aod_art_outline, R.string.aod_art_timeline};

    private static final float DESIGN_WIDTH = 440f;
    private static final int BASE_DP = 280;
    /** Al massimo questa parte dello schermo: sotto ci stanno meteo e widget, e niente esce in alto. */
    private static final float MAX_SCREEN = 0.43f;

    private final int mKind;
    private int mAccent = 0xFF908DFF;
    private int mText = 0xFFFFFFFF;
    private float mSize = 1f;
    private String mDateFormat = "";
    private int mBattery = 0;
    private boolean mCharging;
    private float mUnit = 1f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private Typeface mDigits = Typeface.DEFAULT_BOLD;

    private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) readBattery(intent);
            invalidate();
        }
    };
    private boolean mRegistered;

    private AodArtClockView(Context context, int style) {
        super(context);
        mKind = Math.max(0, Math.min(COUNT - 1, style - FIRST));
        try {
            Typeface tf = ResourcesCompat.getFont(context, R.font.bebasneue_bold);
            if (tf != null) mDigits = tf;
        } catch (Throwable ignored) {}
    }

    public static boolean isArtStyle(int style) {
        return style >= FIRST && style < FIRST + COUNT;
    }

    public static String name(Context c, int style) {
        return c.getString(NAMES[Math.max(0, Math.min(COUNT - 1, style - FIRST))]);
    }

    /** L'orologio dentro un contenitore verticale, come i layout degli altri stili. */
    public static LinearLayout create(Context moduleContext, int style) {
        LinearLayout box = new LinearLayout(moduleContext);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        box.addView(new AodArtClockView(moduleContext, style), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** Colori, dimensione e formato data; ridisegna sempre (serve anche per il cambio di minuto).
     *  false se la vista non e' un orologio speciale. */
    public static boolean style(View root, int accent, int text, float size, String dateFormat) {
        if (!(root instanceof ViewGroup group) || group.getChildCount() == 0
                || !(group.getChildAt(0) instanceof AodArtClockView clock)) return false;
        clock.mAccent = accent | 0xFF000000;
        clock.mText = text | 0xFF000000;
        clock.mDateFormat = dateFormat == null ? "" : dateFormat;
        if (clock.mSize != size) {
            clock.mSize = size;
            clock.requestLayout();
        }
        clock.invalidate();
        return true;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (mRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_TICK);
            filter.addAction(Intent.ACTION_TIME_CHANGED);
            filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            filter.addAction(Intent.ACTION_BATTERY_CHANGED);
            Intent sticky = getContext().registerReceiver(mReceiver, filter);
            if (sticky != null) readBattery(sticky);
            mRegistered = true;
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (!mRegistered) return;
        mRegistered = false;
        try { getContext().unregisterReceiver(mReceiver); } catch (Throwable ignored) {}
    }

    private void readBattery(Intent intent) {
        if (!Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        mBattery = scale > 0 ? level * 100 / scale : level;
        mCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        float density = getResources().getDisplayMetrics().density;
        int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                ? Math.round(360 * density) : MeasureSpec.getSize(widthSpec);
        mUnit = Math.min(Math.min(width, BASE_DP * mSize * density) / DESIGN_WIDTH,
                getResources().getDisplayMetrics().heightPixels * MAX_SCREEN / HEIGHT[mKind]);
        setMeasuredDimension(width, (int) Math.ceil(HEIGHT[mKind] * mUnit));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate((getWidth() - DESIGN_WIDTH * mUnit) / 2f, 0);
        canvas.scale(mUnit, mUnit);
        Calendar now = Calendar.getInstance();
        switch (mKind) {
            case ORBITS -> drawOrbits(canvas, now);
            case RING -> drawRing(canvas, now);
            case ECLIPSE -> drawEclipse(canvas, now);
            case CARDS -> drawCards(canvas, now);
            case OUTLINE -> drawOutline(canvas, now);
            default -> drawTimeline(canvas, now);
        }
        canvas.restore();
    }

    // ── stili ───────────────────────────────────────────────────────────────

    private void drawOrbits(Canvas c, Calendar now) {
        float cx = 220, cy = 220;
        float hours = (now.get(Calendar.HOUR) + now.get(Calendar.MINUTE) / 60f) / 12f;
        float minutes = now.get(Calendar.MINUTE) / 60f;
        for (float r : new float[]{105, 155, 205}) stroke(c, cx, cy, r, 0x40FFFFFF, 1.6f);
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(3.5f);
        mPaint.setColor(soft());
        mRect.set(cx - 205, cy - 205, cx + 205, cy + 205);
        c.drawArc(mRect, -90, 360f * mBattery / 100f, false, mPaint);
        orbitDot(c, cx, cy, 105, hours, 18, mAccent);
        orbitDot(c, cx, cy, 155, minutes, 14, mText);
        orbitDot(c, cx, cy, 205, mBattery / 100f, 9, soft());
        text(c, time(now), cx, cy, 58, mText, mDigits, Paint.Align.CENTER, 200);
        dateAndBattery(c, 472, 514);
    }

    private void drawRing(Canvas c, Calendar now) {
        float cx = 220, cy = 220, r = 215;
        int clear = mAccent & 0x00FFFFFF;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setShader(new RadialGradient(cx, cy, r,
                new int[]{clear, clear, mAccent, 0xFFFFFFFF, clear | 0x99000000, clear},
                new float[]{0f, 0.72f, 0.755f, 0.775f, 0.82f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, r, mPaint);
        mPaint.setShader(null);
        text(c, hours(now), cx, cy - 58, 140, mText, mDigits, Paint.Align.CENTER, 220);
        text(c, minutes(now), cx, cy + 58, 140, mText, mDigits, Paint.Align.CENTER, 220);
        dateAndBattery(c, 485, 528);
    }

    private void drawEclipse(Canvas c, Calendar now) {
        float cx = 220, cy = 200;
        int clear = mAccent & 0x00FFFFFF;
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setShader(new RadialGradient(cx - 14, cy + 14, 190,
                new int[]{clear, mAccent, mAccent, clear}, new float[]{0.6f, 0.76f, 0.82f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx - 14, cy + 14, 190, mPaint);
        mPaint.setShader(null);
        mPaint.setColor(0xFF000000);
        c.drawCircle(cx + 3, cy - 3, 150, mPaint);
        stroke(c, cx + 3, cy - 3, 150, 0x40FFFFFF, 1.6f);
        String spaced = TextUtils.join(" ", time(now).split(""));
        text(c, spaced, cx, cy, 100, mText, mDigits, Paint.Align.CENTER, 420);
        dateAndBattery(c, 430, 473);
    }

    private void drawCards(Canvas c, Calendar now) {
        String digits = hours(now) + minutes(now);
        float[] x = {16, 118, 232, 334};
        for (int i = 0; i < 4 && i < digits.length(); i++) {
            mPaint.setStyle(Paint.Style.FILL);
            mPaint.setColor(0x26FFFFFF);
            mRect.set(x[i], 10, x[i] + 90, 140);
            c.drawRoundRect(mRect, 12, 12, mPaint);
            text(c, digits.substring(i, i + 1), x[i] + 45, 75, 130, mAccent, mDigits, Paint.Align.CENTER, 80);
            mPaint.setColor(0xFF000000);
            mPaint.setStyle(Paint.Style.FILL);
            c.drawRect(x[i], 74, x[i] + 90, 76, mPaint);
        }
        spacedDate(c, 195);
        text(c, battery(), 220, 245, 24, mAccent, Typeface.DEFAULT, Paint.Align.CENTER, 420);
    }

    private void drawOutline(Canvas c, Calendar now) {
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(3f);
        mPaint.setColor(mAccent);
        mPaint.setTypeface(mDigits);
        mPaint.setTextAlign(Paint.Align.CENTER);
        String time = time(now);
        fit(time, 270, 420);
        c.drawText(time, 220, 225, mPaint);
        spacedDate(c, 292);
        text(c, battery(), 220, 345, 26, mAccent, Typeface.DEFAULT, Paint.Align.CENTER, 420);
    }

    private void drawTimeline(Canvas c, Calendar now) {
        text(c, time(now), 36, 75, 150, mText, mDigits, Paint.Align.LEFT, 380);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(mAccent);
        c.drawCircle(48, 178, 8, mPaint);
        c.drawCircle(48, 268, 8, mPaint);
        c.drawRect(46, 198, 50, 248, mPaint);
        int grey = 0x99FFFFFF;
        String date = TextUtils.isEmpty(mDateFormat)
                ? DateFormat.format(DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMMM"), now).toString()
                : DateFormat.format(mDateFormat, now).toString();
        text(c, date, 82, 178, 34, mText, Typeface.DEFAULT, Paint.Align.LEFT, 340);
        text(c, DateFormat.format("EEEE", now).toString(), 82, 212, 24, grey, Typeface.DEFAULT, Paint.Align.LEFT, 340);
        text(c, battery(), 82, 268, 34, mAccent, Typeface.DEFAULT, Paint.Align.LEFT, 340);
        text(c, getContext().getString(mCharging ? R.string.aod_art_charging : R.string.aod_art_not_charging),
                82, 302, 24, grey, Typeface.DEFAULT, Paint.Align.LEFT, 340);
    }

    // ── pezzi comuni ────────────────────────────────────────────────────────

    private String hours(Calendar now) {
        return DateFormat.format(DateFormat.is24HourFormat(getContext()) ? "HH" : "hh", now).toString();
    }

    private String minutes(Calendar now) {
        return DateFormat.format("mm", now).toString();
    }

    private String time(Calendar now) {
        return hours(now) + ":" + minutes(now);
    }

    private String date() {
        String pattern = TextUtils.isEmpty(mDateFormat)
                ? DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMMM") : mDateFormat;
        return DateFormat.format(pattern, Calendar.getInstance()).toString();
    }

    private String battery() {
        return getContext().getString(R.string.aod_art_battery, mBattery);
    }

    /** L'accento schiarito, per le scritte secondarie. */
    private int soft() {
        int r = (mAccent >> 16) & 0xFF, g = (mAccent >> 8) & 0xFF, b = mAccent & 0xFF;
        return 0xFF000000 | (r + (255 - r) * 45 / 100) << 16 | (g + (255 - g) * 45 / 100) << 8 | (b + (255 - b) * 45 / 100);
    }

    private void dateAndBattery(Canvas c, float dateY, float batteryY) {
        text(c, date(), 220, dateY, 32, mText, Typeface.DEFAULT, Paint.Align.CENTER, 420);
        text(c, battery(), 220, batteryY, 24, mAccent, Typeface.DEFAULT, Paint.Align.CENTER, 420);
    }

    private void spacedDate(Canvas c, float y) {
        mPaint.setLetterSpacing(0.28f);
        text(c, date().toUpperCase(Locale.getDefault()), 220, y, 24, mText, Typeface.DEFAULT, Paint.Align.CENTER, 420);
        mPaint.setLetterSpacing(0f);
    }

    /** Dimensione voluta, ridotta se la scritta non sta nella larghezza data. */
    private void fit(String value, float size, float maxWidth) {
        mPaint.setTextSize(size);
        float width = mPaint.measureText(value);
        if (width > maxWidth) mPaint.setTextSize(size * maxWidth / width);
    }

    /** y = meta' altezza della scritta. */
    private void text(Canvas c, String value, float x, float y, float size, int color, Typeface face,
                      Paint.Align align, float maxWidth) {
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(color);
        mPaint.setTypeface(face);
        mPaint.setTextAlign(align);
        fit(value, size, maxWidth);
        c.drawText(value, x, y - (mPaint.ascent() + mPaint.descent()) / 2f, mPaint);
    }

    private void stroke(Canvas c, float cx, float cy, float r, int color, float width) {
        mPaint.setStyle(Paint.Style.STROKE);
        mPaint.setStrokeWidth(width);
        mPaint.setColor(color);
        c.drawCircle(cx, cy, r, mPaint);
    }

    /** Pallino su un cerchio: frazione 0 = in alto, in senso orario. */
    private void orbitDot(Canvas c, float cx, float cy, float r, float fraction, float size, int color) {
        double angle = Math.toRadians(fraction * 360 - 90);
        mPaint.setStyle(Paint.Style.FILL);
        mPaint.setColor(color);
        c.drawCircle(cx + (float) (r * Math.cos(angle)), cy + (float) (r * Math.sin(angle)), size, mPaint);
    }
}

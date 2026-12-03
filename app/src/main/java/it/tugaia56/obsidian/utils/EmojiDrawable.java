package it.tugaia56.obsidian.utils;

import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Un'emoji come icona che resta a colori: la tendina colora le icone con tinte e filtri, qui vengono ignorati
 * (resta valida solo la trasparenza).
 */
public final class EmojiDrawable extends Drawable {

    private final String mEmoji;
    private final int mSize;
    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public EmojiDrawable(String emoji, int size) {
        mEmoji = emoji;
        mSize = size;
        mPaint.setTextAlign(Paint.Align.CENTER);
        mPaint.setColor(0xFFFFFFFF);
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        float side = Math.min(b.width(), b.height());
        mPaint.setTextSize(side * 0.9f);
        float width = mPaint.measureText(mEmoji);
        if (width > side) mPaint.setTextSize(side * 0.9f * side / width);
        Paint.FontMetrics fm = mPaint.getFontMetrics();
        canvas.drawText(mEmoji, b.exactCenterX(), b.exactCenterY() - (fm.ascent + fm.descent) / 2f, mPaint);
    }

    @Override public int getIntrinsicWidth() { return mSize; }

    @Override public int getIntrinsicHeight() { return mSize; }

    @Override public void setAlpha(int alpha) {
        mPaint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public int getAlpha() { return mPaint.getAlpha(); }

    // niente tinte: e' il motivo per cui questa classe esiste
    @Override public void setColorFilter(@Nullable ColorFilter filter) {}

    @Override public void setTint(int color) {}

    @Override public void setTintList(@Nullable ColorStateList tint) {}

    @Override public void setTintMode(@Nullable PorterDuff.Mode mode) {}

    @Override public void setTintBlendMode(@Nullable BlendMode mode) {}

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /** SystemUI ne fa una seconda copia tramite lo stato costante. */
    @Override
    public ConstantState getConstantState() {
        return new ConstantState() {
            @NonNull @Override public Drawable newDrawable() { return new EmojiDrawable(mEmoji, mSize); }

            @Override public int getChangingConfigurations() { return 0; }
        };
    }
}

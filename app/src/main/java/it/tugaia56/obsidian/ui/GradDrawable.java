package it.tugaia56.obsidian.ui;

import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;

import it.tugaia56.obsidian.xposed.utils.GradientBorder;

/**
 * GradientDrawable per l'interfaccia di Oxydian: col "Bordo sfumato" acceso disegna sopra il bordo normale
 * (accento) quello sfumato; spento resta il bordo pieno di sempre. Si usa al posto di {@code new GradientDrawable()}
 * dove il bordo e' in accento.
 */
public class GradDrawable extends GradientDrawable {
    private int mStrokeW, mStrokeColor;

    @Override
    public void setStroke(int width, int color) {
        mStrokeW = width;
        mStrokeColor = color;
        super.setStroke(width, color);
    }

    @Override
    public void draw(Canvas canvas) {
        super.draw(canvas);
        if (mStrokeW > 0) GradientBorder.drawOver(this, canvas, mStrokeW, 0xFF000000 | mStrokeColor);
    }
}

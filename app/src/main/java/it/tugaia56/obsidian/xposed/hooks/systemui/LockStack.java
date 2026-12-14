package it.tugaia56.obsidian.xposed.hooks.systemui;

import android.appwidget.AppWidgetHostView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.Space;
import android.widget.TextView;

/**
 * "Sotto l'orologio": sul blocco schermo mette meteo e pulsanti in fila sotto quello che si vede sopra,
 * qualunque sia lo stile dell'orologio, misurandolo invece di usare una posizione fissa.
 */
final class LockStack {

    static final String KEY_BELOW_CLOCK = "lockscreen_auto_below_clock";
    static final int GAP_DP = 10;

    private LockStack() {}

    /** Fondo (px, nel contenitore) di quello che si vede, saltando i figli con uno di questi tag. 0 = non si sa ancora. */
    static int bottomAbove(ViewGroup container, String... skipTags) {
        int screen = container.getResources().getDisplayMetrics().heightPixels;
        int bottom = 0;
        children:
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            for (String tag : skipTags) {
                if (tag.equals(child.getTag())) continue children;
            }
            bottom = Math.max(bottom, contentBottom(child, 0, screen * 6 / 10));
        }
        // una misura piu' in basso di cosi' non e' un orologio: meglio la posizione normale
        return bottom > screen * 85 / 100 ? 0 : bottom;
    }

    /** Solo la posizione di impaginazione (niente animazioni), e solo di cio' che disegna qualcosa. */
    private static int contentBottom(View view, int parentTop, int maxHeight) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return 0;
        int top = parentTop + view.getTop();
        int height = view.getHeight();
        boolean fits = height > 0 && view.getWidth() > 0 && height <= maxHeight;
        if (view instanceof ViewGroup group && !(view instanceof AppWidgetHostView)) {
            int bottom = fits && group.getBackground() != null ? top + height : 0;
            for (int i = 0; i < group.getChildCount(); i++) {
                bottom = Math.max(bottom, contentBottom(group.getChildAt(i), top - group.getScrollY(), maxHeight));
            }
            return bottom;
        }
        if (!fits || view instanceof Space) return 0;
        if (view instanceof TextView text && text.getText().length() == 0) return 0;
        if (view instanceof ImageView image && image.getDrawable() == null && image.getBackground() == null) return 0;
        if (view.getClass() == View.class && view.getBackground() == null) return 0;
        return top + height;
    }

    /** Ripete {@code place} a ogni disegno finche' la vista e' sullo schermo: l'orologio puo' cambiare dopo. */
    static void follow(View target, Runnable place) {
        ViewTreeObserver.OnPreDrawListener listener = () -> {
            try { place.run(); } catch (Throwable ignored) {}
            return true;
        };
        target.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { v.getViewTreeObserver().addOnPreDrawListener(listener); }
            @Override public void onViewDetachedFromWindow(View v) { v.getViewTreeObserver().removeOnPreDrawListener(listener); }
        });
        if (target.isAttachedToWindow()) target.getViewTreeObserver().addOnPreDrawListener(listener);
    }
}

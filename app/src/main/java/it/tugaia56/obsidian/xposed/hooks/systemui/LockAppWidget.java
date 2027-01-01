package it.tugaia56.obsidian.xposed.hooks.systemui;

import static it.tugaia56.obsidian.xposed.bridge.XposedBridge.hookAllConstructors;

import android.app.PendingIntent;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.os.Looper;
import android.os.UserManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RemoteViews;

import java.lang.reflect.Proxy;

import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;
import it.tugaia56.obsidian.xposed.bridge.XposedHelpers;

/**
 * Un widget Android vero sulla schermata di blocco, al posto della pillola del meteo: lo ospita SystemUI,
 * che ha il permesso di collegarlo. I tocchi che aprono direttamente un'app passano dallo sblocco.
 */
final class LockAppWidget {

    static final int HOST_ID = 0x0B5D;
    /** L'AOD ha il suo host: il suo widget e le sue impostazioni sono separati da quelli del blocco. */
    static final int AOD_HOST_ID = 0x0B5E;

    /** L'ActivityStarter di SystemUI: senza, l'app si apre "dietro" al blocco schermo. */
    private static Object sActivityStarter;

    static void hookActivityStarter(ClassLoader loader) {
        try {
            Class<?> interactor = XposedHelpers.findClass(
                    "com.android.systemui.keyguard.domain.interactor.KeyguardQuickAffordanceInteractor", loader);
            hookAllConstructors(interactor, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    sActivityStarter = XposedHelpers.getObjectField(p.thisObject, "activityStarter");
                }
            });
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LockAppWidget: no activity starter " + t);
        }
    }

    private final Context mContext;
    private AppWidgetHost mHost;
    private AppWidgetHostView mView;
    private String mComponent = "", mFailed = "";
    private int mWidthDp, mHeightDp;
    private boolean mReleased;

    private final int mHostId;

    LockAppWidget(Context context) { this(context, HOST_ID); }

    LockAppWidget(Context context, int hostId) {
        mContext = context;
        mHostId = hostId;
    }

    /**
     * Mette il widget scelto in {@code parent}. Gira a ogni passaggio del blocco schermo: se nulla e'
     * cambiato non tocca niente. false = non si puo' mostrare (resta la pillola di Oxydian). Thread principale.
     */
    boolean show(ViewGroup parent, String component, int widthDp, int heightDp) {
        if (component.equals(mFailed)) return false;
        try {
            if (mView == null || !component.equals(mComponent)) {
                // prima del primo sblocco le app non sono ancora disponibili: si riprova dopo
                UserManager users = mContext.getSystemService(UserManager.class);
                if (users != null && !users.isUserUnlocked()) return false;
                if (!create(component)) { mFailed = component; return false; }
            }
            float density = mContext.getResources().getDisplayMetrics().density;
            int width = Math.round(widthDp * density), height = Math.round(heightDp * density);
            if (mView.getParent() != parent) {
                hide();
                parent.addView(mView, new LinearLayout.LayoutParams(width, height));
            }
            if (widthDp != mWidthDp || heightDp != mHeightDp) {
                mWidthDp = widthDp;
                mHeightDp = heightDp;
                ViewGroup.LayoutParams lp = mView.getLayoutParams();
                if (lp.width != width || lp.height != height) {
                    lp.width = width;
                    lp.height = height;
                    mView.setLayoutParams(lp);
                }
                Bundle options = new Bundle();
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, widthDp);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, heightDp);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, widthDp);
                options.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, heightDp);
                AppWidgetManager.getInstance(mContext).updateAppWidgetOptions(mView.getAppWidgetId(), options);
            }
            return true;
        } catch (Throwable t) {
            mFailed = component;
            XposedBridge.log("[ Obsidian ] LockAppWidget: " + t);
            return false;
        }
    }

    /** Toglie il widget dallo schermo, senza scollegarlo. */
    void hide() {
        if (mView != null && mView.getParent() instanceof ViewGroup parent) parent.removeView(mView);
    }

    /** Nessun widget scelto: scollega quelli rimasti. */
    void release() {
        if (mReleased) return;
        try {
            hide();
            if (mHost == null) mHost = new AppWidgetHost(mContext, mHostId);
            mHost.stopListening();
            mHost.deleteHost();
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LockAppWidget release: " + t);
        }
        mHost = null;
        mView = null;
        mComponent = mFailed = "";
        mReleased = true;
    }

    private boolean create(String component) {
        ComponentName wanted = ComponentName.unflattenFromString(component);
        if (wanted == null) return false;
        AppWidgetManager manager = AppWidgetManager.getInstance(mContext);
        if (mHost == null) mHost = newHost();
        mReleased = false;

        // riusa l'id gia' collegato (i widget configurati restano tali), butta gli altri
        int id = 0;
        for (int old : mHost.getAppWidgetIds()) {
            AppWidgetProviderInfo info = manager.getAppWidgetInfo(old);
            if (id == 0 && info != null && wanted.equals(info.provider)) id = old;
            else mHost.deleteAppWidgetId(old);
        }
        if (id == 0) {
            id = mHost.allocateAppWidgetId();
            if (!manager.bindAppWidgetIdIfAllowed(id, wanted)) {
                mHost.deleteAppWidgetId(id);
                XposedBridge.log("[ Obsidian ] LockAppWidget: bind not allowed " + component);
                return false;
            }
        }
        hide();
        mHost.startListening();
        mView = mHost.createView(mContext, id, manager.getAppWidgetInfo(id));
        mComponent = component;
        mWidthDp = mHeightDp = 0;
        XposedBridge.log("[ Obsidian ] LockAppWidget: " + component + " id " + id);
        return true;
    }

    /** Host che gestisce i tocchi da se' (costruttore nascosto, SystemUI puo' usarlo). */
    private AppWidgetHost newHost() {
        try {
            Class<?> handlerClass = Class.forName("android.widget.RemoteViews$InteractionHandler");
            Object handler = Proxy.newProxyInstance(handlerClass.getClassLoader(), new Class[]{handlerClass},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "onInteraction" -> onClick((View) args[0], (PendingIntent) args[1], args[2]);
                        case "equals" -> proxy == args[0];
                        case "hashCode" -> System.identityHashCode(proxy);
                        default -> "LockAppWidgetHandler";
                    });
            return AppWidgetHost.class
                    .getConstructor(Context.class, int.class, handlerClass, Looper.class)
                    .newInstance(mContext, mHostId, handler, Looper.getMainLooper());
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LockAppWidget: default click handling " + t);
            return new AppWidgetHost(mContext, mHostId);
        }
    }

    private boolean onClick(View view, PendingIntent intent, Object response) {
        try {
            XposedBridge.log("[ Obsidian ] LockAppWidget: click, activity=" + intent.isActivity());
            if (intent.isActivity() && sActivityStarter != null) {
                XposedHelpers.callMethod(sActivityStarter, "postStartActivityDismissingKeyguard", intent);
            } else {
                // aggiornamento, GPS...: si manda subito, senza sbloccare, cosi' il widget cambia sul blocco
                Object options = XposedHelpers.callMethod(response, "getLaunchOptions", view);
                XposedHelpers.callStaticMethod(RemoteViews.class, "startPendingIntent", view, intent, options);
            }
        } catch (Throwable t) {
            XposedBridge.log("[ Obsidian ] LockAppWidget click: " + t);
        }
        return true;
    }
}

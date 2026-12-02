package it.tugaia56.obsidian.xposed.bridge;

import android.app.Application;

/** L'applicazione del processo in corso (prima la dava il framework Xposed, android.app.AndroidAppHelper). */
public final class AndroidAppHelper {

    private AndroidAppHelper() {}

    /** Null finche' il processo non ha ancora creato la sua Application. */
    public static Application currentApplication() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            return (Application) thread.getMethod("currentApplication").invoke(null);
        } catch (Throwable t) {
            return null;
        }
    }
}

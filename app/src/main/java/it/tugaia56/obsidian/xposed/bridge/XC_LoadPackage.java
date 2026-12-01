package it.tugaia56.obsidian.xposed.bridge;

import android.content.pm.ApplicationInfo;

/** Le informazioni sull'app che si sta caricando, con gli stessi nomi di prima. */
public final class XC_LoadPackage {

    private XC_LoadPackage() {}

    public static final class LoadPackageParam {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public ApplicationInfo appInfo;
        public boolean isFirstApplication;
    }
}

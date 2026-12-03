package it.tugaia56.obsidian.xposed.hooks.systemui;

import android.app.Application;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.provider.Settings;

import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.xposed.XposedMods;
import it.tugaia56.obsidian.xposed.bridge.AndroidAppHelper;
import it.tugaia56.obsidian.xposed.bridge.XC_LoadPackage;
import it.tugaia56.obsidian.xposed.bridge.XC_MethodHook;
import it.tugaia56.obsidian.xposed.bridge.XposedBridge;

/**
 * Vibrazione a tempo con suonerie e notifiche per i file che hanno una traccia di vibrazione (ANDROID_HAPTIC, vedi
 * docs/tools/make_haptic.py): li suona SystemUI con quella traccia spenta, e OxygenOS per i suoni propri ci mette un
 * ritmo fisso. Qui la si riaccende. I file senza traccia non cambiano; con "Vibrazione su chiamata" spenta le
 * chiamate restano come sono.
 */
public class RingHapticMod extends XposedMods {

    public RingHapticMod(Context context) { super(context); }

    @Override public void updatePrefs(String... key) {}

    @Override
    public boolean listensTo(String packageName) {
        return Constants.Packages.SYSTEM_UI.equals(packageName);
    }

    private static boolean vibrationWanted() {
        Application app = AndroidAppHelper.currentApplication();
        return app == null || Settings.System.getInt(app.getContentResolver(), "vibrate_when_ringing", 1) != 0;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!listensTo(lp.packageName)) return;
        int ok = XposedBridge.hookAllMethods(MediaPlayer.class, "setAudioAttributes", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    AudioAttributes attributes = (AudioAttributes) p.args[0];
                    if (attributes == null) return;
                    int usage = attributes.getUsage();
                    // da 5 a 10: gli usi "notifica" di Android; 6 e' la suoneria
                    if (usage < AudioAttributes.USAGE_NOTIFICATION || usage > AudioAttributes.USAGE_NOTIFICATION_EVENT) return;
                    if (usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE && !vibrationWanted()) return;
                    p.args[0] = new AudioAttributes.Builder(attributes).setHapticChannelsMuted(false).build();
                } catch (Throwable t) {
                    XposedBridge.log("[ Obsidian ] RingHapticMod: " + t);
                }
            }
        }).size();
        XposedBridge.log("[ Obsidian ] RingHapticMod: " + ok + " hooks installed");
    }
}

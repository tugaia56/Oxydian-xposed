package it.tugaia56.obsidian.xposed;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import it.tugaia56.obsidian.utils.Constants;
import it.tugaia56.obsidian.xposed.hooks.systemui.DstNotifStyleMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsBackground;
import it.tugaia56.obsidian.xposed.hooks.systemui.VolumePanelMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsHeaderClock;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsHeaderImage;
import it.tugaia56.obsidian.xposed.hooks.systemui.StatusbarClock;
import it.tugaia56.obsidian.xposed.hooks.systemui.BatteryDataProvider;
import it.tugaia56.obsidian.xposed.hooks.systemui.BatteryStyleManager;
import it.tugaia56.obsidian.xposed.hooks.systemui.BatteryBar;
import it.tugaia56.obsidian.xposed.hooks.systemui.StatusbarPadding;
import it.tugaia56.obsidian.xposed.hooks.systemui.NotificationMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.StatusbarIcons;
import it.tugaia56.obsidian.xposed.hooks.systemui.StatusbarMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.MiscMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.FingerprintIconMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.LockScreenButtonsMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.LockScreenMiscMods;
import it.tugaia56.obsidian.xposed.hooks.systemui.AlbumArtLockscreenMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.LockscreenClockMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.AodClockMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.ScreenshotReceiverMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.GestureNavZones;
import it.tugaia56.obsidian.xposed.hooks.systemui.NavbarIconColorMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.SimIconHideMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsTransparencyMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsPulldownMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsMyDeviceMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsTilesMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsTilesCustomizeMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.AodWeather;
import it.tugaia56.obsidian.xposed.hooks.systemui.LockscreenWeather;
import it.tugaia56.obsidian.xposed.hooks.systemui.LockscreenWidgetsMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsWidgetsMod;
import it.tugaia56.obsidian.xposed.hooks.systemui.QsSeparateMod;
import it.tugaia56.obsidian.xposed.hooks.framework.LockScreenPowerMenuMod;
import it.tugaia56.obsidian.xposed.hooks.settings.CustomShortcut;
import it.tugaia56.obsidian.xposed.hooks.settings.FallbackHomeBarMod;
import it.tugaia56.obsidian.xposed.hooks.settings.SettingsCardBackgroundMod;
import it.tugaia56.obsidian.xposed.hooks.launcher.LauncherMod;
import it.tugaia56.obsidian.xposed.hooks.launcher.LauncherCardBackgroundMod;
import it.tugaia56.obsidian.xposed.hooks.acalendar.ACalendarPlusMod;
import it.tugaia56.obsidian.xposed.hooks.permissions.PermissionDialogMod;
import it.tugaia56.obsidian.xposed.hooks.contacts.ContactsMod;
import it.tugaia56.obsidian.xposed.hooks.garmin.GarminConnectMod;
import it.tugaia56.obsidian.xposed.hooks.logfox.LogFoxMod;
import it.tugaia56.obsidian.xposed.hooks.wunderground.WundergroundMod;
import it.tugaia56.obsidian.xposed.hooks.messages.MessagesBubbleMod;

public class ModPacks {
    // 2026-09-05: elenco lungo fornito dall'utente (app di sistema già temate via Substratum),
    // verificate TUTTE una per una via script su device (unzip -p + grep sul dex reale) prima di
    // aggiungerle — 58 su 61 avevano davvero le classi COUI card. Vedi SettingsCardBackgroundMod
    // per l'elenco commentato e i 3 esclusi (nessuna classe COUI: cellbroadcastreceiver,
    // providers.media, engineermode).
    private static final Set<String> CARD_BG_PACKAGES = new HashSet<>(Arrays.asList(
            "com.oplus.wirelesssettings", "com.oplus.cast", "com.oplus.linker",
            "com.oplus.wallpapers", "com.oplus.notificationmanager", "com.oplus.uxdesign",
            "com.oplus.sos", "com.oplus.battery", "com.oplus.pantanal.ums",
            "com.coloros.operationManual", "com.heytap.mydevices", "com.android.phone",
            "com.oplus.cota", "com.oplus.ota", "com.oplus.multiapp", "com.oplus.games",
            "com.coloros.smartsidebar", "com.oplus.beaconlink", "com.oplus.appbooster",
            "com.oneplus.calculator", "com.oplus.safecenter", "com.oplus.keyguard.clock.base",
            "com.coloros.systemclone", "com.oplus.eyeprotect", "com.heytap.accessory",
            "com.oplus.remotecontrol", "com.oplus.aiwriter", "com.oplus.melody",
            "com.oneplus.gallery", "com.oplus.camera", "com.oplus.gesture",
            "com.oplus.securitypermission", "com.oplus.phonemanager", "com.android.server.telecom",
            "com.heytap.browser", "net.oneplus.weather", "com.oplus.aimemory",
            "com.coloros.scenemode", "com.oplus.aiunit", "com.oplus.uiengine",
            "com.oplus.pscanvas", "com.oneplus.account", "com.oneplus.oshare",
            "com.oneplus.deskclock", "com.oplus.contentportal", "com.oplus.securepay",
            "com.oplus.apprecover", "com.coloros.bootreg", "com.oplus.screenrecorder",
            "com.oppo.quicksearchbox", "com.coloros.colordirectservice", "com.oplus.screenshot",
            "com.heytap.pictorial", "com.oplus.aod", "com.android.wallpaper.livepicker",
            "com.coloros.floatassistant", "com.coloros.assistantscreen",
            "com.coloros.accessibilityassistant", "com.oplus.trafficmonitor", "com.oplus.vdc",
            "com.coloros.video"
    ));

    /** Mod del pacchetto, ridotte dalla protezione contro il ciclo di riavvio di SystemUI (vedi SafeGuard). */
    public static List<Class<? extends XposedMods>> getMods(String packageName) {
        List<Class<? extends XposedMods>> mods = allMods(packageName);
        if (Constants.Packages.SYSTEM_UI.equals(packageName)) {
            int lv = SafeGuard.level();
            if (lv >= 2) mods.clear();
            else if (lv == 1) mods.removeIf(SafeGuard::isHotMod);
        }
        return mods;
    }

    private static List<Class<? extends XposedMods>> allMods(String packageName) {
        List<Class<? extends XposedMods>> mods = new ArrayList<>();
        if (it.tugaia56.obsidian.xposed.hooks.youtube.YouTubeTabMod.handles(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.youtube.YouTubeTabMod.class);   // YouTube e YT Music: tab selezionato in accento (e nient'altro)
            return mods;
        }
        if (Constants.Packages.SYSTEM_UI.equals(packageName) && XPLauncher.isOplusRom()) {
            // tra i primi: aspetta il caricamento del plugin dell'orologio di blocco
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.LockRedOneMod.class);
            mods.add(QsBackground.class);
            mods.add(QsHeaderImage.class);
            mods.add(QsHeaderClock.class);
            mods.add(StatusbarMods.class);
            mods.add(StatusbarIcons.class);
            mods.add(StatusbarClock.class);
            mods.add(DstNotifStyleMod.class);
            mods.add(VolumePanelMod.class);
            mods.add(BatteryDataProvider.class);
            mods.add(BatteryStyleManager.class);
            mods.add(BatteryBar.class);
            mods.add(AodWeather.class);
            mods.add(StatusbarPadding.class);
            mods.add(NotificationMods.class);
            mods.add(MiscMods.class);
            mods.add(FingerprintIconMods.class);
            mods.add(LockScreenButtonsMods.class);
            mods.add(LockScreenMiscMods.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PinEffectsMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PinKeyColorMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.QsFolderMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.RingHapticMod.class);
            mods.add(AlbumArtLockscreenMod.class);
            mods.add(LockscreenClockMod.class);
            mods.add(AodClockMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.AodBackgroundMod.class);
            mods.add(LockscreenWeather.class);
            mods.add(LockscreenWidgetsMod.class);
            mods.add(QsWidgetsMod.class);
            mods.add(QsSeparateMod.class);
            mods.add(ScreenshotReceiverMod.class);
            mods.add(GestureNavZones.class);
            mods.add(NavbarIconColorMod.class);
            mods.add(SimIconHideMod.class);
            mods.add(QsTransparencyMod.class);
            mods.add(QsPulldownMod.class);
            mods.add(QsMyDeviceMod.class);
            mods.add(QsTilesMod.class);
            mods.add(QsTilesCustomizeMod.class);
        }
        if (Constants.Packages.SYSTEM_UI.equals(packageName) && !XPLauncher.isOplusRom()) {
            // Android puro: solo le mod che funzionano anche qui (il resto dei mod di SystemUI e' di OxygenOS)
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.QsFolderMod.class);   // cartelle della tendina
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.ShadeTransparencyMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PinKeyPressedMod.class);   // tasto PIN premuto in accento subito, anche al PIN iniziale
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.StatusBarTintMod.class);   // colore unico icone barra di stato e orologio
            mods.add(DstNotifStyleMod.class);   // toglie la tinta di sistema allo sfondo delle notifiche quando c'e' uno stile scelto
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.UsbModeAutoMod.class);   // "Seleziona la modalita' USB": ricorda la scelta e toglie la finestra
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PowerMenuTileMod.class);   // menu di spegnimento Compose: icona piu' piccola e piu' spazio al testo nei tasti larghi
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PowerMenuItalianMod.class);   // menu di spegnimento Compose: scritte nel codice tradotte in italiano
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.PowerMenuAccentMod.class);   // menu di spegnimento Compose: bordo accento (opzione) e icone Riavvia in accento
            mods.add(SimIconHideMod.class);   // nasconde l'icona di una SIM
            mods.add(NotificationMods.class);   // icone app a colori nella barra di stato e espansione predefinita delle notifiche
            // "Nascondi SOS" NON su Android puro: nascondere il pulsante Emergenza del tastierino manda SystemUI in ciclo ("Cannot round NaN value", 2026-11-18)
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.LockScreenFaceIconHideMod.class);   // "Nascondi icona lucchetto": faccina del riconoscimento del volto
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.LockScreenStatusBarHideMod.class);   // "Nascondi barra di stato" della schermata di blocco
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.RisingFpScaleMod.class);   // RisingOS: cursore "Ridimensionamento icona impronta" sull'icona scelta in Impostazioni risingOS
            return mods;
        }
        if (Constants.Packages.SETTINGS.equals(packageName)
                && !it.tugaia56.obsidian.xposed.hooks.settings.SettingsWindowTransparencyMod.isOplus()) {
            // Android puro (crDroid, ecc.): i mod di Impostazioni sono fatti per OxygenOS, qui entra solo la finestra trasparente
            mods.add(it.tugaia56.obsidian.xposed.hooks.settings.SettingsWindowTransparencyMod.class);
            return mods;
        }
        if (Constants.Packages.SETTINGS.equals(packageName)) {
            mods.add(CustomShortcut.class);
            mods.add(FallbackHomeBarMod.class);
            mods.add(SettingsCardBackgroundMod.class);
        }
        // 2026-09-04/05: card "invisibili" + sfondo pagina estesi alle app OEM raggiunte da
        // dentro Impostazioni — verificate PRIMA di aggiungerle (stesse classi COUI di Settings
        // nel dex reale, vedi CARD_BG_PACKAGES sopra).
        if (CARD_BG_PACKAGES.contains(packageName)) {
            mods.add(SettingsCardBackgroundMod.class);
        }
        // anteprima dell'orologio nell'editor della schermata di blocco
        if (it.tugaia56.obsidian.xposed.hooks.systemui.LockRedOneMod.WALLPAPERS.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.LockRedOneMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.systemui.LockWidgetPanelMod.class);
        }
        // interruttori OnePlus (COUISwitch) nello stile "barra stretta" di Oxydian Theme (spento di serie)
        if (CARD_BG_PACKAGES.contains(packageName) || Constants.Packages.SETTINGS.equals(packageName)
                || Constants.Packages.SYSTEM_UI.equals(packageName) || "com.android.launcher".equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.settings.CouiSwitchMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.plus.PlusPickerMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.plus.PlusPickerMod.class);   // Plus Messenger: finestra di scelta del colore
            mods.add(it.tugaia56.obsidian.xposed.hooks.plus.PlusSaveThemeMod.class);   // Plus Messenger: copia del tema salvato
        }
        if (it.tugaia56.obsidian.xposed.hooks.printershare.PrinterShareMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.printershare.PrinterShareMod.class);   // PrinterShare: scritte azzurre in accento
        }
        if (it.tugaia56.obsidian.xposed.hooks.morphe.NexAlloyAppItalianMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.morphe.NexAlloyAppItalianMod.class);   // NexAlloy: nomi e descrizioni delle patch in italiano
        }
        if (it.tugaia56.obsidian.xposed.hooks.nova.NovaMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.nova.NovaMod.class);   // Nova Launcher: menu dell'icona premuta con sfondo del tema e bordo accento
        }
        if (it.tugaia56.obsidian.xposed.hooks.sdmaid.SdMaidMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.sdmaid.SdMaidMod.class);   // SD Maid SE: bordo accento a card e barra in basso
        }
        if (it.tugaia56.obsidian.xposed.hooks.contacts.ContactsSyncAdMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.contacts.ContactsSyncAdMod.class);   // Sincronizzazione contatti: colore del riquadro pubblicita'
        }
        if (it.tugaia56.obsidian.xposed.hooks.tether.TetherSplashMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.tether.TetherSplashMod.class);   // TP-Link Tether: schermata di avvio scura
        }
        if (it.tugaia56.obsidian.xposed.hooks.dialer.DialerKeypadMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.dialer.DialerKeypadMod.class);   // Telefono Google: tasti del tastierino
        }
        if (it.tugaia56.obsidian.xposed.hooks.settings.PhoneManagerBarMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.settings.PhoneManagerBarMod.class);   // Gestione telefono: bordo della barretta in basso
        }
        if (MessagesBubbleMod.PKG.equals(packageName)) {
            mods.add(MessagesBubbleMod.class);
        }
        if (ContactsMod.PKG.equals(packageName)) {
            mods.add(ContactsMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.contacts.AppColorRemapMod.handles(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.contacts.AppColorRemapMod.class);   // colori esatti rimappati in app Compose (Meteo)
        }
        if (it.tugaia56.obsidian.xposed.hooks.contacts.RisingTabBarMod.handles(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.contacts.RisingTabBarMod.class);   // RisingOS: spegne la pillola di vetro della barra in basso
        }
        if (GarminConnectMod.PKG.equals(packageName) || GarminConnectMod.PKG_IQ.equals(packageName)) {
            mods.add(GarminConnectMod.class);
        }
        if (WundergroundMod.PKG.equals(packageName)) {
            mods.add(WundergroundMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.colorremap.ColorRemapMod.handles(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.colorremap.ColorRemapMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.alexa.AlexaColorMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.alexa.AlexaColorMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.colorremap.PayloadDumperMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.colorremap.PayloadDumperMod.class);   // card e tab attivo (Compose, colori di sistema)
        }
        if (LogFoxMod.PKG.equals(packageName)) {
            mods.add(LogFoxMod.class);
        }
        if (PermissionDialogMod.PKG.equals(packageName)) {
            mods.add(PermissionDialogMod.class);
        }
        if (it.tugaia56.obsidian.xposed.hooks.otapulse.OtaPulseMod.PKG.equals(packageName)) {
            mods.add(it.tugaia56.obsidian.xposed.hooks.otapulse.OtaPulseMod.class);
        }
        if (ACalendarPlusMod.PKG.equals(packageName)) {
            mods.add(ACalendarPlusMod.class);
        }
        if (Constants.Packages.FRAMEWORK.equals(packageName)) {
            mods.add(LockScreenPowerMenuMod.class);
        }
        if (Constants.Packages.LAUNCHER.equals(packageName)) {
            mods.add(LauncherMod.class);
            mods.add(LauncherCardBackgroundMod.class);
            mods.add(it.tugaia56.obsidian.xposed.hooks.launcher.LauncherRecentsButtonMod.class);   // pulsante Chiudi delle recenti
        }
        // interruttori AndroidX/Material (SwitchCompat, MaterialSwitch) nello stile scelto, in ogni app dove il modulo e' attivo
        mods.add(it.tugaia56.obsidian.xposed.hooks.settings.SwitchCompatMod.class);
        return mods;
    }
}

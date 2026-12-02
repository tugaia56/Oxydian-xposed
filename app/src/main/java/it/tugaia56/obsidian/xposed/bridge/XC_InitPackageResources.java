package it.tugaia56.obsidian.xposed.bridge;

import android.content.res.Resources;

/**
 * Le API 102 non hanno piu' la sostituzione delle risorse: resta solo il nome del pacchetto, che il codice usa per
 * decidere dove applicare le sue sostituzioni (fatte con DimenReplacer e DrawableReplacer).
 */
public final class XC_InitPackageResources {

    private XC_InitPackageResources() {}

    public static final class InitPackageResourcesParam {
        public final String packageName;
        /** Non c'e' piu' un oggetto risorse dell'app a questo punto: sempre null. */
        public final Resources res = null;

        public InitPackageResourcesParam(String packageName) {
            this.packageName = packageName;
        }
    }
}

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Load keystore credentials from project-root keystore.properties (gitignored)
val keystoreProps = Properties()
val keystoreFile = rootProject.file("keystore.properties")
if (keystoreFile.exists()) keystoreProps.load(keystoreFile.inputStream())

android {
    namespace   = "it.tugaia56.obsidian"
    compileSdk  = 34
    defaultConfig {
        applicationId  = "it.tugaia56.oxydian"
        minSdk         = 31
        targetSdk      = 34
        versionCode    = 119
        versionName    = "1.1.17"
        buildConfigField("int", "MIN_SDK_VERSION", "$minSdk")
    }
    // Due file dello stesso modulo (stesso pacchetto e stessa firma, non si installano insieme): l'elenco "consigliate" di
    // LSPosed e' scritto nell'APK e non puo' cambiare da ROM a ROM. "oos" = OxygenOS/ColorOS, tutto l'ambito consigliato;
    // "aosp" = Android puro (crDroid, ecc.), solo Impostazioni (vedi src/aosp/res/values/arrays.xml).
    flavorDimensions += "rom"
    productFlavors {
        create("oos") { dimension = "rom" }
        create("aosp") { dimension = "rom" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures { viewBinding = true; buildConfig = true }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists()) {
                storeFile     = file(keystoreProps["storeFile"]     as String)
                storePassword = keystoreProps["storePassword"]      as String
                keyAlias      = keystoreProps["keyAlias"]           as String
                keyPassword   = keystoreProps["keyPassword"]        as String
            }
        }
    }

    buildTypes {
        release {
            signingConfig  = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // Estrae i .so su disco invece di mmap-parli dall'APK — serve al compilatore overlay
    // (icon pack Impostazioni) per poter symlinkare libaapt2.so/libzipalign.so come binari
    // eseguibili in un percorso reale (BinaryInstaller.symLinkBinaries). Le esclusioni
    // evitano i classici conflitti "more than one file found" con BouncyCastle (usata dal
    // firmatore APK custom).
    packaging {
        jniLibs.excludes += setOf(
            "/META-INF/*",
            "/META-INF/versions/**",
            "/org/bouncycastle/**"
        )
        resources.excludes += setOf(
            "/META-INF/*",
            "/META-INF/versions/**",
            "/org/bouncycastle/**"
        )
        jniLibs.useLegacyPackaging = true
    }

    // Rename output APK to Oxydian-debug.apk / Oxydian-OxygenOS-release-<version>.apk (oos) e Oxydian-Android-debug.apk / Oxydian-Android-release-<version>.apk (aosp)
    // (debug stays unversioned — reinstall.bat/the "reinstall" task below reference it by that fixed name)
    applicationVariants.all {
        val variant = this
        val suffix = if (variant.buildType.name == "release") "-${variant.versionName}" else ""
        // release: Oxydian-OxygenOS-release-<v>.apk / Oxydian-Android-release-<v>.apk; il debug OxygenOS resta Oxydian-debug.apk (nome fisso, vedi reinstall)
        val prefix = if (variant.flavorName == "aosp") "Oxydian-Android"
                     else if (variant.buildType.name == "release") "Oxydian-OxygenOS" else "Oxydian"
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            output.outputFileName = "$prefix-${variant.buildType.name}$suffix.apk"
        }
    }
}
// ── Indice della ricerca ─────────────────────────────────────────────────────
// Le voci di ogni pagina sono scritte nel codice: a ogni compilazione si leggono i sorgenti e si scrive
// assets/search_index.tsv (pagina, nome stringa del titolo, della descrizione, del titolo pagina), cosi'
// la ricerca trova anche le singole opzioni e non resta indietro quando se ne aggiungono.
val searchIndexDir = layout.buildDirectory.dir("generated/searchIndex/assets")
val generateSearchIndex = tasks.register("generateSearchIndex") {
    val sources = file("src/main/java/it/tugaia56/obsidian/ui")
    inputs.dir(sources)
    outputs.dir(searchIndexDir)
    doLast {
        // pagine che sono solo elenchi di altre pagine: le loro righe arrivano dai titoli di navigazione
        val hubs = setOf("HomeFragment", "DstTabFragment", "GestioneModsTabFragment", "ImpostazioniTabFragment",
                "AppsFragment", "WipFragment", "ClockChipStyleFragment")
        // pagine che vogliono dei parametri: il risultato apre quella che le contiene
        val parents = mapOf(
                "ClockStylePickerFragment" to "ClockStyleFragment",
                "QsFolderEditFragment" to "QsFoldersFragment",
                "GradientStopsFragment" to "GradientBorderFragment")
        val extra = Regex("_(summary|desc|hint|toast|msg|message|confirm|error)$")
        val files = sources.walkTopDown().filter { it.isFile && it.extension == "java" }.toList()

        val nav = Regex("(?:new (?:[\\w.]+\\.)?(\\w+Fragment)\\(\\)|(\\w+Fragment)::new)\\s*,\\s*getString\\(\\s*R\\.string\\.(\\w+)")
        val pageTitles = linkedMapOf<String, String>()
        files.forEach { f ->
            nav.findAll(f.readText()).forEach { m ->
                val page = m.groupValues[1].ifEmpty { m.groupValues[2] }
                pageTitles.putIfAbsent(page, m.groupValues[3])
            }
        }
        // righe scritte al contrario: titolo, poi la pagina
        val navAfter = Regex("getString\\(\\s*R\\.string\\.(\\w+)\\)\\s*,\\s*(\\w+Fragment)::new")
        files.forEach { f ->
            navAfter.findAll(f.readText()).forEach { m ->
                if (!extra.containsMatchIn(m.groupValues[1])) pageTitles.putIfAbsent(m.groupValues[2], m.groupValues[1])
            }
        }

        val rows = linkedSetOf<String>()
        pageTitles.forEach { (page, title) ->
            if (page !in hubs) rows.add(listOf(page, title, "${title}_summary", title).joinToString("\t"))
        }
        // Solo le righe vere delle pagine: la stringa deve essere il titolo di una riga (...Item, ...Switch, ...Row,
        // slider, titolo di sezione). Pulsanti dei dialoghi, scelte di un elenco ("Nessuno") e messaggi restano fuori.
        val rowCall = Regex("(?i)(item|switch|row|header|slider|sw|switchrefresh)$")
        val notRows = setOf("none", "default_value", "cancel", "apply", "close", "delete_button", "reset", "yes", "no")
        fun enclosingCall(text: String, at: Int): Pair<String, Int> {
            var depth = 0
            var i = at - 1
            while (i >= 0 && at - i < 600) {
                val c = text[i]
                if (c == ')' || c == '}') depth++
                else if (c == '(' || c == '{') {
                    if (depth == 0) {
                        var start = i
                        while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
                        return text.substring(start, i) to i
                    }
                    depth--
                }
                i--
            }
            return "" to -1
        }
        val ref = Regex("(?<![\\w.])R\\.string\\.(\\w+)")
        files.filter { it.name.endsWith("Fragment.java") }.sortedBy { it.name }.forEach { f ->
            val name = f.nameWithoutExtension
            if (name in hubs) return@forEach
            val page = parents[name] ?: name
            val text = f.readText()
            val found = ref.findAll(text).toList()
            found.forEachIndexed { i, m ->
                val title = m.groupValues[1]
                if (title in notRows || extra.containsMatchIn(title)) return@forEachIndexed
                var at = m.range.first
                var (call, open) = enclosingCall(text, at)
                if (call == "getString") { at = open - call.length; enclosingCall(text, at).let { call = it.first; open = it.second } }
                if (call == "of" && text.substring(maxOf(0, open - 60), open).contains("SectionTitleAdapter")) call = "header"
                if (!rowCall.containsMatchIn(call)) return@forEachIndexed
                // il titolo e' il primo testo della riga: quelli dopo sono descrizioni o valori
                if (open >= 0 && ref.containsMatchIn(text.substring(open, m.range.first))) return@forEachIndexed
                val next = found.getOrNull(i + 1)?.groupValues?.get(1)
                val summary = if (next != null && extra.containsMatchIn(next)) next else "${title}_summary"
                rows.add(listOf(page, title, summary, pageTitles[page] ?: "").joinToString("\t"))
            }
        }
        val out = searchIndexDir.get().asFile
        out.mkdirs()
        out.resolve("search_index.tsv").writeText(rows.joinToString("\n"))
    }
}
// AGP non accetta un Provider qui: si passa la cartella, la dipendenza e' su preBuild
android.sourceSets.getByName("main").assets.srcDir(searchIndexDir.get().asFile)
tasks.named("preBuild") { dependsOn(generateSearchIndex) }

// ── reinstall: disinstalla + installa clean (evita il deploy incrementale di Studio) ──
tasks.register("reinstall") {
    group       = "install"
    description = "Disinstalla l'app e reinstalla l'APK debug via ADB"
    dependsOn("assembleOosDebug")
    doLast {
        val apk = "${projectDir}/build/outputs/apk/oos/debug/Oxydian-debug.apk"
        fun adb(vararg args: String) {
            ProcessBuilder(listOf("adb") + args.toList())
                .inheritIO().start().waitFor()
        }
        adb("uninstall", "it.tugaia56.obsidian") // ignora errore se non installata
        adb("install", "-r", apk)
        println("Oxydian reinstallata. Premi 'Riavvia SystemUI' nell'app.")
    }
}

dependencies {
    // Xposed API — local jar only, not from Maven
    compileOnly(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar"))))

    implementation(libs.android.appcompat)
    implementation(libs.android.material)
    implementation(libs.android.recyclerview)
    // la scelta delle emoji per l'icona delle cartelle della tendina
    implementation("androidx.emoji2:emoji2-emojipicker:1.5.0") {
        // serve solo a chi fornisce le "recenti" con Guava: si porterebbe dietro tutta la libreria
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-guava")
    }
    implementation(libs.eventbus)
    implementation(libs.colorpicker)
    implementation(libs.libsu.core)
    implementation(libs.libsu.service)
    implementation(libs.remotepreferences)
    implementation(libs.android.documentfile)
    implementation(libs.android.biometric)
    implementation(libs.lottie)
    implementation(libs.work.runtime)
    implementation("com.vanniktech:android-image-cropper:4.7.0")
}

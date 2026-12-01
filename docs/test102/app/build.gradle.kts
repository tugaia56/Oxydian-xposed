plugins { id("com.android.application") }

android {
    namespace = "it.tugaia56.test102"
    compileSdk = 34
    defaultConfig {
        applicationId = "it.tugaia56.test102"
        minSdk = 31
        targetSdk = 34
        versionCode = 1
        versionName = "1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

android { sourceSets.getByName("main").java.srcDir("../../../app/src/main/java/it/tugaia56/obsidian/xposed/bridge") }

dependencies { compileOnly(files("../../../app/libs/libxposed-api-102.jar")) }

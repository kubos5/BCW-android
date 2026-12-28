import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/** Una chiave fuori dalla repo, descritta da un file `.properties` (storeFile, storePassword, keyAlias, keyPassword). */
fun signingKey(name: String): Properties? = rootProject.file(name).takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

// Chiave di caricamento per il Play Store: `keystore.properties` nella cartella principale. Vedi docs/play-store.md.
val uploadKey = signingKey("keystore.properties")
// Chiave fissa degli APK delle release di GitHub: `github-signing.properties` nella cartella principale (sul Mac o
// scritto dal workflow `.github/workflows/release.yml` con i secret della repo). Vedi docs/firma.md.
val githubKey = signingKey("github-signing.properties")

/**
 * Una nightly: la build GitHub di una funzione in lavorazione, compilata da `.github/workflows/nightly.yml` che passa
 * queste variabili d'ambiente. Senza, la build è quella stabile. Vedi docs/nightly.md.
 */
class NightlyBuild(val category: String, val number: Int, val name: String, val base: String) {
    /**
     * Quello dell'ultima stabile (`base`), non uno suo: Android rifiuta un APK con un numero più basso di quello
     * installato, e così si passa da una prova all'altra e si torna alla stabile senza disinstallare. Mai meno della
     * 5.0, la prima versione con le nightly: prima che esca, le prove stanno sopra le sue build.
     */
    val versionCode: Int = base.split('.').map(String::toInt).let { v ->
        v[0] * 10_000 + v.getOrElse(1) { 0 } * 100 + v.getOrElse(2) { 0 }
    }.coerceAtLeast(50_000)
}

val nightly: NightlyBuild? = providers.environmentVariable("BCW_NIGHTLY_CATEGORY").orNull?.ifBlank { null }?.let { category ->
    fun value(name: String) = providers.environmentVariable("BCW_NIGHTLY_$name").orNull?.ifBlank { null } ?: error("Nightly: manca BCW_NIGHTLY_$name")
    NightlyBuild(category, value("NUMBER").toInt(), value("NAME"), value("BASE"))
}

android {
    namespace = "com.bcw.classeviva"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.bcw.classeviva"
        minSdk = 26
        targetSdk = 36
        versionCode = 50000
        versionName = "5.0"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        for ((name, key) in listOf("upload" to uploadKey, "github" to githubKey)) if (key != null) create(name) {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }

    // Due build dalla stessa base di codice, come su iOS (`BuildVariant`), con lo stesso ID:
    // - github: tutto sbloccato, menu di debug e aggiornamento dalle release di GitHub (`src/github`);
    // - playStore: orario, widget e lezione in corso con BCW+, acquisto con Google Play (`src/playStore`).
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            isDefault = true
            buildConfigField("boolean", "PLAY_STORE", "false")
            // La chiave fissa delle release, se c'è: chi ha installato un APK di GitHub aggiorna sopra senza
            // disinstallare. Senza, la chiave di debug, così la release si compila e si installa lo stesso.
            signingConfig = signingConfigs.findByName("github") ?: signingConfigs.getByName("debug")
            nightly?.let {
                versionCode = it.versionCode
                versionName = "${defaultConfig.versionName}-nightly.${it.category}.${it.number}"
            }
            fun quoted(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
            buildConfigField("String", "NIGHTLY_CATEGORY", quoted(nightly?.category.orEmpty()))
            buildConfigField("int", "NIGHTLY_NUMBER", "${nightly?.number ?: 0}")
            buildConfigField("String", "NIGHTLY_NAME", quoted(nightly?.name.orEmpty()))
            buildConfigField("String", "NIGHTLY_BASE", quoted(nightly?.base.orEmpty()))
        }
        create("playStore") {
            dimension = "store"
            buildConfigField("boolean", "PLAY_STORE", "true")
            // Per la Play Console serve la chiave di caricamento. Senza, quella delle release di GitHub (per l'APK
            // `BCW_v…_PLAYSTORE.apk` che il workflow allega) o quella di debug, per provare la build sul telefono.
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.findByName("github")
                ?: signingConfigs.getByName("debug")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // La firma è quella della variante (qui sopra).
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = false
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
        jniLibs {
            // Il modello da scaricare funziona solo con i processori a 64 bit dei telefoni (`GemmaModel.isSupported`).
            excludes += setOf("**/armeabi-v7a/libLiteRt.so", "**/x86/libLiteRt.so", "**/x86_64/libLiteRt.so", "**/x86_64/liblitertlm_jni.so")
            // Compresse nell'APK: le release di GitHub si scaricano intere, e così pesano la metà.
            useLegacyPackaging = true
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        // Le prove dell'interfaccia girano con Robolectric e hanno bisogno delle risorse (caratteri, stringhe).
        unitTests.isIncludeAndroidResources = true
    }
}

// Google Play riconosce l'app dall'ID: la debug del Play Store tiene quello vero (senza `.debug`), altrimenti
// prezzo e acquisto di BCW+ non arrivano mai.
androidComponents {
    onVariants(selector().withFlavor("store" to "playStore").withBuildType("debug")) {
        it.applicationId.set("com.bcw.classeviva")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.browser)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.materialkolor.mcu)
    // Funzioni intelligenti (`data/smart/engine`): Gemini Nano e il modello da scaricare.
    implementation(libs.mlkit.genai.prompt)
    // LiteRT-LM entra solo alla fine, senza le sue dipendenze: è compilata con un Kotlin e un Java più nuovi di quelli di
    // BCW, quindi si usa per nome (`GemmaBridge`). La parte per la scheda grafica non serve.
    runtimeOnly(libs.litertlm.android) { isTransitive = false }
    runtimeOnly(libs.litert.ynnpack) { isTransitive = false }
    "playStoreImplementation"(libs.google.play.billing)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

tasks.withType<Test>().configureEach {
    jvmArgs("-Duser.timezone=Europe/Rome", "-Duser.language=it", "-Duser.country=IT")
}

// Un bundle firmato con la chiave di debug la Play Console lo rifiuta: meglio saperlo subito.
tasks.matching { it.name == "bundlePlayStoreRelease" }.configureEach {
    val signed = uploadKey != null
    doLast {
        if (!signed) logger.warn("ATTENZIONE: manca keystore.properties, il bundle è firmato con la chiave di debug e la Play Console lo rifiuta (docs/play-store.md).")
    }
}

// `./gradlew launchDebug`: installa la build debug (GitHub) e la avvia. La debug ha l'ID `com.bcw.classeviva.debug`
// (vedi applicationIdSuffix), non `com.bcw.classeviva` che è quello della release: con l'ID sbagliato
// `am start` risponde "Activity class ... does not exist".
val debugActivity = "com.bcw.classeviva.debug/com.bcw.classeviva.MainActivity"
tasks.register<Exec>("launchDebug") {
    group = "application"
    description = "Installa la build debug (GitHub) sul dispositivo e la avvia."
    dependsOn("installGithubDebug")
    // sdk.dir in local.properties è scritto con i ':' e i '\' escapati (es. C\:\\Users\\...).
    val sdkDir = rootProject.file("local.properties").readLines()
        .first { it.startsWith("sdk.dir=") }.substringAfter("=")
        .replace("\\:", ":").replace("\\\\", "\\")
    val adbName = if (System.getProperty("os.name").startsWith("Windows")) "adb.exe" else "adb"
    commandLine(rootProject.file("$sdkDir/platform-tools/$adbName").absolutePath, "shell", "am", "start", "-n", debugActivity)
}

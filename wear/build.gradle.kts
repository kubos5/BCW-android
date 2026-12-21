import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

/** Le stesse chiavi dell'app per il telefono (vedi app/build.gradle.kts). */
fun signingKey(name: String): Properties? = rootProject.file(name).takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

val uploadKey = signingKey("keystore.properties")
val githubKey = signingKey("github-signing.properties")

// BCW Companion per Wear OS (4.2): l'app dell'orologio, con i componenti di Material 3 per Wear OS. Dati e logica
// stanno in :core, gli stessi del telefono.
android {
    namespace = "com.bcw.classeviva.wear"
    compileSdk = 36

    defaultConfig {
        // Stesso ID (e stessa firma) dell'app per il telefono: il Data Layer collega solo app uguali, e sul Play
        // Store le due app sono una scheda sola, quindi BCW+ vale per tutte e due.
        applicationId = "com.bcw.classeviva"
        minSdk = 30
        targetSdk = 36
        // Sul Play Store ogni versione vuole un codice diverso anche tra telefono e orologio: 50 in più, dove le
        // versioni del telefono (MAGGIORE*10000 + MINORE*100 + PATCH) non arrivano.
        versionCode = libs.versions.bcwCode.get().toInt() + 50
        versionName = libs.versions.bcw.get()
    }

    signingConfigs {
        for ((name, key) in listOf("upload" to uploadKey, "github" to githubKey)) if (key != null) create(name) {
            storeFile = rootProject.file(key.getProperty("storeFile"))
            storePassword = key.getProperty("storePassword")
            keyAlias = key.getProperty("keyAlias")
            keyPassword = key.getProperty("keyPassword")
        }
    }

    // Le stesse due build del telefono, firmate allo stesso modo.
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            isDefault = true
            manifestPlaceholders["standalone"] = true
            signingConfig = signingConfigs.findByName("github") ?: signingConfigs.getByName("debug")
        }
        create("playStore") {
            dimension = "store"
            // Qui si accede solo con il telefono (`typesCredentials`): per Google non è un'app autonoma.
            manifestPlaceholders["standalone"] = false
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.findByName("github")
                ?: signingConfigs.getByName("debug")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

// Come sul telefono: la debug del Play Store tiene l'ID vero, altrimenti BCW+ non arriva mai.
androidComponents {
    onVariants(selector().withFlavor("store" to "playStore").withBuildType("debug")) {
        it.applicationId.set("com.bcw.classeviva")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.work.runtime.ktx)
    // Solo Material 3 per Wear OS: mai `androidx.compose.material3` (telefono) né il vecchio `wear.compose:compose-material`.
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.wear.ambient)
    implementation(libs.androidx.wear.remote.interactions)
    implementation(libs.androidx.wear.complications)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.expression)
    implementation(libs.androidx.wear.protolayout.material3)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    // Disegna i riquadri come fa il sistema (`SurfacesTest`, anche le anteprime in res/drawable-nodpi): nella debug
    // perché servono anche le sue risorse.
    debugImplementation(libs.androidx.wear.tiles.renderer)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.wear.tiles.testing)
}

tasks.withType<Test>().configureEach {
    // Le classi di prove dell'interfaccia sono indipendenti: una per processo, insieme.
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    jvmArgs("-Duser.timezone=Europe/Rome", "-Duser.language=it", "-Duser.country=IT")
}

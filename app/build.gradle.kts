import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.ktlint)
}

// Optional release signing: create keystore.properties (not in git) with
// storeFile, storePassword, keyAlias, keyPassword.
// Addendum 02: the local duel needs sockets, so the offline build gets INTERNET too (restricted to local addresses in
// code). `-Pvolab.offlineDuel=false` builds an offline APK without the duel and without any network permission.
val offlineDuel = (findProperty("volab.offlineDuel") as String?)?.toBoolean() ?: true

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "de.volab.app"
    compileSdk {
        // Compose 1.13 requires compile SDK 37.1+. targetSdk stays 37 (runtime behaviour).
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "de.volab.app"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.0"
        testInstrumentationRunner = "de.volab.app.HiltTestRunner"
        // Tier 2 (on-device AI, Gemini Nano): alpha/beta API, so it can be switched off for a build in one place.
        buildConfigField("boolean", "ON_DEVICE_AI", "true")
        // Address for "Wort melden" (reports of unsuitable AI suggestions); set volab.contactEmail in gradle.properties.
        val contactEmail = (findProperty("volab.contactEmail") as String?).orEmpty().trim()
        require(contactEmail.isEmpty() || Regex("[^@\\s\"]+@[^@\\s\"]+\\.[^@\\s\"]+").matches(contactEmail)) { "volab.contactEmail" }
        buildConfigField("String", "CONTACT_EMAIL", "\"$contactEmail\"")
    }

    // Addendum 01 §4: `full` = with online AI (Tier 3) and INTERNET; `offline` = neither, verifiably no network.
    // Both share all other code. The offline APK gets its own ID so both can be installed side by side.
    flavorDimensions += "network"
    productFlavors {
        create("full") {
            dimension = "network"
            buildConfigField("boolean", "ONLINE_AI", "true")
            buildConfigField("boolean", "DUEL_ENABLED", "true")
        }
        create("offline") {
            dimension = "network"
            applicationIdSuffix = ".offline"
            versionNameSuffix = "-offline"
            buildConfigField("boolean", "ONLINE_AI", "false")
            buildConfigField("boolean", "DUEL_ENABLED", offlineDuel.toString())
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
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

    androidResources {
        generateLocaleConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
    }

    sourceSets {
        // Room schemas for MigrationTestHelper (instrumented tests).
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        // Offline without duel: a manifest that removes every network permission.
        if (!offlineDuel) getByName("offline").manifest.srcFile("src/offlineNoNetwork/AndroidManifest.xml")
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        checkReleaseBuilds = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
        )
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

ktlint {
    android.set(true)
    filter {
        exclude { it.file.path.contains("/build/") }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.biometric)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.adaptive)
    implementation(libs.adaptive.layout)
    implementation(libs.adaptive.navigation)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.viewmodel.compose)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    // Online AI client only in `full`; `offline` does not contain an HTTP client at all.
    "fullImplementation"(libs.okhttp)

    implementation(libs.tink.android)
    implementation(libs.bouncycastle.prov)

    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.face.detection)
    // Offline import: which column is which language (bundled model, no download).
    implementation(libs.mlkit.language.id)
    // Tier 2 (Addendum 01): Gemini Nano on the device via AICore. Behind OnDeviceLlm and Features.ON_DEVICE_AI.
    implementation(libs.mlkit.genai.prompt)
    // Vokabeln per QR-Code teilen: ML Kit liest QR-Codes auf dem Gerät (gebündeltes Modell, kein Nachladen,
    // Telemetrie wie bei den anderen ML-Kit-Teilen abgeschaltet). ZXing (Apache 2.0, reines Java, keine
    // Berechtigungen) erzeugt die Codes; im Unit-Test liest es sie zur Kontrolle auch zurück.
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.zxing.core)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.junit)
    "testFullImplementation"(libs.okhttp.mockwebserver)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.espresso.intents)
    androidTestImplementation(libs.truth)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.room.testing)
    kspAndroidTest(libs.hilt.compiler)
}

// Hilt 2.61 bundles kotlin-metadata-jvm 2.4, which cannot read Kotlin 2.5 class metadata.
// Force the matching version on all (annotation processor) classpaths.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
            useVersion(libs.versions.kotlin.get())
            because("Kotlin 2.5 metadata support for Hilt")
        }
    }
}

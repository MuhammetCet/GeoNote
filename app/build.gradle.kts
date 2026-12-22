import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    id("androidx.navigation.safeargs.kotlin")
    id("kotlin-kapt")
    id("dagger.hilt.android.plugin")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
}

// Yayın imzası: keystore.properties (git'e girmez, örnek: keystore.properties.example) varsa kullanılır.
// Dosya yoksa release derlemesi imzasız çıkar; debug derlemesi etkilenmez.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasReleaseKeystore = keystoreProps.getProperty("storeFile") != null

// Play Store'daki kalıcı uygulama kimliği (google-services.json'da kayıtlı olmalı; yayından sonra değişmez).
// Eski geliştirme kurulumunu güncellemek için: ./gradlew :app:installDebug -PappId=com.example.geonote
val appId = (findProperty("appId") as String?) ?: "com.muhammetcett0.geonote"

android {
    testOptions {
        unitTests.isReturnDefaultValues = true // Log.e gibi Android çağrıları birim testte sessizce geçsin
    }
    namespace = "com.example.geonote"
    compileSdk = 36

    defaultConfig {
        applicationId = appId
        minSdk = 24
        targetSdk = 36 // Google Play yeni uygulamalarda API 36 ister
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Harita anahtarı local.properties'ten okunur (git'e girmez)
        val localProps = Properties().apply {
            val f = rootProject.file("local.properties")
            if (f.exists()) f.inputStream().use { load(it) }
        }
        manifestPlaceholders["MAPS_API_KEY"] = localProps.getProperty("MAPS_API_KEY", "")
    }

    buildFeatures {
        viewBinding = true
        dataBinding = true
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            manifestPlaceholders["crashlyticsEnabled"] = "false" // geliştirirken rapor gönderilmez
        }
        release {
            manifestPlaceholders["crashlyticsEnabled"] = "true"
            // Eşleme dosyası yalnız imzalı ve çevrimiçi yayın derlemesinde yüklenir; yoksa derleme ağa çıkmaz
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = hasReleaseKeystore && !gradle.startParameter.isOffline
            }
            if (hasReleaseKeystore) signingConfig = signingConfigs.getByName("release")
            // Yayın sürümünde kod küçültülür ve karıştırılır, kullanılmayan kaynaklar atılır
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    // --- Hilt ---
    implementation("com.google.dagger:hilt-android:2.51.1")
    implementation(libs.androidx.recyclerview)
    kapt("com.google.dagger:hilt-android-compiler:2.51.1")

    // --- Navigation (Hata veren libs kısımları silindi) ---
    implementation("androidx.navigation:navigation-fragment-ktx:2.7.7")
    implementation("androidx.navigation:navigation-ui-ktx:2.7.7")

    // --- ViewModel & Lifecycle ---
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("androidx.activity:activity-ktx:1.9.1")

    // --- Room Database ---
    val roomVersion = "2.7.2"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    kapt("androidx.room:room-compiler:$roomVersion")

    // --- Firebase ---
    implementation(platform("com.google.firebase:firebase-bom:33.2.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-firestore-ktx")
    implementation("com.google.firebase:firebase-crashlytics-ktx")
    // Geohash: Keşfet ekranında harita bölgesine göre sorgu
    implementation("com.firebase:geofire-android-common:3.2.0")

    // --- Google Maps & Location ---
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // --- Coroutines ---
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // --- Varsayılan Kütüphaneler ---
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    androidTestImplementation("androidx.room:room-testing:2.7.2")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
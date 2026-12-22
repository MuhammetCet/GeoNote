plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false

    // Hilt Plugin
    id("com.google.dagger.hilt.android") version "2.51.1" apply false

    // Firebase / Google Services Plugin (google-services.json dosyasını okur)
    id("com.google.gms.google-services") version "4.4.2" apply false

    // Crashlytics: yayın sürümündeki çökme raporları
    id("com.google.firebase.crashlytics") version "3.0.2" apply false

    // Navigation SafeArgs Plugin
    id("androidx.navigation.safeargs.kotlin") version "2.7.7" apply false
}
plugins {
    alias(libs.plugins.android.library)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

android {
    namespace = "io.github.fluxism.wattwatch.hiddenapi"
    compileSdk = 37
}

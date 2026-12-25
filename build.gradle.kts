plugins {
    alias(libs.plugins.android.application) apply false
    // Also sets the Kotlin version that AGP's built-in Kotlin uses in :phone and :deck.
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

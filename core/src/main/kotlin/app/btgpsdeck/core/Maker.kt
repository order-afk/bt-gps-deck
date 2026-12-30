package app.btgpsdeck.core

/**
 * Who made the device, as far as it matters for keeping an app alive: each has settings of its own for that. [onAppPage]:
 * they are found from the app's own page in the settings, and otherwise from the first page of the settings.
 */
enum class Maker(val onAppPage: Boolean) {
    HUAWEI(false), SAMSUNG(false), XIAOMI(true), LENOVO(true), OTHER(true),
}

/** From what Android says about itself: `Build.MANUFACTURER` and `Build.BRAND`. */
fun makerOf(manufacturer: String, brand: String): Maker {
    val names = listOf(manufacturer.lowercase(), brand.lowercase())
    return when {
        "huawei" in names -> Maker.HUAWEI
        "samsung" in names -> Maker.SAMSUNG
        names.any { it == "xiaomi" || it == "redmi" || it == "poco" } -> Maker.XIAOMI
        "lenovo" in names -> Maker.LENOVO
        else -> Maker.OTHER
    }
}

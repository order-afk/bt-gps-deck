package app.btgpsdeck.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MakerTest {
    @Test
    fun `brand is known by the name of the maker or of the brand, however it is written`() {
        for ((names, maker) in listOf(
            ("HUAWEI" to "HUAWEI") to Maker.HUAWEI,
            ("HUAWEI" to "HONOR") to Maker.HUAWEI, // An older Honor runs EMUI.
            ("HONOR" to "HONOR") to Maker.OTHER, // A newer one does not.
            ("samsung" to "samsung") to Maker.SAMSUNG,
            ("Xiaomi" to "POCO") to Maker.XIAOMI,
            ("Xiaomi" to "Redmi") to Maker.XIAOMI,
            ("LENOVO" to "Lenovo") to Maker.LENOVO,
            ("Google" to "google") to Maker.OTHER,
        )) {
            assertEquals("$names", maker, makerOf(names.first, names.second))
        }
    }
}

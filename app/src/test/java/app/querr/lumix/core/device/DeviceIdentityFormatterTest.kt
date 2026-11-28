package app.querr.lumix.core.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIdentityFormatterTest {

    @Test
    fun `formats device name without duplicating brand`() {
        assertEquals("Xiaomi 24040RN64Y", DeviceIdentityFormatter.formatDeviceName("xiaomi", "24040RN64Y"))
        assertEquals("Xiaomi 14 Pro", DeviceIdentityFormatter.formatDeviceName("Xiaomi", "Xiaomi 14 Pro"))
        assertEquals("Samsung SM-S928B", DeviceIdentityFormatter.formatDeviceName("samsung", "SM-S928B"))
        assertEquals("LG V60", DeviceIdentityFormatter.formatDeviceName("LG", "V60"))
    }

    @Test
    fun `sanitizes non-ASCII and Cyrillic characters for OkHttp headers`() {
        val sanitized = DeviceIdentityFormatter.sanitizeHeaderValue("Телефон Xiaomi 🚀\n\t14")
        assertEquals("Telefon Xiaomi 14", sanitized)
        assertTrue(sanitized.all { it.code in 0x20..0x7E })
    }
}

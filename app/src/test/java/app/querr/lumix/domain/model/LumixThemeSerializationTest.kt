package app.querr.lumix.domain.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LumixThemeSerializationTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun `round-trips LumixTheme JSON without palette`() {
        val original = LumixTheme(
            id = "custom-1",
            name = "Ocean Breeze",
            isDynamic = false,
            seedColor = 0xFF006A6AL,
            isDark = true,
            isExpressiveMaterialYou = true,
            wallpaperPath = "/data/user/0/app.querr.lumix/files/wallpapers/wp_1.jpg",
            wallpaperAlpha = 0.30f,
        )

        val encoded = json.encodeToString(LumixTheme.serializer(), original)
        assertFalse(encoded.contains("palette"))

        val decoded = json.decodeFromString(LumixTheme.serializer(), encoded)
        assertEquals(original.id, decoded.id)
        assertEquals(original.name, decoded.name)
        assertEquals(original.seedColor, decoded.seedColor)
        assertEquals(original.isDark, decoded.isDark)
        assertEquals(original.isExpressiveMaterialYou, decoded.isExpressiveMaterialYou)
        assertEquals(original.wallpaperPath, decoded.wallpaperPath)
        assertEquals(original.wallpaperAlpha, decoded.wallpaperAlpha, 0.001f)
        assertNull(decoded.palette)
    }
}

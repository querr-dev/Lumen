package app.querr.lumix.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSelectExclusionRulesTest {

    @Test
    fun `auto excludes servers matching LTE, Obhod, and Belye Spiski keywords`() {
        assertTrue(AutoSelectExclusionRules.matchesAutoExcludeKeyword("🇩🇪 Germany LTE Mobile"))
        assertTrue(AutoSelectExclusionRules.matchesAutoExcludeKeyword("Обход блокировок RU"))
        assertTrue(AutoSelectExclusionRules.matchesAutoExcludeKeyword("NL · Белые списки #1"))
        assertFalse(AutoSelectExclusionRules.matchesAutoExcludeKeyword("🇩🇪 Frankfurt 01"))
    }

    @Test
    fun `respects manual exclude and force-include swipe overrides`() {
        // Auto-excluded LTE server can be force-included by swiping left
        assertTrue(
            AutoSelectExclusionRules.isExcluded(
                profileId = "id-lte",
                profileName = "DE LTE",
                excludedIds = emptySet(),
                forceIncludedIds = emptySet(),
            ),
        )
        assertFalse(
            AutoSelectExclusionRules.isExcluded(
                profileId = "id-lte",
                profileName = "DE LTE",
                excludedIds = emptySet(),
                forceIncludedIds = setOf("id-lte"),
            ),
        )

        // Regular server can be manually excluded by swiping left
        assertTrue(
            AutoSelectExclusionRules.isExcluded(
                profileId = "id-normal",
                profileName = "🇩🇪 Frankfurt 01",
                excludedIds = setOf("id-normal"),
                forceIncludedIds = emptySet(),
            ),
        )
    }
}

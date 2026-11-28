package app.querr.lumix.core.network

/**
 * Determines whether a server profile is excluded from Auto-Select Fastest Server,
 * combining automatic name-keyword rules (`Обход`, `LTE`, `Белые списки`) with user swipe overrides.
 */
object AutoSelectExclusionRules {

    private val autoExcludeKeywords = listOf(
        "обход",
        "lte",
        "белые списки",
        "белый список",
    )

    fun matchesAutoExcludeKeyword(profileName: String): Boolean {
        val lower = profileName.lowercase()
        return autoExcludeKeywords.any { keyword -> lower.contains(keyword) }
    }

    fun isExcluded(
        profileId: String,
        profileName: String,
        excludedIds: Set<String>,
        forceIncludedIds: Set<String>,
    ): Boolean = when {
        profileId in excludedIds -> true
        profileId in forceIncludedIds -> false
        else -> matchesAutoExcludeKeyword(profileName)
    }
}

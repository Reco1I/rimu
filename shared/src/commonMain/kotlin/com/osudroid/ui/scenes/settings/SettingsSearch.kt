package com.osudroid.ui.scenes.settings

/**
 * The options of [sections] whose title or summary contains [query], whatever its case and the spaces around it: the
 * sections and categories that have some, with those alone, in their order. Hidden categories are left out. An empty
 * query matches nothing.
 */
fun filterSettings(
    sections: List<Pair<SettingsSection, List<SettingsCategory>>>,
    query: String
): List<Pair<SettingsSection, List<SettingsCategory>>> {
    val trimmed = query.trim()

    if (trimmed.isEmpty()) {
        return emptyList()
    }

    return sections.mapNotNull { (section, categories) ->
        val matched = categories.mapNotNull { category ->
            if (!category.isVisible) return@mapNotNull null

            val options = category.options.filter { it.matches(trimmed) }
            if (options.isEmpty()) null else category.copy(options = options)
        }

        if (matched.isEmpty()) null else section to matched
    }
}

private fun SettingsOption.matches(query: String) =
    title.contains(query, ignoreCase = true) || summary?.contains(query, ignoreCase = true) == true

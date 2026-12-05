package com.paw.sms.domain.util

object MessagePersonalizer {

    private val placeholderRegex = Regex("\\{([a-zA-Z0-9_\\-\\u0600-\\u06FF]+)\\}")

    fun personalize(
        template: String,
        name: String,
        phone: String,
        customFields: Map<String, String> = emptyMap()
    ): String {
        if (template.isEmpty()) return ""
        val lookup = buildMap {
            customFields.forEach { (k, v) -> put(k.lowercase().trim(), v) }
            put("name", name)
            put("phone", phone)
        }
        return placeholderRegex.replace(template) { match ->
            val key = match.groupValues[1].lowercase().trim()
            lookup[key] ?: match.value
        }
    }

    fun extractPlaceholders(template: String): List<String> {
        return placeholderRegex.findAll(template)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
    }
}

package com.paw.sms.domain.util

data class ParsedRecipientRow(
    val name: String,
    val phone: String,
    val group: String = "Default",
    val customFields: Map<String, String> = emptyMap()
)

object CsvParser {

    fun parseCsv(content: String): List<ParsedRecipientRow> {
        val cleaned = content.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return emptyList()

        val lines = splitCsvRecords(cleaned)
        if (lines.isEmpty()) return emptyList()

        val delimiter = detectDelimiter(lines.first())
        val firstRow = parseLine(lines.first(), delimiter).map { it.trim() }
        val hasHeader = firstRow.any {
            it.equals("phone", ignoreCase = true) ||
                it.equals("mobile", ignoreCase = true) ||
                it.equals("number", ignoreCase = true) ||
                it.equals("tel", ignoreCase = true) ||
                it.equals("name", ignoreCase = true) ||
                it.contains("هاتف") ||
                it.contains("رقم") ||
                it.contains("اسم")
        }

        val headers = if (hasHeader) {
            firstRow
        } else {
            listOf("phone", "name", "group")
        }

        val startIdx = if (hasHeader) 1 else 0
        val phoneIdx = headers.indexOfFirst {
            val h = it.lowercase()
            h in listOf("phone", "mobile", "number", "tel", "telephone", "msisdn") ||
                h.contains("هاتف") || h.contains("رقم") || h.contains("جوال")
        }.let { if (it >= 0) it else 0 }

        val nameIdx = headers.indexOfFirst {
            val h = it.lowercase()
            h in listOf("name", "fullname", "full_name", "contact") || h.contains("اسم")
        }

        val groupIdx = headers.indexOfFirst {
            val h = it.lowercase()
            h in listOf("group", "category", "tag", "list") || h.contains("مجموعة")
        }

        val rows = mutableListOf<ParsedRecipientRow>()
        for (i in startIdx until lines.size) {
            val cols = parseLine(lines[i], delimiter)
            if (cols.all { it.isBlank() }) continue

            val phone = cols.getOrNull(phoneIdx)?.trim().orEmpty()
            if (phone.isEmpty()) continue

            val name = if (nameIdx >= 0) cols.getOrNull(nameIdx)?.trim().orEmpty() else ""
            val group = if (groupIdx >= 0) {
                cols.getOrNull(groupIdx)?.trim().takeUnless { it.isNullOrEmpty() } ?: "Default"
            } else {
                "Default"
            }

            val custom = mutableMapOf<String, String>()
            headers.forEachIndexed { idx, header ->
                if (idx != phoneIdx && idx != nameIdx && idx != groupIdx && header.isNotBlank()) {
                    cols.getOrNull(idx)?.trim()?.let { value ->
                        custom[header] = value
                    }
                }
            }

            rows.add(
                ParsedRecipientRow(
                    name = name,
                    phone = phone,
                    group = group,
                    customFields = custom
                )
            )
        }
        return rows
    }

    fun parseTxtOrBulk(content: String, defaultGroup: String = "Imported"): List<ParsedRecipientRow> {
        val cleaned = content.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return emptyList()

        return cleaned.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split(Regex("[,;\t|]"), limit = 3).map { it.trim() }
                when {
                    parts.size >= 2 && parts[0].any { it.isDigit() } && !parts[1].any { it.isDigit() } ->
                        ParsedRecipientRow(name = parts[1], phone = parts[0], group = parts.getOrNull(2)?.ifBlank { defaultGroup } ?: defaultGroup)
                    parts.size >= 2 && parts[1].any { it.isDigit() } ->
                        ParsedRecipientRow(name = parts[0], phone = parts[1], group = parts.getOrNull(2)?.ifBlank { defaultGroup } ?: defaultGroup)
                    parts[0].any { it.isDigit() } ->
                        ParsedRecipientRow(name = "", phone = parts[0], group = defaultGroup)
                    else -> null
                }
            }
            .toList()
    }

    private fun detectDelimiter(headerLine: String): Char {
        val candidates = listOf(',', ';', '\t', '|')
        return candidates.maxByOrNull { delim -> headerLine.count { it == delim } } ?: ','
    }

    private fun splitCsvRecords(content: String): List<String> {
        val records = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            when {
                ch == '"' -> {
                    inQuotes = !inQuotes
                    current.append(ch)
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && i + 1 < content.length && content[i + 1] == '\n') {
                        i++
                    }
                    if (current.isNotEmpty()) {
                        records.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
            i++
        }
        if (current.isNotEmpty()) {
            records.add(current.toString())
        }
        return records
    }

    private fun parseLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}

package com.example.data.local

import com.example.domain.model.CookbookEntry
import com.example.domain.model.SourcePage

object CookbookExtractor {

    private val headingRegex = Regex("""^(#{1,3}\s+.+|(?:Recipe|Chapter|Section|Guide)\s+\d*[:.\-]?\s*.+)$""", RegexOption.IGNORE_CASE)

    fun extractEntries(pages: List<SourcePage>): List<CookbookEntry> {
        val entries = mutableListOf<CookbookEntry>()
        for (page in pages) {
            val lines = page.text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue

            var currentTitle: String? = null
            val bodyLines = mutableListOf<String>()

            fun flush() {
                val title = currentTitle ?: return
                val cleanTitle = title.replace(Regex("""^#{1,3}\s+"""), "").trim()
                val snippet = bodyLines.firstOrNull()?.take(180).orEmpty()
                val bullets = bodyLines.filter { it.startsWith("•") || it.startsWith("-") || it.startsWith("*") }
                    .map { it.removePrefix("•").removePrefix("-").removePrefix("*").trim() }
                    .take(6)
                entries.add(
                    CookbookEntry(
                        title = cleanTitle.ifBlank { "Page ${page.pageNumber}" },
                        pageNumber = page.pageNumber,
                        snippet = snippet.ifBlank { page.text.take(180).trim() },
                        details = bullets
                    )
                )
                bodyLines.clear()
            }

            for (line in lines) {
                if (headingRegex.matches(line) && line.length in 3..96) {
                    flush()
                    currentTitle = line
                } else if (currentTitle != null) {
                    bodyLines.add(line)
                }
            }
            if (currentTitle != null) {
                flush()
            } else {
                val firstLine = lines.first().take(72)
                entries.add(
                    CookbookEntry(
                        title = firstLine.ifBlank { "Section ${page.pageNumber}" },
                        pageNumber = page.pageNumber,
                        snippet = lines.drop(1).joinToString(" ").take(180).ifBlank { page.text.take(180) }
                    )
                )
            }
        }
        return entries
    }
}

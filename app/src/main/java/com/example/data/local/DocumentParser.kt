package com.example.data.local

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.domain.model.DocumentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.InflaterInputStream
import java.util.zip.ZipInputStream

data class ParsedDocument(
    val title: String,
    val type: DocumentType,
    val localPath: String,
    val sizeBytes: Long,
    val pageCount: Int,
    val pages: List<ParsedPage>,
    val extractionNote: String? = null
)

data class ParsedPage(
    val pageNumber: Int,
    val text: String
)

class DocumentParser(private val context: Context) {

    private val storageDir: File
        get() = File(context.filesDir, "sources").apply { if (!exists()) mkdirs() }

    suspend fun importFromUri(uri: Uri): Result<ParsedDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val (displayName, reportedSize) = queryFileMetadata(uri)
            val mimeType = resolver.getType(uri)
            val docType = DocumentType.fromMimeOrName(mimeType, displayName)
            val cleanTitle = displayName
                .substringBeforeLast('.')
                .ifBlank { "Untitled Document" }

            val targetFile = File(storageDir, "${UUID.randomUUID()}.${docType.extension}")
            val bytesCopied = resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output -> input.copyTo(output) }
            } ?: error("Unable to open the selected document.")

            val sizeBytes = if (reportedSize > 0L) reportedSize else bytesCopied
            val parsed = when (docType) {
                DocumentType.TXT, DocumentType.MD -> parseTxt(targetFile)
                DocumentType.JSON -> parseJsonCookbook(targetFile)
                DocumentType.DOCX -> parseDocx(targetFile)
                DocumentType.PDF -> parsePdf(targetFile)
            }

            ParsedDocument(
                title = cleanTitle,
                type = docType,
                localPath = targetFile.absolutePath,
                sizeBytes = sizeBytes,
                pageCount = parsed.pages.size.coerceAtLeast(1),
                pages = parsed.pages,
                extractionNote = parsed.note
            )
        }
    }

    fun deleteLocalFile(path: String) {
        runCatching {
            val file = File(path)
            if (file.exists() && file.canonicalPath.startsWith(storageDir.canonicalPath)) {
                file.delete()
            }
        }
    }

    private fun queryFileMetadata(uri: Uri): Pair<String, Long> {
        var name = "Document"
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    name = cursor.getString(nameIndex)
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }
        return name to size
    }

    private data class InternalParseResult(
        val pages: List<ParsedPage>,
        val note: String? = null
    )

    private fun parseTxt(file: File): InternalParseResult {
        val rawText = file.readText(Charsets.UTF_8).replace("\r\n", "\n").trim()
        if (rawText.isBlank()) {
            return InternalParseResult(
                pages = listOf(ParsedPage(1, "(This text document is empty.)")),
                note = "Document contains no text."
            )
        }
        return InternalParseResult(pages = paginateText(rawText))
    }

    private fun parseJsonCookbook(file: File): InternalParseResult {
        val raw = file.readText(Charsets.UTF_8).trim()
        if (raw.isBlank()) {
            return InternalParseResult(
                pages = listOf(ParsedPage(1, "(This JSON cookbook is empty.)")),
                note = "Cookbook contains no entries."
            )
        }
        val formatted = runCatching {
            val trimmed = raw.trimStart()
            if (trimmed.startsWith("[")) {
                val array = org.json.JSONArray(raw)
                val pages = mutableListOf<ParsedPage>()
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i)
                    if (item != null) {
                        pages.add(ParsedPage(i + 1, formatJsonCookbookObject(item, i + 1)))
                    } else {
                        pages.add(ParsedPage(i + 1, array.optString(i)))
                    }
                }
                if (pages.isNotEmpty()) return@runCatching pages
            } else if (trimmed.startsWith("{")) {
                val obj = org.json.JSONObject(raw)
                val recipes = obj.optJSONArray("recipes")
                    ?: obj.optJSONArray("entries")
                    ?: obj.optJSONArray("chapters")
                    ?: obj.optJSONArray("items")
                if (recipes != null && recipes.length() > 0) {
                    val pages = mutableListOf<ParsedPage>()
                    for (i in 0 until recipes.length()) {
                        val item = recipes.optJSONObject(i)
                        if (item != null) {
                            pages.add(ParsedPage(i + 1, formatJsonCookbookObject(item, i + 1)))
                        }
                    }
                    if (pages.isNotEmpty()) return@runCatching pages
                }
                return@runCatching paginateText(obj.toString(2))
            }
            paginateText(raw)
        }.getOrDefault(paginateText(raw))

        return InternalParseResult(
            pages = formatted,
            note = "Structured JSON cookbook indexed across ${formatted.size} ${if (formatted.size == 1) "page" else "pages"}."
        )
    }

    private fun formatJsonCookbookObject(obj: org.json.JSONObject, index: Int): String = buildString {
        val title = obj.optString("title")
            .ifBlank { obj.optString("name") }
            .ifBlank { "Entry $index" }
        appendLine("## $title")
        val description = obj.optString("description").ifBlank { obj.optString("summary") }
        if (description.isNotBlank()) {
            appendLine()
            appendLine(description.trim())
        }
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key in setOf("title", "name", "description", "summary")) continue
            val value = obj.opt(key) ?: continue
            appendLine()
            appendLine("${key.replaceFirstChar { it.uppercase() }}:")
            when (value) {
                is org.json.JSONArray -> {
                    for (j in 0 until value.length()) {
                        appendLine("• ${value.optString(j)}")
                    }
                }
                else -> appendLine(value.toString())
            }
        }
    }.trim()

    private fun parseDocx(file: File): InternalParseResult {
        val paragraphs = mutableListOf<String>()
        var foundDocumentXml = false

        FileInputStream(file).use { fis ->
            ZipInputStream(fis).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        foundDocumentXml = true
                        paragraphs.addAll(extractDocxParagraphs(zip))
                        break
                    }
                    entry = zip.nextEntry
                }
            }
        }

        if (!foundDocumentXml) {
            return InternalParseResult(
                pages = listOf(ParsedPage(1, "Could not locate word/document.xml inside this DOCX archive.")),
                note = "Invalid or unsupported DOCX structure."
            )
        }

        val combined = paragraphs.joinToString("\n\n").trim()
        if (combined.isBlank()) {
            return InternalParseResult(
                pages = listOf(ParsedPage(1, "(No readable text found in this DOCX file.)")),
                note = "No body text extracted."
            )
        }

        return InternalParseResult(pages = paginateText(combined))
    }

    private fun extractDocxParagraphs(input: InputStream): List<String> {
        val paragraphs = mutableListOf<String>()
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        val parser = factory.newPullParser()
        parser.setInput(input, "UTF-8")

        val currentParagraph = StringBuilder()
        var inText = false
        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "t" -> inText = true
                    "tab" -> currentParagraph.append('\t')
                    "br" -> currentParagraph.append('\n')
                }
                XmlPullParser.TEXT -> if (inText) {
                    currentParagraph.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> inText = false
                    "p" -> {
                        val line = currentParagraph.toString().trim()
                        if (line.isNotEmpty()) paragraphs.add(line)
                        currentParagraph.setLength(0)
                    }
                }
            }
            eventType = parser.next()
        }
        return paragraphs
    }

    private fun parsePdf(file: File): InternalParseResult {
        val rendererPageCount = runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(1).coerceAtLeast(1)

        val extractedChunks = extractPdfTextBestEffort(file)
        val joined = extractedChunks.joinToString("\n\n").trim()

        if (joined.length >= 40) {
            val pages = distributeTextAcrossPages(extractedChunks, rendererPageCount)
            return InternalParseResult(
                pages = pages,
                note = "PDF rendered natively with PdfRenderer. Connect an Odysseus server for full OCR and layout-aware indexing."
            )
        }

        val placeholderPages = (1..rendererPageCount).map { pageNum ->
            ParsedPage(
                pageNumber = pageNum,
                text = "PDF Page $pageNum rendered natively in the Document Viewer. Connect a self-hosted Odysseus backend for deep text extraction and OCR on compressed or scanned PDFs."
            )
        }
        return InternalParseResult(
            pages = placeholderPages,
            note = "Compressed or scanned PDF detected — pages render visually, connect Odysseus server for full OCR indexing."
        )
    }

    private fun extractPdfTextBestEffort(file: File): List<String> {
        val bytes = runCatching {
            if (file.length() > 15 * 1024 * 1024L) return emptyList()
            file.readBytes()
        }.getOrNull() ?: return emptyList()

        val rawAscii = String(bytes, Charsets.ISO_8859_1)
        val textBlocks = mutableListOf<String>()

        // Attempt inflating FlateDecode streams and pulling PDF text operators.
        var cursor = 0
        while (cursor < bytes.size) {
            val streamStart = rawAscii.indexOf("stream", cursor)
            if (streamStart == -1) break
            var dataStart = streamStart + 6
            if (dataStart < bytes.size && bytes[dataStart] == '\r'.code.toByte()) dataStart++
            if (dataStart < bytes.size && bytes[dataStart] == '\n'.code.toByte()) dataStart++
            val streamEnd = rawAscii.indexOf("endstream", dataStart)
            if (streamEnd == -1) break

            val headerWindowStart = (streamStart - 220).coerceAtLeast(0)
            val header = rawAscii.substring(headerWindowStart, streamStart)
            val slice = bytes.copyOfRange(dataStart, streamEnd)

            val content = if (header.contains("FlateDecode")) {
                inflateQuietly(slice)?.let { String(it, Charsets.ISO_8859_1) }
            } else {
                String(slice, Charsets.ISO_8859_1)
            }

            if (!content.isNullOrBlank()) {
                val extracted = extractTextOperators(content)
                if (extracted.isNotBlank()) {
                    textBlocks.add(extracted)
                }
            }
            cursor = streamEnd + 9
            if (textBlocks.size > 200) break
        }
        return textBlocks
    }

    private fun inflateQuietly(data: ByteArray): ByteArray? = runCatching {
        InflaterInputStream(data.inputStream()).use { inflater ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var read = inflater.read(buffer)
            var total = 0
            while (read != -1 && total < 2_000_000) {
                out.write(buffer, 0, read)
                total += read
                read = inflater.read(buffer)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun extractTextOperators(pdfStream: String): String {
        val out = StringBuilder()
        val tjRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)\s*Tj""")
        val tjArrayRegex = Regex("""\[(.*?)]\s*TJ""", setOf(RegexOption.DOT_MATCHES_ALL))
        val innerParenRegex = Regex("""\(([^()\\]*(?:\\.[^()\\]*)*)\)""")

        if (pdfStream.contains("BT") && pdfStream.contains("ET")) {
            val btMatches = Regex("""BT(.*?)ET""", setOf(RegexOption.DOT_MATCHES_ALL))
                .findAll(pdfStream)
            for (bt in btMatches) {
                val block = bt.groupValues[1]
                for (m in tjRegex.findAll(block)) {
                    out.append(unescapePdfString(m.groupValues[1])).append(' ')
                }
                for (arr in tjArrayRegex.findAll(block)) {
                    for (inner in innerParenRegex.findAll(arr.groupValues[1])) {
                        out.append(unescapePdfString(inner.groupValues[1]))
                    }
                    out.append(' ')
                }
                if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            }
        }
        return out.toString()
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .filter { it == '\n' || it == '\t' || it.code in 32..126 || it.code >= 160 }
    }

    private fun unescapePdfString(raw: String): String =
        raw.replace("\\n", "\n")
            .replace("\\r", "\n")
            .replace("\\t", "\t")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")

    private fun distributeTextAcrossPages(chunks: List<String>, pageCount: Int): List<ParsedPage> {
        if (chunks.size >= pageCount) {
            val grouped = MutableList(pageCount) { StringBuilder() }
            chunks.forEachIndexed { idx, chunk ->
                val bucket = (idx * pageCount) / chunks.size
                if (grouped[bucket].isNotEmpty()) grouped[bucket].append("\n\n")
                grouped[bucket].append(chunk)
            }
            return grouped.mapIndexed { idx, sb ->
                ParsedPage(
                    pageNumber = idx + 1,
                    text = sb.toString().ifBlank { "PDF Page ${idx + 1}" }
                )
            }
        }

        val combined = chunks.joinToString("\n\n")
        val targetChunkSize = (combined.length / pageCount).coerceAtLeast(200)
        val paginated = paginateText(combined, targetCharsPerPage = targetChunkSize)
        return (1..pageCount).map { pageNum ->
            ParsedPage(
                pageNumber = pageNum,
                text = paginated.getOrNull(pageNum - 1)?.text
                    ?: "PDF Page $pageNum rendered natively in the Document Viewer."
            )
        }
    }

    private fun paginateText(
        fullText: String,
        targetCharsPerPage: Int = 1400
    ): List<ParsedPage> {
        val paragraphs = fullText.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (paragraphs.isEmpty()) return listOf(ParsedPage(1, fullText))

        val pages = mutableListOf<ParsedPage>()
        val buffer = StringBuilder()
        var pageNumber = 1

        for (para in paragraphs) {
            if (buffer.isNotEmpty() && buffer.length + para.length + 2 > targetCharsPerPage) {
                pages.add(ParsedPage(pageNumber++, buffer.toString().trim()))
                buffer.setLength(0)
            }
            if (para.length > targetCharsPerPage * 1.6) {
                val words = para.split(' ')
                for (w in words) {
                    if (buffer.length + w.length + 1 > targetCharsPerPage && buffer.isNotEmpty()) {
                        pages.add(ParsedPage(pageNumber++, buffer.toString().trim()))
                        buffer.setLength(0)
                    }
                    if (buffer.isNotEmpty()) buffer.append(' ')
                    buffer.append(w)
                }
            } else {
                if (buffer.isNotEmpty()) buffer.append("\n\n")
                buffer.append(para)
            }
        }
        if (buffer.isNotEmpty()) {
            pages.add(ParsedPage(pageNumber, buffer.toString().trim()))
        }
        return pages
    }
}

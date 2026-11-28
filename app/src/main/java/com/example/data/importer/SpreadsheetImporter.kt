package com.example.data.importer

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.data.model.MaterialType
import com.example.data.model.SessionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

data class ImportedMaterial(
    val title: String,
    val type: MaterialType,
    val content: String
)

data class ImportedLectureRow(
    val subject: String,
    val lectureName: String,
    val week: Int,
    val day: String,
    val type: SessionType,
    val materials: List<ImportedMaterial> = emptyList(),
    val rowIndex: Int = 0
)

data class ParsedSpreadsheet(
    val rows: List<ImportedLectureRow>,
    val skippedInvalidRows: Int
)

private data class CellRun(
    val text: String,
    val hyperlink: String? = null
)

private data class ParsedCell(
    val text: String,
    val runs: List<CellRun> = emptyList(),
    val cellHyperlinks: List<String> = emptyList()
) {
    val hasAnyContent: Boolean
        get() = text.isNotBlank() ||
            runs.any { it.text.isNotBlank() || !it.hyperlink.isNullOrBlank() } ||
            cellHyperlinks.isNotEmpty()
}

class SpreadsheetImporter(private val context: Context) {

    companion object {
        private const val MAX_FILE_BYTES = 20 * 1024 * 1024
        private const val MAX_ZIP_ENTRY_BYTES = 25 * 1024 * 1024
    }

    suspend fun parseUri(uri: Uri, fileName: String): ParsedSpreadsheet = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            readBoundedBytes(stream, MAX_FILE_BYTES)
        } ?: throw IllegalStateException("Unable to read the selected file.")

        parseBytes(bytes, fileName)
    }

    internal fun parseBytes(bytes: ByteArray, fileName: String): ParsedSpreadsheet {
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("The selected file is empty.")
        }

        val isZipSignature = bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())

        val isOle2Signature = bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() &&
            bytes[5] == 0xB1.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0xE1.toByte()

        val rawGrid: List<List<ParsedCell>> = when {
            isZipSignature -> parseZipSpreadsheet(bytes)
            isOle2Signature -> parseOle2Xls(bytes).map { row -> row.map { ParsedCell(it) } }
            fileName.endsWith(".xlsx", ignoreCase = true) -> {
                throw IllegalArgumentException(
                    "This .xlsx file appears to be corrupted or unsupported. Try re-saving it in Excel or exporting as CSV."
                )
            }
            fileName.endsWith(".xls", ignoreCase = true) -> {
                // Some universities export HTML/TSV tables with a .xls extension — allow if valid text!
                if (looksLikeBinaryData(bytes)) {
                    throw IllegalArgumentException(
                        "Unable to read this .xls file format. Please save it as .xlsx or .csv in Excel."
                    )
                }
                if (looksLikeHtmlSpreadsheet(bytes)) {
                    parseHtmlSpreadsheet(bytes)
                } else {
                    parseCsv(bytes).map { row -> row.map { ParsedCell(it) } }
                }
            }
            fileName.endsWith(".html", ignoreCase = true) ||
                fileName.endsWith(".htm", ignoreCase = true) ||
                looksLikeHtmlSpreadsheet(bytes) -> {
                parseHtmlSpreadsheet(bytes)
            }
            else -> {
                if (looksLikeBinaryData(bytes)) {
                    throw IllegalArgumentException(
                        "Unsupported binary file. Please pick an Excel (.xlsx / .xls), OpenDocument (.ods), or UTF-8 .csv spreadsheet."
                    )
                }
                parseCsv(bytes).map { row -> row.map { ParsedCell(it) } }
            }
        }

        return mapGridToLectures(rawGrid)
    }

    /**
     * Merges a primary parsed spreadsheet (typically Google Sheets HTML/ZIP, which preserves
     * multiple inline rich-text hyperlinks per cell) with a supplemental parsed spreadsheet
     * (typically Google Sheets `.xlsx`, which converts Google Drive Smart Chips like `.pdf`
     * file chips into real OOXML `<hyperlink>` URLs).
     *
     * Any multi-link cells already captured in [primary] remain intact, while unlinked `TEXT`
     * materials (e.g. Drive PDF Smart Chips dropped by HTML export) are upgraded to clickable
     * [MaterialType.LINK] items using the matching URL from [supplement].
     */
    internal fun mergeParsedSpreadsheets(
        primary: ParsedSpreadsheet,
        supplement: ParsedSpreadsheet
    ): ParsedSpreadsheet {
        if (primary.rows.isEmpty() || supplement.rows.isEmpty()) return primary
        if (supplement.rows.none { row -> row.materials.any { it.type == MaterialType.LINK } }) {
            return primary
        }

        fun norm(s: String): String = s.trim().lowercase().replace(Regex("\\s+"), " ")

        val remainingSup = supplement.rows.withIndex().toMutableList()

        fun takeMatchingSupplementRow(row: ImportedLectureRow): ImportedLectureRow? {
            val subj = norm(row.subject)
            val lec = norm(row.lectureName)
            val day = norm(row.day)

            val exactIdx = remainingSup.indexOfFirst { (_, s) ->
                norm(s.subject) == subj && norm(s.lectureName) == lec && s.week == row.week && norm(s.day) == day
            }
            if (exactIdx >= 0) return remainingSup.removeAt(exactIdx).value

            val sameWeekIdx = remainingSup.indexOfFirst { (_, s) ->
                norm(s.subject) == subj && norm(s.lectureName) == lec && s.week == row.week
            }
            if (sameWeekIdx >= 0) return remainingSup.removeAt(sameWeekIdx).value

            val sameNameIdx = remainingSup.indexOfFirst { (_, s) ->
                norm(s.subject) == subj && norm(s.lectureName) == lec
            }
            if (sameNameIdx >= 0) return remainingSup.removeAt(sameNameIdx).value

            return null
        }

        val mergedRows = primary.rows.map { row ->
            val supRow = takeMatchingSupplementRow(row) ?: return@map row
            val supLinks = supRow.materials.filter { it.type == MaterialType.LINK }
            if (supLinks.isEmpty()) return@map row

            val mergedMaterials = mergeRowMaterials(row.materials, supLinks)
            row.copy(materials = mergedMaterials)
        }

        return primary.copy(rows = mergedRows)
    }

    private fun mergeRowMaterials(
        primaryMaterials: List<ImportedMaterial>,
        supplementLinks: List<ImportedMaterial>
    ): List<ImportedMaterial> {
        fun norm(s: String): String = s.trim().lowercase().replace(Regex("\\s+"), " ")
        fun normBase(s: String): String = norm(s).substringBefore(',').trim()

        val merged = primaryMaterials.toMutableList()
        val existingLinkUrls = merged
            .filter { it.type == MaterialType.LINK }
            .map { it.content.trim().lowercase() }
            .toMutableSet()

        val extraLinks = supplementLinks.filter { link ->
            link.content.trim().lowercase() !in existingLinkUrls
        }
        if (extraLinks.isEmpty()) return primaryMaterials

        for (supLink in extraLinks) {
            val urlKey = supLink.content.trim().lowercase()
            if (urlKey in existingLinkUrls) continue

            val supNorm = norm(supLink.title)
            val supBase = normBase(supLink.title)

            // 1. Exact normalized title match against a TEXT item (e.g. "Homeostasis.pdf" or "Pharmacodynamics.pdf, old")
            var targetIdx = merged.indexOfFirst { mat ->
                mat.type == MaterialType.TEXT && norm(mat.title) == supNorm
            }

            // 2. Base-title or containment match (e.g. HTML has "(1) Reversible cell injury.pdf" after "+" split)
            if (targetIdx < 0) {
                targetIdx = merged.indexOfFirst { mat ->
                    if (mat.type != MaterialType.TEXT) return@indexOfFirst false
                    val mNorm = norm(mat.title)
                    val mBase = normBase(mat.title)
                    (mBase.length >= 4 && mBase == supBase) ||
                        (mNorm.length >= 4 && supNorm.length >= 4 && (mNorm.contains(supNorm) || supNorm.contains(mNorm)))
                }
            }

            // 3. File-like TEXT item (e.g. ends with .pdf / .pptx / .mp4) not yet linked
            if (targetIdx < 0) {
                targetIdx = merged.indexOfFirst { mat ->
                    mat.type == MaterialType.TEXT && FILE_EXTENSION_REGEX.containsMatchIn(mat.title)
                }
            }

            // 4. Single non-book TEXT item when primary had zero links
            if (targetIdx < 0 && merged.size == 1 && merged[0].type == MaterialType.TEXT) {
                val onlyNorm = norm(merged[0].title)
                if (!onlyNorm.contains("material from book") && !onlyNorm.contains("refer to")) {
                    targetIdx = 0
                }
            }

            if (targetIdx >= 0) {
                val existingText = merged[targetIdx]
                merged[targetIdx] = ImportedMaterial(
                    title = existingText.title,
                    type = MaterialType.LINK,
                    content = supLink.content
                )
                existingLinkUrls.add(urlKey)
            } else {
                merged.add(supLink)
                existingLinkUrls.add(urlKey)
            }
        }

        return disambiguateDuplicateLinkTitles(merged)
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("File exceeds maximum supported size (20 MB).")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    // ---- ZIP-based Spreadsheets (.xlsx and .ods) ----

    private fun parseZipSpreadsheet(bytes: ByteArray): List<List<ParsedCell>> {
        val entries = mutableMapOf<String, ByteArray>()
        var hasXlsbSheet = false
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.replace('\\', '/').trimStart('/').lowercase()
                if (!entry.isDirectory) {
                    if (name.startsWith("xl/worksheets/") && name.endsWith(".bin")) {
                        hasXlsbSheet = true
                    } else if (
                        name == "xl/sharedstrings.xml" ||
                        name == "xl/workbook.xml" ||
                        name == "xl/_rels/workbook.xml.rels" ||
                        name.startsWith("xl/worksheets/") ||
                        name == "content.xml" ||
                        name.endsWith(".html") ||
                        name.endsWith(".htm")
                    ) {
                        entries[name] = readBoundedBytes(zis, MAX_ZIP_ENTRY_BYTES)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (hasXlsbSheet) {
            throw IllegalArgumentException(
                "Binary Excel (.xlsb) files are not supported. Please save as .xlsx or .csv."
            )
        }

        // OpenDocument Spreadsheet (.ods)
        if (entries.containsKey("content.xml") && entries.keys.none { it.startsWith("xl/") }) {
            return parseOdsContentXml(entries["content.xml"]!!)
        }

        // Google Sheets zipped HTML export (export?format=zip)
        val htmlEntries = entries.entries
            .filter { (k, _) ->
                (k.endsWith(".html") || k.endsWith(".htm")) && !k.startsWith("__macosx/")
            }
            .sortedBy { it.key }
        if (htmlEntries.isNotEmpty() && entries.keys.none { it.startsWith("xl/") }) {
            return parseHtmlZipEntries(htmlEntries.map { it.value })
        }

        val sharedStrings = entries["xl/sharedstrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        val firstSheetPath = resolveFirstSheetPath(
            workbookBytes = entries["xl/workbook.xml"],
            relsBytes = entries["xl/_rels/workbook.xml.rels"],
            availableEntries = entries.keys
        ) ?: throw IllegalArgumentException(
            "No Excel worksheet found in this file. Please choose a valid .xlsx, .xls, or .csv file."
        )

        fun parseSingleXlsxSheet(path: String): List<List<ParsedCell>> {
            val sBytes = entries[path] ?: return emptyList()
            val sheetFileName = path.substringAfterLast('/')
            val sheetDir = path.substringBeforeLast('/', "")
            val sheetRelsPath = if (sheetDir.isNotEmpty()) "$sheetDir/_rels/$sheetFileName.rels" else "_rels/$sheetFileName.rels"
            val sheetRels = entries[sheetRelsPath]?.let { extractAllRelTargets(it) } ?: emptyMap()
            return parseWorksheetXml(sBytes, sharedStrings, sheetRels)
        }

        val firstGrid = parseSingleXlsxSheet(firstSheetPath)
        if (findBestHeader(firstGrid) != null) return firstGrid

        val otherSheetPaths = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") && it != firstSheetPath }
            .sorted()
        if (otherSheetPaths.isEmpty()) return firstGrid

        val allGrids = buildList {
            if (firstGrid.isNotEmpty()) add(firstGrid)
            otherSheetPaths.forEach { path ->
                val g = parseSingleXlsxSheet(path)
                if (g.isNotEmpty()) add(g)
            }
        }
        return pickBestGrid(allGrids)
    }

    private fun resolveFirstSheetPath(
        workbookBytes: ByteArray?,
        relsBytes: ByteArray?,
        availableEntries: Set<String>
    ): String? {
        if (workbookBytes != null && relsBytes != null) {
            val firstRelId = extractFirstSheetRelId(workbookBytes)
            if (firstRelId != null) {
                val target = extractRelTarget(relsBytes, firstRelId)
                if (target != null) {
                    val cleaned = target.replace('\\', '/')
                    val normalized = when {
                        cleaned.startsWith("/") -> cleaned.trimStart('/').lowercase()
                        cleaned.startsWith("xl/", ignoreCase = true) -> cleaned.lowercase()
                        else -> "xl/${cleaned.trimStart('/')}".lowercase()
                    }
                    if (normalized in availableEntries) return normalized
                }
            }
        }
        return availableEntries
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
            .firstOrNull()
    }

    private fun extractFirstSheetRelId(workbookBytes: ByteArray): String? {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(workbookBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localTag(parser.name).equals("sheet", ignoreCase = true)) {
                for (i in 0 until parser.attributeCount) {
                    val attrName = parser.getAttributeName(i)
                    if (attrName.endsWith(":id") || attrName == "r:id" || attrName == "id") {
                        return parser.getAttributeValue(i)
                    }
                }
            }
            event = parser.next()
        }
        return null
    }

    private fun extractRelTarget(relsBytes: ByteArray, relId: String): String? =
        extractAllRelTargets(relsBytes)[relId]

    private fun extractAllRelTargets(relsBytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(relsBytes), "UTF-8")
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && localTag(parser.name).equals("Relationship", ignoreCase = true)) {
                val id = parser.getAttributeValue(null, "Id")
                val target = parser.getAttributeValue(null, "Target")
                if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                    map[id] = target
                }
            }
            event = parser.next()
        }
        return map
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inSi = false
        var inRph = false
        var inT = false
        val currentText = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localTag(parser.name)
                    when {
                        tag == "si" -> {
                            inSi = true
                            currentText.clear()
                        }
                        inSi && tag == "rPh" -> inRph = true
                        inSi && !inRph && tag == "t" -> inT = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi && !inRph && inT) {
                        currentText.append(parser.text ?: "")
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localTag(parser.name)
                    when (tag) {
                        "t" -> inT = false
                        "rPh" -> inRph = false
                        "si" -> {
                            strings.add(sanitizeCellText(currentText.toString()))
                            inSi = false
                        }
                    }
                }
            }
            event = parser.next()
        }
        return strings
    }

    private fun parseWorksheetXml(
        sheetBytes: ByteArray,
        sharedStrings: List<String>,
        sheetRels: Map<String, String>
    ): List<List<ParsedCell>> {
        val rawRows = mutableListOf<Pair<Int, Map<Int, Pair<String, List<CellRun>>>>>()
        val hyperlinksByCoord = mutableMapOf<Pair<Int, Int>, MutableList<String>>()

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")

        var inRow = false
        var currentRowNumber = 0
        var sequentialRowNumber = 0
        var currentRowCells = mutableMapOf<Int, Pair<String, List<CellRun>>>()
        var nextSequentialCol = 0

        var inCell = false
        var cellType: String? = null
        var cellColIndex = 0
        var inValueTag = false
        var inInlineTextTag = false
        var inFormulaTag = false
        val valueBuilder = StringBuilder()
        val formulaBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localTag(parser.name)
                    when (tag) {
                        "row" -> {
                            inRow = true
                            sequentialRowNumber++
                            currentRowNumber = parser.getAttributeValue(null, "r")?.toIntOrNull()
                                ?: sequentialRowNumber
                            sequentialRowNumber = currentRowNumber
                            currentRowCells = mutableMapOf()
                            nextSequentialCol = 0
                        }
                        "c" -> if (inRow) {
                            inCell = true
                            cellType = parser.getAttributeValue(null, "t")
                            val ref = parser.getAttributeValue(null, "r")
                            cellColIndex = if (!ref.isNullOrBlank()) {
                                columnRefToIndex(ref).also { nextSequentialCol = it + 1 }
                            } else {
                                nextSequentialCol++
                            }
                            valueBuilder.clear()
                            formulaBuilder.clear()
                        }
                        "v" -> if (inCell) inValueTag = true
                        "t" -> if (inCell) inInlineTextTag = true
                        "f" -> if (inCell) inFormulaTag = true
                        "hyperlink" -> {
                            val ref = parser.getAttributeValue(null, "ref")
                            var relId: String? = null
                            for (i in 0 until parser.attributeCount) {
                                val aName = parser.getAttributeName(i)
                                if (aName.endsWith(":id") || aName == "r:id" || aName == "id") {
                                    relId = parser.getAttributeValue(i)
                                    break
                                }
                            }
                            val target = relId?.let { sheetRels[it] }?.let(::unwrapGoogleRedirectUrl)
                            if (!ref.isNullOrBlank() && !target.isNullOrBlank() && isHttpUrl(target)) {
                                val firstCellRef = ref.substringBefore(':').trim()
                                val colIdx = columnRefToIndex(firstCellRef)
                                val rowNum = rowRefToNumber(firstCellRef)
                                if (rowNum > 0) {
                                    val list = hyperlinksByCoord.getOrPut(rowNum to colIdx) { mutableListOf() }
                                    if (list.none { it.equals(target, ignoreCase = true) }) {
                                        list.add(target)
                                    }
                                }
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell) {
                        if (inValueTag || inInlineTextTag) {
                            valueBuilder.append(parser.text ?: "")
                        } else if (inFormulaTag) {
                            formulaBuilder.append(parser.text ?: "")
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localTag(parser.name)
                    when (tag) {
                        "v" -> inValueTag = false
                        "t" -> inInlineTextTag = false
                        "f" -> inFormulaTag = false
                        "c" -> if (inCell) {
                            val rawVal = valueBuilder.toString()
                            val resolved = when (cellType) {
                                "s" -> {
                                    val idx = rawVal.trim().toIntOrNull()
                                    if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                                }
                                "inlineStr", "str" -> rawVal
                                "b" -> if (rawVal.trim() == "1") "TRUE" else "FALSE"
                                else -> cleanNumericString(rawVal)
                            }
                            val cleanText = sanitizeCellText(resolved)
                            val rawFormulaLinks = extractFormulaHyperlinks(formulaBuilder.toString())
                            val formulaLinks = if (
                                rawFormulaLinks.size == 1 &&
                                rawFormulaLinks[0].text.isBlank() &&
                                cleanText.isNotBlank()
                            ) {
                                listOf(rawFormulaLinks[0].copy(text = cleanText))
                            } else {
                                rawFormulaLinks
                            }
                            currentRowCells[cellColIndex] = cleanText to formulaLinks
                            inCell = false
                        }
                        "row" -> if (inRow) {
                            if (currentRowCells.isNotEmpty()) {
                                rawRows.add(currentRowNumber to currentRowCells)
                            }
                            inRow = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        val rows = mutableListOf<List<ParsedCell>>()
        for ((rowNum, cellMap) in rawRows) {
            val maxCol = cellMap.keys.maxOrNull() ?: 0
            val rowList = List(maxCol + 1) { idx ->
                val pair = cellMap[idx]
                val cellText = pair?.first.orEmpty()
                val formulaRuns = pair?.second.orEmpty()
                val coordLinks = hyperlinksByCoord[rowNum to idx].orEmpty()
                ParsedCell(
                    text = cellText,
                    runs = formulaRuns,
                    cellHyperlinks = coordLinks
                )
            }
            if (rowList.any { it.hasAnyContent }) {
                rows.add(rowList)
            }
        }
        return rows
    }

    private fun parseOdsContentXml(xmlBytes: ByteArray): List<List<ParsedCell>> {
        val tables = mutableListOf<List<List<ParsedCell>>>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var inTable = false
        var currentTableRows = mutableListOf<List<ParsedCell>>()
        var inRow = false
        var repeatRows = 1
        var inCell = false
        var inParagraph = false
        var paragraphCountInCell = 0
        var repeatCols = 1
        val currentRow = mutableListOf<ParsedCell>()

        val fullCellText = StringBuilder()
        val plainTextBuf = StringBuilder()
        val anchorTextBuf = StringBuilder()
        var activeAnchorHref: String? = null
        val cellRuns = mutableListOf<CellRun>()
        var cellFormula: String? = null

        fun flushPlainText() {
            if (plainTextBuf.isNotEmpty()) {
                cellRuns.add(CellRun(text = plainTextBuf.toString(), hyperlink = null))
                plainTextBuf.clear()
            }
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localTag(parser.name)
                    when {
                        tag == "table" -> {
                            inTable = true
                            currentTableRows = mutableListOf()
                        }
                        inTable && tag == "table-row" -> {
                            inRow = true
                            currentRow.clear()
                            repeatRows = (0 until parser.attributeCount)
                                .firstOrNull { localTag(parser.getAttributeName(it)) == "number-rows-repeated" }
                                ?.let { parser.getAttributeValue(it)?.toIntOrNull() }
                                ?.coerceIn(1, 50) ?: 1
                        }
                        inRow && tag == "covered-table-cell" -> {
                            val coveredRepeat = (0 until parser.attributeCount)
                                .firstOrNull { localTag(parser.getAttributeName(it)) == "number-columns-repeated" }
                                ?.let { parser.getAttributeValue(it)?.toIntOrNull() }
                                ?.coerceIn(1, 50) ?: 1
                            repeat(coveredRepeat) { currentRow.add(ParsedCell("")) }
                        }
                        inRow && tag == "table-cell" -> {
                            inCell = true
                            inParagraph = false
                            paragraphCountInCell = 0
                            fullCellText.clear()
                            plainTextBuf.clear()
                            anchorTextBuf.clear()
                            activeAnchorHref = null
                            cellRuns.clear()
                            cellFormula = null
                            repeatCols = 1
                            for (i in 0 until parser.attributeCount) {
                                when (localTag(parser.getAttributeName(i))) {
                                    "number-columns-repeated" -> {
                                        repeatCols = parser.getAttributeValue(i)?.toIntOrNull()?.coerceIn(1, 50) ?: 1
                                    }
                                    "formula" -> {
                                        cellFormula = parser.getAttributeValue(i)
                                    }
                                }
                            }
                        }
                        inCell && tag == "p" -> {
                            if (paragraphCountInCell > 0) {
                                if (activeAnchorHref != null) {
                                    anchorTextBuf.append(' ')
                                } else {
                                    plainTextBuf.append('\n')
                                }
                                fullCellText.append('\n')
                            }
                            paragraphCountInCell++
                            inParagraph = true
                        }
                        inCell && tag == "a" -> {
                            flushPlainText()
                            val rawHref = (0 until parser.attributeCount)
                                .firstOrNull { localTag(parser.getAttributeName(it)) == "href" }
                                ?.let { parser.getAttributeValue(it) }
                            val cleanedHref = rawHref?.let(::unwrapGoogleRedirectUrl)?.takeIf(::isHttpUrl)
                            activeAnchorHref = cleanedHref
                            anchorTextBuf.clear()
                        }
                        inCell && inParagraph && tag == "s" -> {
                            val count = (0 until parser.attributeCount)
                                .firstOrNull { localTag(parser.getAttributeName(it)) == "c" }
                                ?.let { parser.getAttributeValue(it)?.toIntOrNull() }
                                ?.coerceIn(1, 20) ?: 1
                            val spaces = " ".repeat(count)
                            fullCellText.append(spaces)
                            if (activeAnchorHref != null) anchorTextBuf.append(spaces) else plainTextBuf.append(spaces)
                        }
                        inCell && inParagraph && tag == "tab" -> {
                            fullCellText.append(' ')
                            if (activeAnchorHref != null) anchorTextBuf.append(' ') else plainTextBuf.append(' ')
                        }
                        inCell && inParagraph && tag == "line-break" -> {
                            fullCellText.append('\n')
                            if (activeAnchorHref != null) anchorTextBuf.append(' ') else plainTextBuf.append('\n')
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCell && inParagraph) {
                        val txt = parser.text ?: ""
                        fullCellText.append(txt)
                        if (activeAnchorHref != null) {
                            anchorTextBuf.append(txt)
                        } else {
                            plainTextBuf.append(txt)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = localTag(parser.name)
                    when {
                        tag == "a" && inCell -> {
                            val href = activeAnchorHref
                            val label = anchorTextBuf.toString()
                            if (href != null) {
                                cellRuns.add(CellRun(text = label, hyperlink = href))
                            } else if (label.isNotEmpty()) {
                                plainTextBuf.append(label)
                            }
                            activeAnchorHref = null
                            anchorTextBuf.clear()
                        }
                        tag == "p" && inCell -> inParagraph = false
                        tag == "table-cell" && inCell -> {
                            flushPlainText()
                            val cleanFull = sanitizeCellText(fullCellText.toString())
                            val finalRuns = if (cellRuns.any { it.hyperlink != null }) {
                                mergeAdjacentSameUrlRuns(cellRuns)
                            } else {
                                val rawFormulaRuns = cellFormula?.let(::extractFormulaHyperlinks).orEmpty()
                                val formulaRuns = if (
                                    rawFormulaRuns.size == 1 &&
                                    rawFormulaRuns[0].text.isBlank() &&
                                    cleanFull.isNotBlank()
                                ) {
                                    listOf(rawFormulaRuns[0].copy(text = cleanFull))
                                } else {
                                    rawFormulaRuns
                                }
                                if (formulaRuns.isNotEmpty()) formulaRuns else cellRuns.toList()
                            }
                            val cell = ParsedCell(
                                text = cleanFull,
                                runs = finalRuns
                            )
                            repeat(repeatCols) { currentRow.add(cell) }
                            inCell = false
                        }
                        tag == "table-row" && inRow -> {
                            val trimmed = currentRow.dropLastWhile { !it.hasAnyContent }
                            if (trimmed.any { it.hasAnyContent }) {
                                repeat(repeatRows) { currentTableRows.add(trimmed) }
                            }
                            inRow = false
                        }
                        tag == "table" && inTable -> {
                            if (currentTableRows.isNotEmpty()) {
                                tables.add(currentTableRows)
                            }
                            inTable = false
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (tables.isEmpty()) return emptyList()
        if (tables.size == 1) return tables.first()

        // Prefer the first table that actually contains a recognizable lecture header
        return tables.firstOrNull { findBestHeader(it) != null } ?: tables.first()
    }

    // ---- Google Sheets HTML & Zipped HTML (export?format=zip / htmlview / pubhtml) Parser ----

    private fun looksLikeHtmlSpreadsheet(bytes: ByteArray): Boolean {
        if (bytes.isEmpty() || looksLikeBinaryData(bytes)) return false
        val sampleLen = minOf(bytes.size, 8192)
        val sample = String(bytes, 0, sampleLen, StandardCharsets.UTF_8).lowercase()
        val hasHtmlHeader = sample.contains("<!doctype html") ||
            sample.contains("<html") ||
            sample.contains("<table")
        if (!hasHtmlHeader) return false
        val fullLower = if (bytes.size <= 8192) sample else String(bytes, StandardCharsets.UTF_8).lowercase()
        return fullLower.contains("<table") && fullLower.contains("<td")
    }

    private fun parseHtmlZipEntries(htmlFiles: List<ByteArray>): List<List<ParsedCell>> {
        val candidateGrids = htmlFiles.flatMap { extractAllHtmlTables(it) }.filter { it.isNotEmpty() }
        return pickBestGrid(candidateGrids)
    }

    private fun parseHtmlSpreadsheet(bytes: ByteArray): List<List<ParsedCell>> {
        val tables = extractAllHtmlTables(bytes).filter { it.isNotEmpty() }
        return pickBestGrid(tables)
    }

    private fun pickBestGrid(grids: List<List<List<ParsedCell>>>): List<List<ParsedCell>> {
        if (grids.isEmpty()) return emptyList()
        if (grids.size == 1) return grids.first()

        var bestGrid: List<List<ParsedCell>>? = null
        var bestScore = -1
        var bestRowCount = -1
        for (grid in grids) {
            val header = findBestHeader(grid)
            val score = header?.score ?: 0
            val dataRowCount = if (header != null) (grid.size - header.rowIndex - 1).coerceAtLeast(0) else grid.size
            if (score > bestScore || (score == bestScore && dataRowCount > bestRowCount)) {
                bestScore = score
                bestRowCount = dataRowCount
                bestGrid = grid
            }
        }
        return bestGrid ?: grids.maxByOrNull { it.size }.orEmpty()
    }

    /**
     * Parses HTML `<table>` elements (such as Google Sheets `export?format=zip`, `htmlview`, and `pubhtml`)
     * into grids of [ParsedCell]s while preserving EVERY inline `<a href="...">` hyperlink inside each cell,
     * decoding HTML entities, handling `rowspan`/`colspan`, and skipping Google Sheets row-number headers
     * and freeze-bar spacers.
     */
    private fun extractAllHtmlTables(bytes: ByteArray): List<List<List<ParsedCell>>> {
        val html = decodeTextSafely(bytes)
        if (html.isBlank()) return emptyList()

        val tables = mutableListOf<List<List<ParsedCell>>>()
        var currentTableRows = mutableListOf<List<ParsedCell>>()
        var tableDepth = 0
        var activeRowspans = mutableMapOf<Int, Int>() // colIndex -> remaining rows to occupy

        var inSkipBlockTag: String? = null // script, style, thead
        var inRow = false
        var sawRealCellInRow = false
        var colCursor = 0
        var currentRow = mutableListOf<ParsedCell>()

        var inCell = false
        var skippingCellTag: String? = null
        var cellTagName = ""
        var cellColspan = 1
        var cellRowspan = 1
        val fullCellText = StringBuilder()
        val plainTextBuf = StringBuilder()
        val anchorTextBuf = StringBuilder()
        var activeAnchorHref: String? = null
        val cellRuns = mutableListOf<CellRun>()
        var paragraphCountInCell = 0

        fun flushPlainText() {
            if (plainTextBuf.isNotEmpty()) {
                cellRuns.add(CellRun(text = plainTextBuf.toString(), hyperlink = null))
                plainTextBuf.clear()
            }
        }

        fun flushOpenAnchor() {
            val href = activeAnchorHref
            val label = anchorTextBuf.toString()
            if (href != null) {
                cellRuns.add(CellRun(text = label, hyperlink = href))
            } else if (label.isNotEmpty()) {
                plainTextBuf.append(label)
            }
            activeAnchorHref = null
            anchorTextBuf.clear()
        }

        fun consumeLeadingSpansForCurrentCol() {
            while (true) {
                val rem = activeRowspans[colCursor] ?: break
                currentRow.add(ParsedCell(""))
                if (rem <= 1) {
                    activeRowspans.remove(colCursor)
                } else {
                    activeRowspans[colCursor] = rem - 1
                }
                colCursor++
            }
        }

        fun finishCurrentCell() {
            if (!inCell) return
            flushOpenAnchor()
            flushPlainText()
            val cleanFull = sanitizeCellText(fullCellText.toString())
            val mergedRuns = mergeAdjacentSameUrlRuns(cellRuns)
            val parsedCell = ParsedCell(text = cleanFull, runs = mergedRuns)

            currentRow.add(parsedCell)
            for (extra in 1 until cellColspan) {
                currentRow.add(ParsedCell(""))
            }
            if (cellRowspan > 1) {
                for (c in colCursor until (colCursor + cellColspan)) {
                    activeRowspans[c] = cellRowspan - 1
                }
            }
            colCursor += cellColspan
            inCell = false
            cellTagName = ""
            fullCellText.clear()
            plainTextBuf.clear()
            anchorTextBuf.clear()
            activeAnchorHref = null
            cellRuns.clear()
            paragraphCountInCell = 0
        }

        fun finishCurrentRow() {
            if (!inRow) return
            if (inCell) finishCurrentCell()
            if (sawRealCellInRow) {
                // Consume any trailing rowspans past the last explicit <td> in this row
                val maxSpanCol = activeRowspans.keys.maxOrNull()
                if (maxSpanCol != null && colCursor <= maxSpanCol) {
                    while (colCursor <= maxSpanCol) {
                        val rem = activeRowspans[colCursor]
                        if (rem != null) {
                            currentRow.add(ParsedCell(""))
                            if (rem <= 1) activeRowspans.remove(colCursor) else activeRowspans[colCursor] = rem - 1
                        } else {
                            currentRow.add(ParsedCell(""))
                        }
                        colCursor++
                    }
                }
                val trimmed = currentRow.dropLastWhile { !it.hasAnyContent }
                if (trimmed.any { it.hasAnyContent }) {
                    currentTableRows.add(trimmed)
                }
            }
            inRow = false
            sawRealCellInRow = false
            skippingCellTag = null
            currentRow = mutableListOf()
            colCursor = 0
        }

        val len = html.length
        var i = 0
        while (i < len) {
            val lt = html.indexOf('<', i)
            if (lt < 0) {
                // Trailing text
                if (inCell && skippingCellTag == null && inSkipBlockTag == null) {
                    val decoded = decodeHtmlEntities(html.substring(i)).replace('\u00A0', ' ')
                    fullCellText.append(decoded)
                    if (activeAnchorHref != null) anchorTextBuf.append(decoded) else plainTextBuf.append(decoded)
                }
                break
            }

            // Process text node before '<'
            if (lt > i && inCell && skippingCellTag == null && inSkipBlockTag == null) {
                val decoded = decodeHtmlEntities(html.substring(i, lt)).replace('\u00A0', ' ')
                fullCellText.append(decoded)
                if (activeAnchorHref != null) anchorTextBuf.append(decoded) else plainTextBuf.append(decoded)
            }

            // HTML comment <!-- ... -->
            if (html.startsWith("<!--", lt)) {
                val endComment = html.indexOf("-->", lt + 4)
                i = if (endComment >= 0) endComment + 3 else len
                continue
            }

            // Doctype or processing instruction <! ... > / <? ... >
            if (lt + 1 < len && (html[lt + 1] == '!' || html[lt + 1] == '?')) {
                val gt = html.indexOf('>', lt + 2)
                i = if (gt >= 0) gt + 1 else len
                continue
            }

            // Find end of tag '>' respecting quoted attribute values
            val gt = findHtmlTagEnd(html, lt + 1)
            if (gt < 0) break
            val rawTag = html.substring(lt + 1, gt).trim()
            i = gt + 1
            if (rawTag.isEmpty()) continue

            val isClosing = rawTag.startsWith("/")
            val tagBody = if (isClosing) rawTag.substring(1).trim() else rawTag
            val nameEnd = tagBody.indexOfFirst { it.isWhitespace() || it == '/' }.let { if (it < 0) tagBody.length else it }
            val tagName = tagBody.substring(0, nameEnd).lowercase()
            val attrsPart = if (!isClosing && nameEnd < tagBody.length) tagBody.substring(nameEnd) else ""

            // Handle skipped blocks (<script>, <style>, <thead>)
            if (inSkipBlockTag != null) {
                if (isClosing && tagName == inSkipBlockTag) {
                    inSkipBlockTag = null
                }
                continue
            }
            if (!isClosing && (tagName == "script" || tagName == "style" || tagName == "thead")) {
                if (!rawTag.endsWith("/")) {
                    inSkipBlockTag = tagName
                }
                continue
            }

            when (tagName) {
                "table" -> {
                    if (!isClosing) {
                        tableDepth++
                        if (tableDepth == 1) {
                            currentTableRows = mutableListOf()
                            activeRowspans = mutableMapOf()
                            inRow = false
                            inCell = false
                            skippingCellTag = null
                        }
                    } else if (tableDepth > 0) {
                        if (tableDepth == 1) {
                            finishCurrentRow()
                            if (currentTableRows.isNotEmpty()) {
                                tables.add(currentTableRows)
                            }
                            currentTableRows = mutableListOf()
                            activeRowspans = mutableMapOf()
                        }
                        tableDepth--
                    }
                }

                "tr" -> if (tableDepth == 1) {
                    if (!isClosing) {
                        if (inRow) finishCurrentRow()
                        inRow = true
                        sawRealCellInRow = false
                        skippingCellTag = null
                        currentRow = mutableListOf()
                        colCursor = 0
                    } else {
                        finishCurrentRow()
                    }
                }

                "td", "th" -> if (tableDepth == 1 && inRow) {
                    if (!isClosing) {
                        if (inCell) finishCurrentCell()
                        skippingCellTag = null
                        val attrs = parseHtmlAttributes(attrsPart)
                        val cls = attrs["class"].orEmpty().lowercase()
                        val isGoogleHeaderOrSpacer = cls.contains("freezebar") ||
                            cls.contains("row-header") ||
                            cls.contains("column-header")
                        if (isGoogleHeaderOrSpacer) {
                            skippingCellTag = tagName
                        } else {
                            sawRealCellInRow = true
                            consumeLeadingSpansForCurrentCol()
                            inCell = true
                            cellTagName = tagName
                            cellColspan = attrs["colspan"]?.toIntOrNull()?.coerceIn(1, 50) ?: 1
                            cellRowspan = attrs["rowspan"]?.toIntOrNull()?.coerceIn(1, 200) ?: 1
                            fullCellText.clear()
                            plainTextBuf.clear()
                            anchorTextBuf.clear()
                            activeAnchorHref = null
                            cellRuns.clear()
                            paragraphCountInCell = 0
                        }
                    } else {
                        if (skippingCellTag == tagName) {
                            skippingCellTag = null
                        } else if (inCell && cellTagName == tagName) {
                            finishCurrentCell()
                        }
                    }
                }

                "a" -> if (tableDepth == 1 && inCell && skippingCellTag == null) {
                    if (!isClosing) {
                        flushOpenAnchor()
                        flushPlainText()
                        val attrs = parseHtmlAttributes(attrsPart)
                        val rawHref = (attrs["href"] ?: attrs["data-href"] ?: attrs["data-url"])
                            ?.let(::decodeHtmlEntities)
                            ?.trim()
                            ?.let { if (it.startsWith("//")) "https:$it" else it }
                        val cleanHref = rawHref?.let(::unwrapGoogleRedirectUrl)?.takeIf(::isHttpUrl)
                        activeAnchorHref = cleanHref
                        anchorTextBuf.clear()
                    } else {
                        flushOpenAnchor()
                    }
                }

                "br" -> if (tableDepth == 1 && inCell && skippingCellTag == null && !isClosing) {
                    fullCellText.append('\n')
                    if (activeAnchorHref != null) anchorTextBuf.append(' ') else plainTextBuf.append('\n')
                }

                "p" -> if (tableDepth == 1 && inCell && skippingCellTag == null && !isClosing) {
                    if (paragraphCountInCell > 0) {
                        fullCellText.append('\n')
                        if (activeAnchorHref != null) anchorTextBuf.append(' ') else plainTextBuf.append('\n')
                    }
                    paragraphCountInCell++
                }
            }
        }

        if (tableDepth >= 1) {
            finishCurrentRow()
            if (currentTableRows.isNotEmpty()) {
                tables.add(currentTableRows)
            }
        }
        return tables
    }

    private fun findHtmlTagEnd(html: String, start: Int): Int {
        var inSingle = false
        var inDouble = false
        var idx = start
        val len = html.length
        while (idx < len) {
            val ch = html[idx]
            when {
                ch == '\'' && !inDouble -> inSingle = !inSingle
                ch == '"' && !inSingle -> inDouble = !inDouble
                ch == '>' && !inSingle && !inDouble -> return idx
            }
            idx++
        }
        return -1
    }

    private fun parseHtmlAttributes(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val attrs = mutableMapOf<String, String>()
        var i = 0
        val len = raw.length
        while (i < len) {
            while (i < len && (raw[i].isWhitespace() || raw[i] == '/')) i++
            if (i >= len) break
            val nameStart = i
            while (i < len && !raw[i].isWhitespace() && raw[i] != '=' && raw[i] != '/') i++
            val name = raw.substring(nameStart, i).lowercase()
            while (i < len && raw[i].isWhitespace()) i++
            if (i < len && raw[i] == '=') {
                i++
                while (i < len && raw[i].isWhitespace()) i++
                if (i < len && (raw[i] == '"' || raw[i] == '\'')) {
                    val quote = raw[i++]
                    val valStart = i
                    while (i < len && raw[i] != quote) i++
                    attrs[name] = raw.substring(valStart, i)
                    if (i < len) i++
                } else {
                    val valStart = i
                    while (i < len && !raw[i].isWhitespace() && raw[i] != '/') i++
                    attrs[name] = raw.substring(valStart, i)
                }
            } else if (name.isNotEmpty()) {
                attrs[name] = ""
            }
        }
        return attrs
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        val sb = StringBuilder(input.length)
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            if (ch == '&') {
                val semi = input.indexOf(';', i + 1)
                if (semi > i + 1 && semi - i <= 12) {
                    val entity = input.substring(i + 1, semi)
                    val decoded = when {
                        entity == "amp" -> "&"
                        entity == "lt" -> "<"
                        entity == "gt" -> ">"
                        entity == "quot" -> "\""
                        entity == "apos" || entity == "#39" || entity == "#x27" -> "'"
                        entity == "nbsp" || entity == "#160" -> " "
                        entity == "ndash" -> "–"
                        entity == "mdash" -> "—"
                        entity.startsWith("#x", ignoreCase = true) -> {
                            entity.substring(2).toIntOrNull(16)?.let { cp ->
                                runCatching { String(Character.toChars(cp)) }.getOrNull()
                            }
                        }
                        entity.startsWith("#") -> {
                            entity.substring(1).toIntOrNull()?.let { cp ->
                                runCatching { String(Character.toChars(cp)) }.getOrNull()
                            }
                        }
                        else -> null
                    }
                    if (decoded != null) {
                        sb.append(decoded)
                        i = semi + 1
                        continue
                    }
                }
            }
            sb.append(ch)
            i++
        }
        return sb.toString()
    }

    // ---- Legacy Excel .xls (OLE2 Compound Binary + BIFF8) Parser ----

    private fun parseOle2Xls(bytes: ByteArray): List<List<String>> {
        val oleStreams = extractOle2Streams(bytes)
        if (oleStreams.keys.any { it.equals("EncryptedPackage", ignoreCase = true) }) {
            throw IllegalArgumentException(
                "This Excel file is password-protected. Please remove the password or save as an unprotected .xlsx or .csv file."
            )
        }
        val workbookBytes = oleStreams.entries
            .firstOrNull {
                it.key.equals("Workbook", ignoreCase = true) ||
                    it.key.equals("Book", ignoreCase = true)
            }?.value
            ?: throw IllegalArgumentException(
                "Could not find a readable Excel workbook inside this .xls file. Try re-saving it as .xlsx or .csv."
            )

        return parseBiff8Workbook(workbookBytes)
    }

    private fun extractOle2Streams(bytes: ByteArray): Map<String, ByteArray> {
        if (bytes.size < 512) return emptyMap()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        val sectorShift = buf.getShort(30).toInt() and 0xFFFF
        val miniSectorShift = buf.getShort(32).toInt() and 0xFFFF
        val sectorSize = 1 shl sectorShift
        val miniSectorSize = 1 shl miniSectorShift
        if (sectorSize != 512 && sectorSize != 4096) return emptyMap()

        val firstDirSector = buf.getInt(48)
        val miniStreamCutoff = buf.getInt(56)
        val firstMiniFatSector = buf.getInt(60)
        val firstDifatSector = buf.getInt(68)

        fun sectorOffset(sectorId: Int): Int = (sectorId + 1) * sectorSize

        // Collect FAT sector IDs from header DIFAT (109 entries at offset 76) + extra DIFAT chain
        val fatSectorIds = mutableListOf<Int>()
        for (i in 0 until 109) {
            val sid = buf.getInt(76 + i * 4)
            if (sid >= 0) fatSectorIds.add(sid)
        }
        var difatSid = firstDifatSector
        var difatGuard = 0
        while (difatSid >= 0 && difatGuard++ < 1000) {
            val off = sectorOffset(difatSid)
            if (off < 0 || off + sectorSize > bytes.size) break
            val entriesPerSec = (sectorSize / 4) - 1
            for (i in 0 until entriesPerSec) {
                val sid = buf.getInt(off + i * 4)
                if (sid >= 0) fatSectorIds.add(sid)
            }
            difatSid = buf.getInt(off + entriesPerSec * 4)
        }

        // Build FAT table
        val fat = mutableListOf<Int>()
        for (sid in fatSectorIds) {
            val off = sectorOffset(sid)
            if (off < 0 || off + sectorSize > bytes.size) continue
            for (i in 0 until (sectorSize / 4)) {
                fat.add(buf.getInt(off + i * 4))
            }
        }

        fun readFatChain(startSid: Int, expectedSize: Int = -1): ByteArray {
            val out = ByteArrayOutputStream()
            var sid = startSid
            var guard = 0
            while (sid >= 0 && sid < fat.size && guard++ < fat.size + 1) {
                val off = sectorOffset(sid)
                if (off < 0 || off + sectorSize > bytes.size) break
                out.write(bytes, off, sectorSize)
                if (expectedSize >= 0 && out.size() >= expectedSize) break
                sid = fat[sid]
            }
            val raw = out.toByteArray()
            return if (expectedSize in 0..raw.size) raw.copyOf(expectedSize) else raw
        }

        // Read directory stream
        val dirBytes = readFatChain(firstDirSector)
        val dirBuf = ByteBuffer.wrap(dirBytes).order(ByteOrder.LITTLE_ENDIAN)
        val entryCount = dirBytes.size / 128

        // Build MiniFAT & Root MiniStream if present
        val miniFatBytes = if (firstMiniFatSector >= 0) readFatChain(firstMiniFatSector) else ByteArray(0)
        val miniFatBuf = ByteBuffer.wrap(miniFatBytes).order(ByteOrder.LITTLE_ENDIAN)
        val miniFat = IntArray(miniFatBytes.size / 4) { miniFatBuf.getInt(it * 4) }

        var rootMiniStream = ByteArray(0)
        if (entryCount > 0) {
            val rootStart = dirBuf.getInt(116)
            val rootSize = dirBuf.getInt(120)
            if (rootStart >= 0 && rootSize > 0) {
                rootMiniStream = readFatChain(rootStart, rootSize)
            }
        }

        fun readMiniChain(startSid: Int, expectedSize: Int): ByteArray {
            val out = ByteArrayOutputStream()
            var sid = startSid
            var guard = 0
            while (sid >= 0 && sid < miniFat.size && guard++ < miniFat.size + 1) {
                val off = sid * miniSectorSize
                if (off < 0 || off + miniSectorSize > rootMiniStream.size) break
                out.write(rootMiniStream, off, miniSectorSize)
                if (out.size() >= expectedSize) break
                sid = miniFat[sid]
            }
            val raw = out.toByteArray()
            return if (expectedSize in 0..raw.size) raw.copyOf(expectedSize) else raw
        }

        val result = mutableMapOf<String, ByteArray>()
        for (i in 0 until entryCount) {
            val base = i * 128
            val objType = dirBytes[base + 66].toInt() and 0xFF
            if (objType != 2) continue // 2 = Stream
            val nameLenBytes = (dirBuf.getShort(base + 64).toInt() and 0xFFFF).coerceIn(0, 64)
            if (nameLenBytes < 2) continue
            val name = String(dirBytes, base, nameLenBytes - 2, StandardCharsets.UTF_16LE)
            val startSid = dirBuf.getInt(base + 116)
            val streamSize = dirBuf.getInt(base + 120)
            if (startSid < 0 || streamSize <= 0 || streamSize > MAX_ZIP_ENTRY_BYTES) continue
            val data = if (streamSize < miniStreamCutoff && rootMiniStream.isNotEmpty()) {
                readMiniChain(startSid, streamSize)
            } else {
                readFatChain(startSid, streamSize)
            }
            result[name] = data
        }
        return result
    }

    private fun parseBiff8Workbook(stream: ByteArray): List<List<String>> {
        val buf = ByteBuffer.wrap(stream).order(ByteOrder.LITTLE_ENDIAN)
        val sharedStrings = mutableListOf<String>()
        val cellsByRow = mutableMapOf<Int, MutableMap<Int, String>>()

        var pos = 0
        var bofCount = 0
        var inFirstSheet = false
        var lastFormulaRow = -1
        var lastFormulaCol = -1

        while (pos + 4 <= stream.size) {
            val recId = buf.getShort(pos).toInt() and 0xFFFF
            val recLen = buf.getShort(pos + 2).toInt() and 0xFFFF
            val dataStart = pos + 4
            if (dataStart + recLen > stream.size) break

            when (recId) {
                0x0809 -> { // BOF
                    val substreamType = if (recLen >= 4) buf.getShort(dataStart + 2).toInt() and 0xFFFF else 0
                    if (substreamType == 0x0010) { // Worksheet
                        bofCount++
                        inFirstSheet = (bofCount == 1)
                    } else if (bofCount >= 1) {
                        inFirstSheet = false
                    }
                }
                0x000A -> { // EOF
                    if (inFirstSheet) break
                }
                0x00FC -> { // SST (Shared String Table) + following CONTINUE records (0x003C)
                    val chunks = mutableListOf(stream.copyOfRange(dataStart, dataStart + recLen))
                    var nextPos = dataStart + recLen
                    while (nextPos + 4 <= stream.size) {
                        val nextId = buf.getShort(nextPos).toInt() and 0xFFFF
                        val nextLen = buf.getShort(nextPos + 2).toInt() and 0xFFFF
                        if (nextId != 0x003C || nextPos + 4 + nextLen > stream.size) break
                        chunks.add(stream.copyOfRange(nextPos + 4, nextPos + 4 + nextLen))
                        nextPos += 4 + nextLen
                    }
                    sharedStrings.clear()
                    sharedStrings.addAll(parseBiff8Sst(chunks))
                    pos = nextPos
                    continue
                }
                0x00FD -> if (inFirstSheet && recLen >= 10) { // LABELSST
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val col = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val sstIdx = buf.getInt(dataStart + 6)
                    if (sstIdx in sharedStrings.indices) {
                        cellsByRow.getOrPut(row) { mutableMapOf() }[col] = sharedStrings[sstIdx]
                    }
                }
                0x0204 -> if (inFirstSheet && recLen >= 9) { // LABEL
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val col = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val charLen = buf.getShort(dataStart + 6).toInt() and 0xFFFF
                    val flags = stream[dataStart + 8].toInt() and 0xFF
                    val isUtf16 = (flags and 0x01) != 0
                    val text = readBiffStringSimple(stream, dataStart + 9, charLen, isUtf16)
                    cellsByRow.getOrPut(row) { mutableMapOf() }[col] = sanitizeCellText(text)
                }
                0x0203 -> if (inFirstSheet && recLen >= 14) { // NUMBER
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val col = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val num = buf.getDouble(dataStart + 6)
                    cellsByRow.getOrPut(row) { mutableMapOf() }[col] = cleanNumericString(num.toString())
                }
                0x027E -> if (inFirstSheet && recLen >= 10) { // RK
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val col = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val rkVal = decodeRkNumber(buf.getInt(dataStart + 6))
                    cellsByRow.getOrPut(row) { mutableMapOf() }[col] = cleanNumericString(rkVal.toString())
                }
                0x00BD -> if (inFirstSheet && recLen >= 6) { // MULRK
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val firstCol = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val lastCol = buf.getShort(dataStart + recLen - 2).toInt() and 0xFFFF
                    var cursor = dataStart + 4
                    for (col in firstCol..lastCol) {
                        if (cursor + 6 > dataStart + recLen - 2) break
                        val rkVal = decodeRkNumber(buf.getInt(cursor + 2))
                        cellsByRow.getOrPut(row) { mutableMapOf() }[col] = cleanNumericString(rkVal.toString())
                        cursor += 6
                    }
                }
                0x0006 -> if (inFirstSheet && recLen >= 14) { // FORMULA
                    val row = buf.getShort(dataStart).toInt() and 0xFFFF
                    val col = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                    val marker = buf.getShort(dataStart + 12).toInt() and 0xFFFF
                    if (marker == 0xFFFF) {
                        val specialType = stream[dataStart + 6].toInt() and 0xFF
                        if (specialType == 0) { // String result in next STRING record (0x0207)
                            lastFormulaRow = row
                            lastFormulaCol = col
                        }
                    } else {
                        val num = buf.getDouble(dataStart + 6)
                        cellsByRow.getOrPut(row) { mutableMapOf() }[col] = cleanNumericString(num.toString())
                    }
                }
                0x0207 -> if (inFirstSheet && lastFormulaRow >= 0 && recLen >= 3) { // STRING (formula result)
                    val charLen = buf.getShort(dataStart).toInt() and 0xFFFF
                    val flags = stream[dataStart + 2].toInt() and 0xFF
                    val isUtf16 = (flags and 0x01) != 0
                    val text = readBiffStringSimple(stream, dataStart + 3, charLen, isUtf16)
                    cellsByRow.getOrPut(lastFormulaRow) { mutableMapOf() }[lastFormulaCol] = sanitizeCellText(text)
                    lastFormulaRow = -1
                    lastFormulaCol = -1
                }
            }

            pos = dataStart + recLen
        }

        return cellsByRow.entries
            .sortedBy { it.key }
            .map { (_, colMap) ->
                val maxCol = colMap.keys.maxOrNull() ?: 0
                List(maxCol + 1) { idx -> colMap[idx].orEmpty() }
            }
            .filter { row -> row.any { it.isNotBlank() } }
    }

    private fun parseBiff8Sst(chunks: List<ByteArray>): List<String> {
        if (chunks.isEmpty() || chunks[0].size < 8) return emptyList()
        val firstBuf = ByteBuffer.wrap(chunks[0]).order(ByteOrder.LITTLE_ENDIAN)
        val uniqueCount = firstBuf.getInt(4).coerceIn(0, 200_000)

        var chunkIdx = 0
        var offset = 8

        fun ensureByte(): Boolean {
            while (chunkIdx < chunks.size && offset >= chunks[chunkIdx].size) {
                chunkIdx++
                offset = 0
            }
            return chunkIdx < chunks.size
        }

        fun readByte(): Int {
            if (!ensureByte()) return -1
            return chunks[chunkIdx][offset++].toInt() and 0xFF
        }

        fun readU16(): Int {
            val b0 = readByte()
            val b1 = readByte()
            if (b0 < 0 || b1 < 0) return -1
            return b0 or (b1 shl 8)
        }

        fun readI32(): Int {
            val b0 = readByte()
            val b1 = readByte()
            val b2 = readByte()
            val b3 = readByte()
            if (b3 < 0) return -1
            return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        }

        fun skipBytes(count: Int) {
            var remaining = count
            while (remaining > 0 && ensureByte()) {
                val avail = chunks[chunkIdx].size - offset
                val step = minOf(remaining, avail)
                offset += step
                remaining -= step
            }
        }

        val result = ArrayList<String>(uniqueCount)
        for (s in 0 until uniqueCount) {
            val charCount = readU16()
            if (charCount < 0) break
            val flags = readByte()
            if (flags < 0) break

            var isUtf16 = (flags and 0x01) != 0
            val hasExt = (flags and 0x04) != 0
            val hasRich = (flags and 0x08) != 0

            val richRuns = if (hasRich) readU16().coerceAtLeast(0) else 0
            val extLen = if (hasExt) readI32().coerceAtLeast(0) else 0

            val sb = StringBuilder(charCount)
            var charsLeft = charCount
            while (charsLeft > 0) {
                if (offset >= chunks[chunkIdx].size) {
                    chunkIdx++
                    offset = 0
                    if (chunkIdx >= chunks.size) break
                    // First byte of a CONTINUE chunk splitting string chars is a new compression flag!
                    val contFlags = chunks[chunkIdx][offset++].toInt() and 0xFF
                    isUtf16 = (contFlags and 0x01) != 0
                }
                val bytesAvail = chunks[chunkIdx].size - offset
                val bytesPerChar = if (isUtf16) 2 else 1
                val charsHere = minOf(charsLeft, bytesAvail / bytesPerChar)
                if (charsHere <= 0) break
                if (isUtf16) {
                    for (k in 0 until charsHere) {
                        val lo = chunks[chunkIdx][offset++].toInt() and 0xFF
                        val hi = chunks[chunkIdx][offset++].toInt() and 0xFF
                        sb.append((lo or (hi shl 8)).toChar())
                    }
                } else {
                    for (k in 0 until charsHere) {
                        val ch = chunks[chunkIdx][offset++].toInt() and 0xFF
                        sb.append(ch.toChar())
                    }
                }
                charsLeft -= charsHere
            }

            if (richRuns > 0) skipBytes(richRuns * 4)
            if (extLen > 0) skipBytes(extLen)
            result.add(sanitizeCellText(sb.toString()))
        }
        return result
    }

    private fun readBiffStringSimple(data: ByteArray, start: Int, charLen: Int, isUtf16: Boolean): String {
        val byteCount = if (isUtf16) charLen * 2 else charLen
        if (start < 0 || start + byteCount > data.size) return ""
        return if (isUtf16) {
            String(data, start, byteCount, StandardCharsets.UTF_16LE)
        } else {
            String(data, start, byteCount, StandardCharsets.ISO_8859_1)
        }
    }

    private fun decodeRkNumber(rk: Int): Double {
        val isDiv100 = (rk and 0x01) != 0
        val isInt = (rk and 0x02) != 0
        val base = if (isInt) {
            (rk shr 2).toDouble()
        } else {
            val bits = (rk.toLong() and 0xFFFFFFFCL) shl 32
            java.lang.Double.longBitsToDouble(bits)
        }
        return if (isDiv100) base / 100.0 else base
    }

    // ---- CSV / TSV Parser with Encoding & Binary Guard ----

    private fun looksLikeBinaryData(bytes: ByteArray): Boolean {
        if (bytes.size >= 4) {
            // PDF, PNG, JPEG, GIF, GZIP, RAR, 7z signatures
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if (b0 == 0x25 && b1 == 0x50 && b2 == 0x44 && b3 == 0x46) return true // %PDF
            if (b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47) return true // PNG
            if (b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF) return true // JPEG
            if (b0 == 0x1F && b1 == 0x8B) return true // GZIP
            // UTF-16 BOM is valid text!
            if ((b0 == 0xFF && b1 == 0xFE) || (b0 == 0xFE && b1 == 0xFF)) return false
        }

        val sampleLen = minOf(bytes.size, 4096)
        var suspiciousControlCount = 0
        var nullCount = 0
        for (i in 0 until sampleLen) {
            val v = bytes[i].toInt() and 0xFF
            if (v == 0) {
                nullCount++
            } else if (v < 0x20 && v != 0x09 && v != 0x0A && v != 0x0D) {
                suspiciousControlCount++
            }
        }
        // Any null byte without UTF-16 BOM or >1.5% non-whitespace control bytes means binary!
        if (nullCount > 0) return true
        return suspiciousControlCount > (sampleLen * 0.015).coerceAtLeast(3.0)
    }

    private fun decodeTextSafely(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && b1 == 0xFE) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
            }
            if (b0 == 0xFE && b1 == 0xFF) {
                return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
            }
        }
        if (bytes.size >= 3 &&
            (bytes[0].toInt() and 0xFF) == 0xEF &&
            (bytes[1].toInt() and 0xFF) == 0xBB &&
            (bytes[2].toInt() and 0xFF) == 0xBF
        ) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }

        // Strict UTF-8 first; if invalid UTF-8 bytes exist, fall back to Windows-1252 / Latin-1
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, StandardCharsets.ISO_8859_1)
        }
    }

    private fun parseCsv(bytes: ByteArray): List<List<String>> {
        val text = decodeTextSafely(bytes)
        if (text.isBlank()) return emptyList()

        val sampleLines = text.lineSequence().filter { it.isNotBlank() }.take(30).toList()
        if (sampleLines.isEmpty()) return emptyList()
        val delimiter = detectDelimiter(sampleLines)

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length

        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(sanitizeCellText(field.toString()))
                        field.clear()
                    }
                    '\r' -> {
                        if (i + 1 < len && text[i + 1] == '\n') i++
                        currentRow.add(sanitizeCellText(field.toString()))
                        field.clear()
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    '\n' -> {
                        currentRow.add(sanitizeCellText(field.toString()))
                        field.clear()
                        if (currentRow.any { it.isNotBlank() }) {
                            rows.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(sanitizeCellText(field.toString()))
            if (currentRow.any { it.isNotBlank() }) {
                rows.add(currentRow.toList())
            }
        }
        return rows
    }

    private fun detectDelimiter(sampleLines: List<String>): Char {
        val candidates = listOf(',', ';', '\t')
        return candidates.maxByOrNull { delim -> sampleLines.sumOf { line -> line.count { it == delim } } }
            ?.takeIf { delim -> sampleLines.sumOf { line -> line.count { it == delim } } > 0 }
            ?: ','
    }

    // ---- Shared Utilities & Column Mapping ----

    private fun sanitizeCellText(raw: String): String {
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (ch == '\uFFFD') continue
                if (ch.code < 0x20 && ch != '\t' && ch != '\n' && ch != '\r') continue
                append(ch)
            }
        }
        return cleaned.trim()
    }

    private fun localTag(rawName: String?): String {
        if (rawName == null) return ""
        val colon = rawName.indexOf(':')
        return if (colon >= 0) rawName.substring(colon + 1) else rawName
    }

    private fun columnRefToIndex(cellRef: String): Int {
        var col = 0
        for (ch in cellRef) {
            if (ch in 'A'..'Z') {
                col = col * 26 + (ch - 'A' + 1)
            } else if (ch in 'a'..'z') {
                col = col * 26 + (ch - 'a' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun rowRefToNumber(cellRef: String): Int {
        val digits = cellRef.dropWhile { it.isLetter() }
        return digits.toIntOrNull() ?: 0
    }

    private fun isHttpUrl(value: String): Boolean {
        val lower = value.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    private fun cleanNumericString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val asDouble = trimmed.toDoubleOrNull() ?: return trimmed
        return if (asDouble % 1.0 == 0.0 && asDouble in -1e12..1e12) {
            asDouble.toLong().toString()
        } else {
            trimmed
        }
    }

    private data class HeaderMatch(
        val rowIndex: Int,
        val subjectCol: Int,
        val lectureCol: Int,
        val weekCol: Int,
        val dayCol: Int,
        val materialCols: List<Int>,
        val typeCol: Int,
        val score: Int
    )

    private fun findBestHeader(grid: List<List<ParsedCell>>): HeaderMatch? {
        // Scan up to 80 rows to skip top title banners or subject summary tables (e.g. Block Guide sheets)
        var bestHeader: HeaderMatch? = null
        val scanLimit = minOf(80, grid.size)
        for (rIdx in 0 until scanLimit) {
            val row = grid[rIdx]
            var sCol = -1
            var lCol = -1
            var wCol = -1
            var dCol = -1
            val mCols = mutableListOf<Int>()
            var tCol = -1
            row.forEachIndexed { idx, cell ->
                val norm = cell.text.trim().lowercase()
                    .replace(Regex("[_\\-]+"), " ")
                    .replace(Regex("\\s+"), " ")
                if (norm.isEmpty()) return@forEachIndexed

                val isSummaryCountCol = norm.contains("total") ||
                    norm.contains("count") ||
                    norm.startsWith("no ") ||
                    norm.startsWith("no.") ||
                    norm.startsWith("number of") ||
                    norm.startsWith("#")
                if (isSummaryCountCol) return@forEachIndexed

                when {
                    sCol == -1 && (
                        norm == "subject" || norm == "subjects" || norm == "course" ||
                            norm == "module" || norm == "discipline" || norm == "department" ||
                            norm.contains("subject")
                        ) -> sCol = idx

                    lCol == -1 && (
                        norm == "lecture name" || norm == "lecture" || norm == "lecture title" ||
                            norm == "title" || norm == "topic" || norm == "name" ||
                            norm == "session" || norm == "session name" ||
                            norm.contains("lecture")
                        ) -> lCol = idx

                    wCol == -1 && (norm == "week" || norm == "wk" || norm.startsWith("week")) ->
                        wCol = idx

                    dCol == -1 && (norm == "day" || norm == "weekday" || norm.startsWith("day")) ->
                        dCol = idx

                    tCol == -1 && (
                        norm == "type" || norm == "session type" || norm == "category" ||
                            norm == "kind" || norm.contains("type")
                        ) -> tCol = idx

                    norm == "material" || norm == "materials" || norm == "link" ||
                        norm == "links" || norm == "resource" || norm == "resources" ||
                        norm == "file" || norm == "files" || norm == "slides" ||
                        norm == "reference" || norm == "references" || norm == "url" ||
                        norm == "urls" || norm == "attachment" || norm == "attachments" ||
                        norm == "video" || norm == "videos" || norm == "recording" ||
                        norm == "recordings" || norm.contains("material") ||
                        norm.contains("link") || norm.contains("slide") -> mCols.add(idx)
                }
            }

            val extraCols = listOf(wCol >= 0, dCol >= 0, mCols.isNotEmpty(), tCol >= 0).count { it }
            val score = when {
                sCol >= 0 && lCol >= 0 -> 10 + extraCols * 2
                (sCol >= 0 || lCol >= 0) && extraCols >= 2 -> 5 + extraCols
                else -> 0
            }

            if (score > 0 && (bestHeader == null || score > bestHeader.score)) {
                bestHeader = HeaderMatch(
                    rowIndex = rIdx,
                    subjectCol = sCol,
                    lectureCol = lCol,
                    weekCol = wCol,
                    dayCol = dCol,
                    materialCols = mCols.toList(),
                    typeCol = tCol,
                    score = score
                )
            }
        }
        return bestHeader
    }

    private fun mapGridToLectures(grid: List<List<ParsedCell>>): ParsedSpreadsheet {
        if (grid.isEmpty()) {
            throw IllegalArgumentException("No readable rows were found in this spreadsheet.")
        }

        val bestHeader = findBestHeader(grid)

        val subjectCol: Int
        val lectureCol: Int
        val weekCol: Int
        val dayCol: Int
        val materialCols: List<Int>
        val typeCol: Int
        val dataRows: List<List<ParsedCell>>

        if (bestHeader != null) {
            subjectCol = if (bestHeader.subjectCol >= 0) bestHeader.subjectCol else 0
            lectureCol = if (bestHeader.lectureCol >= 0) bestHeader.lectureCol else if (subjectCol == 0) 1 else 0
            weekCol = bestHeader.weekCol
            dayCol = bestHeader.dayCol
            materialCols = bestHeader.materialCols
            typeCol = bestHeader.typeCol
            dataRows = grid.drop(bestHeader.rowIndex + 1)
        } else {
            subjectCol = 0
            lectureCol = 1
            weekCol = 2
            dayCol = 3
            materialCols = emptyList()
            typeCol = 4
            dataRows = grid
        }

        val result = mutableListOf<ImportedLectureRow>()
        var invalidCount = 0
        var lastValidWeek: Int? = null

        for ((dataIdx, row) in dataRows.withIndex()) {
            if (row.none { it.hasAnyContent }) continue
            val subject = row.getOrNull(subjectCol)?.text?.trim().orEmpty()
            val lectureName = row.getOrNull(lectureCol)?.text?.trim().orEmpty()

            if (subject.isBlank() || lectureName.isBlank()) {
                invalidCount++
                continue
            }

            // Skip repeated header rows or summary "Total | 70" rows
            if (subject.equals("subject", ignoreCase = true) &&
                (lectureName.equals("lecture name", ignoreCase = true) || lectureName.equals("lecture", ignoreCase = true))
            ) {
                continue
            }
            if (subject.equals("total", ignoreCase = true) && lectureName.all { it.isDigit() }) {
                continue
            }

            val weekRaw = if (weekCol >= 0) row.getOrNull(weekCol)?.text.orEmpty() else ""
            val week = if (weekRaw.isBlank() && lastValidWeek != null) {
                lastValidWeek
            } else {
                extractWeekNumber(weekRaw).also { lastValidWeek = it }
            }
            val day = if (dayCol >= 0) row.getOrNull(dayCol)?.text?.trim().orEmpty() else ""
            val typeRaw = if (typeCol >= 0) row.getOrNull(typeCol)?.text?.trim().orEmpty() else ""
            val type = if (typeRaw.isNotBlank()) {
                SessionType.fromRaw(typeRaw)
            } else {
                SessionType.fromRaw(lectureName)
            }

            val materials = if (materialCols.isNotEmpty()) {
                materialCols.flatMap { col -> parseMaterialCell(row.getOrNull(col)) }
            } else {
                emptyList()
            }

            result.add(
                ImportedLectureRow(
                    subject = subject,
                    lectureName = lectureName,
                    week = week,
                    day = day,
                    type = type,
                    materials = materials,
                    rowIndex = dataIdx + 1
                )
            )
        }

        if (result.isEmpty()) {
            throw IllegalArgumentException(
                "No valid lecture rows found. Ensure your sheet has Subject and Lecture Name columns."
            )
        }

        return ParsedSpreadsheet(rows = result, skippedInvalidRows = invalidCount)
    }

    /**
     * Parses a material cell into one or more [ImportedMaterial] items:
     * - Commas `,` keep surrounding text attached to the first material (e.g. "Pharmacodynamics.pdf, old").
     * - A `+` separator (or newline) starts a new piece of material (e.g. "Material from Book + slides.pdf").
     * - Every additional hyperlink (whether rich-text `<text:a>`, `=HYPERLINK()`, or pasted `https://...` URL)
     *   is embedded as its own distinct clickable [MaterialType.LINK] item.
     */
    private fun parseMaterialCell(cell: ParsedCell?): List<ImportedMaterial> {
        if (cell == null || !cell.hasAnyContent) return emptyList()

        // 1. Build initial rich-text runs
        val baseRuns: List<CellRun> = when {
            cell.runs.isNotEmpty() -> cell.runs
            cell.text.isNotBlank() -> listOf(CellRun(text = cell.text, hyperlink = null))
            else -> emptyList()
        }

        // 2. Expand plain-text https:// URLs inside unlinked runs into linked runs
        val expandedRuns = expandInlineUrls(baseRuns).toMutableList()

        // 3. Reconcile XLSX cell-level <hyperlink> targets not already represented in runs
        val existingUrls = expandedRuns.mapNotNull { it.hyperlink?.lowercase() }.toMutableSet()
        val extraCellLinks = cell.cellHyperlinks
            .map(::unwrapGoogleRedirectUrl)
            .filter { isHttpUrl(it) && existingUrls.add(it.lowercase()) }

        if (extraCellLinks.isNotEmpty()) {
            attachCellLevelHyperlinks(expandedRuns, extraCellLinks)
        }

        // 4. Merge adjacent linked runs that share the exact same URL (e.g. half-bold link in Google Sheets)
        val normalizedRuns = mergeAdjacentSameUrlRuns(expandedRuns)
        if (normalizedRuns.isEmpty()) return emptyList()

        // 5. Split into material groups on '+' (and newlines) without splitting medical terms like "Gram+"
        val groups = splitRunsIntoMaterialGroups(normalizedRuns)

        // 6. Convert each group into materials (1 material if 0 or 1 link; N separate links if >=2 links)
        val rawMaterials = mutableListOf<ImportedMaterial>()
        for (group in groups) {
            rawMaterials.addAll(convertGroupToMaterials(group))
        }

        // 7. Deduplicate identical links/texts and disambiguate identical fallback titles
        val deduped = mutableListOf<ImportedMaterial>()
        val seenKeys = HashSet<String>()
        for (item in rawMaterials) {
            val key = if (item.type == MaterialType.LINK) {
                "LINK||${item.content.trim().lowercase()}"
            } else {
                "TEXT||${item.content.trim().lowercase()}"
            }
            if (seenKeys.add(key)) {
                deduped.add(item)
            }
        }

        return disambiguateDuplicateLinkTitles(deduped)
    }

    private fun expandInlineUrls(runs: List<CellRun>): List<CellRun> {
        val urlRegex = Regex("https?://[^\\s,;\"'<>+]+", RegexOption.IGNORE_CASE)
        val out = mutableListOf<CellRun>()
        for (run in runs) {
            val existingHref = run.hyperlink?.let(::unwrapGoogleRedirectUrl)?.takeIf(::isHttpUrl)
            if (existingHref != null) {
                out.add(CellRun(text = run.text, hyperlink = existingHref))
                continue
            }
            val matches = urlRegex.findAll(run.text).toList()
            if (matches.isEmpty()) {
                if (run.text.isNotEmpty()) out.add(run)
                continue
            }
            var cursor = 0
            for (m in matches) {
                if (m.range.first > cursor) {
                    out.add(CellRun(text = run.text.substring(cursor, m.range.first), hyperlink = null))
                }
                val rawMatch = m.value
                val cleanUrl = unwrapGoogleRedirectUrl(rawMatch.trimEnd('.', ')', ']', ',', ';'))
                val trailingLen = rawMatch.length - rawMatch.trimEnd('.', ')', ']', ',', ';').length
                out.add(CellRun(text = cleanUrl, hyperlink = cleanUrl))
                if (trailingLen > 0) {
                    val trailing = rawMatch.substring(rawMatch.length - trailingLen)
                    out.add(CellRun(text = trailing, hyperlink = null))
                }
                cursor = m.range.last + 1
            }
            if (cursor < run.text.length) {
                out.add(CellRun(text = run.text.substring(cursor), hyperlink = null))
            }
        }
        return out
    }

    private fun attachCellLevelHyperlinks(runs: MutableList<CellRun>, extraLinks: List<String>) {
        if (runs.isEmpty()) {
            extraLinks.forEach { url -> runs.add(CellRun(text = "", hyperlink = url)) }
            return
        }

        val hasAnyInlineLink = runs.any { it.hyperlink != null }
        if (!hasAnyInlineLink) {
            // Typical XLSX cell: text + 1 (or more) cell-level <hyperlink>
            val groups = splitRunsIntoMaterialGroups(runs)
            if (groups.size == 1 && extraLinks.size == 1) {
                // Single material (commas stay part of its title!)
                val combinedText = runs.joinToString("") { it.text }
                runs.clear()
                runs.add(CellRun(text = combinedText, hyperlink = extraLinks[0]))
                return
            }

            if (groups.size >= 2 && extraLinks.size == 1) {
                // e.g. "Material from Book + Reversible cell injury.pdf" with 1 XLSX hyperlink:
                // attach link to the piece that looks like a file/document, else the first piece.
                val targetGroupIdx = groups.indexOfFirst { g ->
                    val t = g.joinToString("") { it.text }
                    FILE_EXTENSION_REGEX.containsMatchIn(t)
                }.takeIf { it >= 0 } ?: 0

                runs.clear()
                groups.forEachIndexed { idx, g ->
                    if (idx > 0) runs.add(CellRun(text = " + ", hyperlink = null))
                    val text = g.joinToString("") { it.text }
                    if (idx == targetGroupIdx) {
                        runs.add(CellRun(text = text, hyperlink = extraLinks[0]))
                    } else {
                        runs.add(CellRun(text = text, hyperlink = null))
                    }
                }
                return
            }

            if (groups.size == extraLinks.size) {
                runs.clear()
                groups.forEachIndexed { idx, g ->
                    if (idx > 0) runs.add(CellRun(text = " + ", hyperlink = null))
                    runs.add(CellRun(text = g.joinToString("") { it.text }, hyperlink = extraLinks[idx]))
                }
                return
            }

            // Fallback: attach first to whole text, append any additional links
            val combinedText = runs.joinToString("") { it.text }
            runs.clear()
            runs.add(CellRun(text = combinedText, hyperlink = extraLinks[0]))
            for (i in 1 until extraLinks.size) {
                runs.add(CellRun(text = "", hyperlink = extraLinks[i]))
            }
            return
        }

        // Cell already had inline URL(s) (e.g. "https://youtu.be/... , Pharmacokinetics.pptx")
        // AND a different cell-level <hyperlink> (e.g. Drive link for Pharmacokinetics.pptx)!
        var linkCursor = 0
        for (i in runs.indices) {
            if (linkCursor >= extraLinks.size) break
            val r = runs[i]
            if (r.hyperlink == null) {
                val cleaned = stripEdgeSeparators(r.text)
                if (!isPlaceholderMaterial(cleaned)) {
                    runs[i] = CellRun(text = cleaned, hyperlink = extraLinks[linkCursor++])
                }
            }
        }
        while (linkCursor < extraLinks.size) {
            runs.add(CellRun(text = "", hyperlink = extraLinks[linkCursor++]))
        }
    }

    private fun mergeAdjacentSameUrlRuns(runs: List<CellRun>): List<CellRun> {
        if (runs.size <= 1) return runs
        val merged = mutableListOf<CellRun>()
        var i = 0
        while (i < runs.size) {
            val cur = runs[i]
            if (cur.hyperlink == null) {
                merged.add(cur)
                i++
                continue
            }
            val sb = StringBuilder(cur.text)
            val url = cur.hyperlink
            var j = i + 1
            while (j < runs.size) {
                val next = runs[j]
                if (next.hyperlink != null && next.hyperlink.equals(url, ignoreCase = true)) {
                    sb.append(next.text)
                    j++
                } else if (
                    next.hyperlink == null &&
                    next.text.isBlank() &&
                    !next.text.contains('\n') &&
                    j + 1 < runs.size &&
                    runs[j + 1].hyperlink != null &&
                    runs[j + 1].hyperlink.equals(url, ignoreCase = true)
                ) {
                    sb.append(next.text)
                    sb.append(runs[j + 1].text)
                    j += 2
                } else {
                    break
                }
            }
            merged.add(CellRun(text = sb.toString(), hyperlink = url))
            i = j
        }
        return merged
    }

    private fun splitRunsIntoMaterialGroups(runs: List<CellRun>): List<List<CellRun>> {
        val groups = mutableListOf<MutableList<CellRun>>()
        var current = mutableListOf<CellRun>()

        fun flushGroup() {
            if (current.any { it.hyperlink != null || it.text.isNotBlank() }) {
                groups.add(current)
            }
            current = mutableListOf()
        }

        // Split on:
        // 1. newlines (\r?\n)
        // 2. space + '+' + space ("A + B")
        // 3. file extension or ')' followed by '+' ("part1.pdf+part2.pdf")
        // Avoid splitting medical ion/stain notation like "Gram+ bacteria" or "Na+ channels"
        val internalPlusSplitRegex = Regex(
            "(?:\\r?\\n|\\s+\\+\\s+|(?<=\\.(?:pdf|pptx?|docx?|mp4|mkv|avi|xlsx?|png|jpe?g)|\\))\\s*\\+\\s*)",
            RegexOption.IGNORE_CASE
        )

        runs.forEachIndexed { idx, run ->
            if (run.hyperlink != null) {
                current.add(run)
                return@forEachIndexed
            }

            val prevIsLink = idx > 0 && runs[idx - 1].hyperlink != null
            val nextIsLink = idx + 1 < runs.size && runs[idx + 1].hyperlink != null
            var text = run.text

            // If a link is immediately followed by "+..." (e.g. "<link1>+ text" or "<link1> +"), split!
            if (prevIsLink && Regex("^\\s*\\+\\s*").containsMatchIn(text)) {
                flushGroup()
                text = text.replaceFirst(Regex("^\\s*\\+\\s*"), "")
            }

            // Check if text ends with "+" right before another link (e.g. "text + <link2>" or "text+<link2>")
            val endsWithPlusBeforeLink = nextIsLink && Regex("\\s*\\+\\s*$").containsMatchIn(text)
            if (endsWithPlusBeforeLink) {
                text = text.replaceFirst(Regex("\\s*\\+\\s*$"), "")
            }

            val parts = internalPlusSplitRegex.split(text)
            parts.forEachIndexed { pIdx, part ->
                if (pIdx > 0) flushGroup()
                if (part.isNotEmpty()) {
                    current.add(CellRun(text = part, hyperlink = null))
                }
            }

            if (endsWithPlusBeforeLink) {
                flushGroup()
            }
        }
        flushGroup()
        return groups
    }

    private fun convertGroupToMaterials(group: List<CellRun>): List<ImportedMaterial> {
        val linkedIndices = group.indices.filter { group[it].hyperlink != null }

        // Case 0: Plain text material (no hyperlinks; commas remain part of the title!)
        if (linkedIndices.isEmpty()) {
            val combined = normalizeMaterialDisplay(group.joinToString("") { it.text })
            if (isPlaceholderMaterial(combined)) return emptyList()
            return listOf(
                ImportedMaterial(
                    title = combined.take(90),
                    type = MaterialType.TEXT,
                    content = combined
                )
            )
        }

        // Case 1: Single hyperlink in this group — any comma-separated text stays part of THIS material's title!
        if (linkedIndices.size == 1) {
            val linkIdx = linkedIndices.first()
            val linkRun = group[linkIdx]
            val url = linkRun.hyperlink!!
            val linkTextRaw = linkRun.text.trim()
            val linkTextIsRawUrl = linkTextRaw.isBlank() || isHttpUrl(linkTextRaw)

            val beforeText = group.take(linkIdx).joinToString("") { it.text }.trim()
            val afterText = group.drop(linkIdx + 1).joinToString("") { it.text }.trim()

            val title = if (linkTextIsRawUrl) {
                // If there is a clean prefix label like "Slides:" before a raw URL and nothing after
                val cleanPrefix = beforeText.trimEnd(':', '-', '—', '–', ' ')
                when {
                    cleanPrefix.isNotBlank() && afterText.isBlank() && !isPlaceholderMaterial(cleanPrefix) -> {
                        normalizeMaterialDisplay(cleanPrefix)
                    }
                    else -> {
                        val combined = buildString {
                            if (beforeText.isNotBlank()) append(beforeText).append(' ')
                            append(deriveLinkTitle(url))
                            if (afterText.isNotBlank()) {
                                if (!afterText.startsWith(",") && !afterText.startsWith(";")) append(' ')
                                append(afterText)
                            }
                        }
                        normalizeMaterialDisplay(combined)
                    }
                }
            } else {
                val combined = group.joinToString("") { it.text }
                normalizeMaterialDisplay(combined)
            }

            val finalTitle = if (isPlaceholderMaterial(title)) deriveLinkTitle(url) else title.take(90)
            return listOf(
                ImportedMaterial(
                    title = finalTitle,
                    type = MaterialType.LINK,
                    content = url
                )
            )
        }

        // Case 2: Multiple hyperlinks in the same group — every hyperlink is its own separate LINK material!
        val results = mutableListOf<ImportedMaterial>()
        for (pos in linkedIndices.indices) {
            val idx = linkedIndices[pos]
            val run = group[idx]
            val url = run.hyperlink!!
            val rawLabel = run.text.trim()
            val labelIsRawUrl = rawLabel.isBlank() || isHttpUrl(rawLabel)

            // Look at unlinked text immediately before this link (since previous link or start of group)
            val prevBound = if (pos == 0) 0 else linkedIndices[pos - 1] + 1
            val betweenPrevRaw = group.subList(prevBound, idx).joinToString("") { it.text }

            // Look at unlinked text immediately after this link (up to next link or end of group)
            val nextBound = if (pos == linkedIndices.lastIndex) group.size else linkedIndices[pos + 1]
            val betweenNextRaw = group.subList(idx + 1, nextBound).joinToString("") { it.text }

            // Check if there is a comma-attached modifier for THIS link (e.g. "<link1>, old , <link2>" or "<link2>, old")
            val attachedSuffix = extractCommaModifierForLink(
                textAfterLink = betweenNextRaw,
                hasFollowingLink = pos < linkedIndices.lastIndex
            )

            // Check if there is a label prefix right before a raw URL (e.g. "Video: https://youtu.be/...")
            val prefixLabel = if (labelIsRawUrl) {
                extractPrefixLabelForRawUrl(betweenPrevRaw, hasPrecedingLink = pos > 0)
            } else null

            val baseTitle = when {
                !labelIsRawUrl -> normalizeMaterialDisplay(rawLabel)
                !prefixLabel.isNullOrBlank() -> normalizeMaterialDisplay(prefixLabel)
                else -> deriveLinkTitle(url)
            }

            val fullTitle = if (!attachedSuffix.isNullOrBlank()) {
                normalizeMaterialDisplay("$baseTitle, $attachedSuffix")
            } else {
                baseTitle
            }

            val finalTitle = if (isPlaceholderMaterial(fullTitle)) deriveLinkTitle(url) else fullTitle.take(90)
            results.add(
                ImportedMaterial(
                    title = finalTitle,
                    type = MaterialType.LINK,
                    content = url
                )
            )
        }
        return results
    }

    /**
     * Extracts a comma-attached modifier belonging to the link right before [textAfterLink].
     * - For `" , "` (pure separator between two links) -> returns null.
     * - For `", old , "` (between two links) -> returns `"old"`.
     * - For `" , old"` (after the last link) -> returns `"old"`.
     */
    private fun extractCommaModifierForLink(textAfterLink: String, hasFollowingLink: Boolean): String? {
        val trimmed = textAfterLink.trim()
        if (trimmed.isEmpty()) return null
        if (!hasFollowingLink) {
            val cleaned = stripEdgeSeparators(trimmed)
            return cleaned.takeIf { !isPlaceholderMaterial(it) }
        }
        // Between two links: if it starts with a comma, check for an attached modifier (e.g. ", old , " or ", old ")
        if (trimmed.startsWith(",")) {
            val afterFirstComma = trimmed.removePrefix(",").trim()
            if (afterFirstComma.isEmpty()) return null
            val commaIdx = afterFirstComma.indexOf(',')
            val candidate = if (commaIdx > 0) afterFirstComma.substring(0, commaIdx) else afterFirstComma
            val mod = stripEdgeSeparators(candidate)
            if (
                mod.isNotBlank() &&
                !isPlaceholderMaterial(mod) &&
                !candidate.trim().endsWith(":") &&
                !candidate.trim().endsWith("-")
            ) {
                return mod
            }
        }
        return null
    }

    private fun extractPrefixLabelForRawUrl(textBeforeLink: String, hasPrecedingLink: Boolean): String? {
        val candidate = if (hasPrecedingLink) {
            textBeforeLink.substringAfterLast(',').substringAfterLast(';').substringAfterLast('|')
        } else {
            textBeforeLink
        }.trim()
        if (candidate.isEmpty()) return null
        if (candidate.endsWith(":") || candidate.endsWith("-") || candidate.endsWith("–") || candidate.endsWith("—")) {
            val clean = candidate.trimEnd(':', '-', '–', '—', ' ').trim()
            if (clean.isNotBlank() && !isPlaceholderMaterial(clean)) return clean
        }
        return null
    }

    private fun disambiguateDuplicateLinkTitles(items: List<ImportedMaterial>): List<ImportedMaterial> {
        val linkTitleCounts = items
            .filter { it.type == MaterialType.LINK }
            .groupingBy { it.title.lowercase() }
            .eachCount()
        if (linkTitleCounts.values.none { it > 1 }) return items

        val seenCounters = mutableMapOf<String, Int>()
        return items.map { item ->
            if (item.type != MaterialType.LINK) return@map item
            val key = item.title.lowercase()
            if ((linkTitleCounts[key] ?: 0) > 1) {
                val n = (seenCounters[key] ?: 0) + 1
                seenCounters[key] = n
                item.copy(title = "${item.title} ($n)".take(90))
            } else {
                item
            }
        }
    }

    private fun extractFormulaHyperlinks(formula: String): List<CellRun> {
        if (formula.isBlank() || !formula.contains("HYPERLINK", ignoreCase = true)) return emptyList()
        val regex = Regex(
            """HYPERLINK\s*\(\s*"(https?://[^"]+)"\s*(?:[,;]\s*"([^"]*)")?\s*\)""",
            RegexOption.IGNORE_CASE
        )
        return regex.findAll(formula).mapNotNull { m ->
            val url = unwrapGoogleRedirectUrl(m.groupValues[1])
            if (!isHttpUrl(url)) return@mapNotNull null
            val label = m.groupValues.getOrNull(2).orEmpty().trim()
            CellRun(text = label, hyperlink = url)
        }.toList()
    }

    private fun unwrapGoogleRedirectUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase()
        if (!lower.startsWith("https://www.google.com/url?") &&
            !lower.startsWith("http://www.google.com/url?") &&
            !lower.startsWith("https://google.com/url?")
        ) {
            return trimmed
        }
        val query = trimmed.substringAfter('?', "")
        for (pair in query.split('&')) {
            val key = pair.substringBefore('=')
            if (key == "q" || key == "url") {
                val encoded = pair.substringAfter('=', "")
                val decoded = runCatching {
                    java.net.URLDecoder.decode(encoded, StandardCharsets.UTF_8.name())
                }.getOrNull()?.trim()
                if (!decoded.isNullOrBlank() && isHttpUrl(decoded)) {
                    return decoded
                }
            }
        }
        return trimmed
    }

    private fun stripEdgeSeparators(text: String): String =
        text.trim(' ', '\t', '\n', '\r', ',', ';', '|', '+', '-', '/', '&', '·')

    private val FILE_EXTENSION_REGEX = Regex(
        "\\.(?:pdf|pptx?|docx?|mp4|mkv|avi|mov|xlsx?|png|jpe?g)\\b",
        RegexOption.IGNORE_CASE
    )

    private fun isPlaceholderMaterial(text: String): Boolean {
        val norm = text.trim().lowercase()
        if (norm.isEmpty()) return true
        return norm in setOf(
            "tbd", "tba", "n/a", "na", "none", "nil", "-", "--", "—", "soon", "pending", "coming soon"
        )
    }

    private fun normalizeMaterialDisplay(text: String): String =
        text.trim()
            .replace(Regex("\\s*,\\s*"), ", ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',', ';')

    private fun deriveLinkTitle(url: String): String {
        val host = runCatching { URI(url).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
        return when {
            host.contains("youtu.be") || host.contains("youtube.com") -> "YouTube Video"
            host.contains("drive.google.com") -> "Google Drive File"
            host.contains("docs.google.com") -> "Google Docs"
            host.contains("dropbox.com") -> "Dropbox File"
            host.contains("onedrive") || host.contains("sharepoint") -> "OneDrive File"
            host.contains("t.me") || host.contains("telegram") -> "Telegram Resource"
            host.isNotBlank() -> host
            else -> "Study Link"
        }
    }

    private fun extractWeekNumber(raw: String): Int {
        val match = Regex("\\d+").find(raw)
        return match?.value?.toIntOrNull()?.coerceIn(1, 52) ?: 1
    }
}

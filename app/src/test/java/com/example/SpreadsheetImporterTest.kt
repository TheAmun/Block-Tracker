package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.importer.SpreadsheetImporter
import com.example.data.local.BlockTrackerDatabase
import com.example.data.local.FileStorageHelper
import com.example.data.local.PreferencesStore
import com.example.data.model.MaterialType
import com.example.data.model.SessionType
import com.example.data.repository.BlockTrackerRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class SpreadsheetImporterTest {

    private fun importer(): SpreadsheetImporter =
        SpreadsheetImporter(ApplicationProvider.getApplicationContext())

    @Test
    fun parsesXlsxWithBackslashZipPathsAndSharedStrings() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl\\sharedStrings.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <si><t>Subject</t></si>
                  <si><t>Lecture name</t></si>
                  <si><t>Week</t></si>
                  <si><t>Day</t></si>
                  <si><t>Type</t></si>
                  <si><t>Anatomy</t></si>
                  <si><t>Brachial Plexus</t></si>
                  <si><t>Mon</t></si>
                  <si><t>Lecture</t></si>
                  <si><t>Upper Limb Dissection</t></si>
                  <si><t>Wed</t></si>
                  <si><t>Lab</t></si>
                </sst>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl\\worksheets\\sheet1.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="s"><v>0</v></c>
                      <c r="B1" t="s"><v>1</v></c>
                      <c r="C1" t="s"><v>2</v></c>
                      <c r="D1" t="s"><v>3</v></c>
                      <c r="E1" t="s"><v>4</v></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="s"><v>5</v></c>
                      <c r="B2" t="s"><v>6</v></c>
                      <c r="C2"><v>2</v></c>
                      <c r="D2" t="s"><v>7</v></c>
                      <c r="E2" t="s"><v>8</v></c>
                    </row>
                    <row r="3">
                      <c r="A3" t="s"><v>5</v></c>
                      <c r="B3" t="s"><v>9</v></c>
                      <c r="C3"><v>2</v></c>
                      <c r="D3" t="s"><v>10</v></c>
                      <c r="E3" t="s"><v>11</v></c>
                    </row>
                  </sheetData>
                </worksheet>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
        }

        val parsed = importer().parseBytes(baos.toByteArray(), "schedule.xlsx")
        assertEquals(2, parsed.rows.size)
        assertEquals("Anatomy", parsed.rows[0].subject)
        assertEquals("Brachial Plexus", parsed.rows[0].lectureName)
        assertEquals(2, parsed.rows[0].week)
        assertEquals("Mon", parsed.rows[0].day)
        assertEquals(SessionType.LECTURE, parsed.rows[0].type)
        assertEquals(SessionType.LAB, parsed.rows[1].type)
    }

    @Test
    fun parsesXlsxWithSummaryTableAndEmbeddedHyperlinks() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/worksheets/_rels/sheet1.xml.rels"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/skull1/view" TargetMode="External"/>
                </Relationships>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                           xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheetData>
                    <row r="2"><c r="B2" t="inlineStr"><is><t>Block 2 Guide</t></is></c></row>
                    <row r="4">
                      <c r="B4" t="inlineStr"><is><t>Subject</t></is></c>
                      <c r="C4" t="inlineStr"><is><t>Total Lectures</t></is></c>
                    </row>
                    <row r="5">
                      <c r="B5" t="inlineStr"><is><t>Anatomy</t></is></c>
                      <c r="C5"><v>1</v></c>
                    </row>
                    <row r="10">
                      <c r="B10" t="inlineStr"><is><t>Week</t></is></c>
                      <c r="C10" t="inlineStr"><is><t>Day</t></is></c>
                      <c r="D10" t="inlineStr"><is><t>Subject</t></is></c>
                      <c r="E10" t="inlineStr"><is><t>Lecture Name</t></is></c>
                      <c r="F10" t="inlineStr"><is><t>Material</t></is></c>
                    </row>
                    <row r="11">
                      <c r="B11" t="inlineStr"><is><t>Week 1</t></is></c>
                      <c r="C11" t="inlineStr"><is><t>Sunday</t></is></c>
                      <c r="D11" t="inlineStr"><is><t>Anatomy</t></is></c>
                      <c r="E11" t="inlineStr"><is><t>Skull 1</t></is></c>
                      <c r="F11" t="inlineStr"><is><t>skull 1.pptx</t></is></c>
                    </row>
                  </sheetData>
                  <hyperlinks>
                    <hyperlink ref="F11" r:id="rId1"/>
                  </hyperlinks>
                </worksheet>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
        }

        val parsed = importer().parseBytes(baos.toByteArray(), "Block_2_Guide.xlsx")
        assertEquals(1, parsed.rows.size)
        val row = parsed.rows[0]
        assertEquals("Anatomy", row.subject)
        assertEquals("Skull 1", row.lectureName)
        assertEquals(1, row.week)
        assertEquals("Sunday", row.day)
        assertEquals(1, row.materials.size)
        assertEquals(MaterialType.LINK, row.materials[0].type)
        assertEquals("skull 1.pptx", row.materials[0].title)
        assertEquals("https://drive.google.com/file/d/skull1/view", row.materials[0].content)
    }

    @Test
    fun parsesExactBlock2GuideLayoutAndImportsIdempotently() = runTest {
        val sampleFile = listOf(
            File("public/assets/aistudio/Block_2_Guide_42ee2334"),
            File("../public/assets/aistudio/Block_2_Guide_42ee2334")
        ).firstOrNull { it.exists() }
        assertTrue("Expected Block_2_Guide sample fixture to exist", sampleFile != null)

        val bytes = sampleFile!!.readBytes()
        val parsed = importer().parseBytes(bytes, "Block_2_Guide.csv")

        assertEquals(70, parsed.rows.size)
        assertEquals(0, parsed.skippedInvalidRows)

        val countsBySubject = parsed.rows.groupingBy { it.subject }.eachCount()
        assertEquals(12, countsBySubject.size)
        assertEquals(11, countsBySubject["Anatomy"])
        assertEquals(7, countsBySubject["Histology"])
        assertEquals(5, countsBySubject["Pathology"])
        assertEquals(6, countsBySubject["Pharmacology"])
        assertEquals(8, countsBySubject["Biochemistry"])
        assertEquals(8, countsBySubject["Microbiology"])
        assertEquals(2, countsBySubject["Family Medicine"])
        assertEquals(4, countsBySubject["Community Medicine"])
        assertEquals(8, countsBySubject["Physiology"])
        assertEquals(6, countsBySubject["Parasitology"])
        assertEquals(4, countsBySubject["Research"])
        assertEquals(1, countsBySubject["English"])

        // Verify Skull 1 material
        val skull1 = parsed.rows.first { it.lectureName == "Skull 1" }
        assertEquals(1, skull1.week)
        assertEquals("Sunday", skull1.day)
        assertEquals(SessionType.LECTURE, skull1.type)
        assertEquals(1, skull1.materials.size)
        assertEquals("skull 1.pptx", skull1.materials[0].title)
        assertEquals(MaterialType.TEXT, skull1.materials[0].type)

        // Verify TBD material is skipped
        val english = parsed.rows.first { it.subject == "English" }
        assertTrue(english.materials.isEmpty())

        // Verify '+' splits separate pieces of material ("Material from Book + (1) Reversible cell injury...")
        val revCellInjury = parsed.rows.first { it.lectureName == "Reversible Cell Injury" }
        assertEquals(2, revCellInjury.materials.size)
        assertEquals("Material from Book", revCellInjury.materials[0].title)
        assertEquals("(1) Reversible cell injury Dr Marwa Khashaba.pdf", revCellInjury.materials[1].title)

        // Verify comma keeps text part of the first material ("Pharmacodynamics.pdf , old")
        val pd = parsed.rows.first { it.lectureName == "PharmacoDynamics" }
        assertEquals(1, pd.materials.size)
        assertEquals("Pharmacodynamics.pdf, old", pd.materials[0].title)

        // Verify single URL + comma in CSV stays one material (comma = part of first material)
        val pk = parsed.rows.first { it.lectureName == "PharmacoKinetcs" }
        assertEquals(1, pk.materials.size)
        assertEquals(MaterialType.LINK, pk.materials[0].type)
        assertEquals("https://youtu.be/RoKp-3ywHo0?si=ukPoh1j-AVGoPXdz", pk.materials[0].content)
        assertEquals("YouTube Video, Pharmacokinetics.pptx", pk.materials[0].title)

        // Verify Lab/PreLab parses as LAB
        val prelab = parsed.rows.first { it.lectureName == "Anatomy Prelab" }
        assertEquals(SessionType.LAB, prelab.type)

        // Verify full Room repository import + idempotent re-import
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, BlockTrackerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = BlockTrackerRepository(
                dao = db.blockTrackerDao(),
                prefs = PreferencesStore(context),
                fileStorage = FileStorageHelper(context),
                importer = SpreadsheetImporter(context)
            )
            val first = repo.importParsedSpreadsheet(parsed, "Block_2_Guide.csv")
            assertEquals(70, first.importedLectures)
            assertEquals(12, first.createdSubjects)
            assertEquals(0, first.skippedDuplicates)
            assertTrue("Expected materials to be attached", first.importedMaterials >= 50)

            // Re-importing same file must create ZERO duplicates
            val second = repo.importParsedSpreadsheet(parsed, "Block_2_Guide.csv")
            assertEquals(0, second.importedLectures)
            assertEquals(0, second.createdSubjects)
            assertEquals(0, second.importedMaterials)
            assertEquals(70, second.skippedDuplicates)

            // Updating a previously TBD row with a new URL attaches only the new link
            val updatedCsv = String(bytes, StandardCharsets.UTF_8)
                .replace(",Week 1,Sunday,English,English,TBD,Lecture", ",Week 1,Sunday,English,English,https://drive.google.com/english-notes,Lecture")
            val parsedUpdated = importer().parseBytes(updatedCsv.toByteArray(StandardCharsets.UTF_8), "Block_2_Guide.csv")
            val third = repo.importParsedSpreadsheet(parsedUpdated, "Block_2_Guide.csv")
            assertEquals(0, third.importedLectures)
            assertEquals(1, third.importedMaterials)
            assertEquals(70, third.skippedDuplicates)
        } finally {
            db.close()
        }
    }

    @Test
    fun parsesUtf16LeCsvCleanly() {
        val csvText = "Subject,Lecture name,Week,Day,Type\nPhysiology,Cardiac Cycle,1,Tue,Lecture\n"
        val out = ByteArrayOutputStream()
        out.write(0xFF)
        out.write(0xFE)
        out.write(csvText.toByteArray(StandardCharsets.UTF_16LE))

        val parsed = importer().parseBytes(out.toByteArray(), "block.csv")
        assertEquals(1, parsed.rows.size)
        assertEquals("Physiology", parsed.rows[0].subject)
        assertEquals("Cardiac Cycle", parsed.rows[0].lectureName)
    }

    @Test
    fun parsesOdsWithMultipleHyperlinksCommaRuleAndPlusSeparator() {
        val contentXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <office:document-content
                xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0"
                xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0"
                xmlns:xlink="http://www.w3.org/1999/xlink">
              <office:body>
                <office:spreadsheet>
                  <table:table table:name="Block 2">
                    <table:table-row>
                      <table:table-cell><text:p>Week</text:p></table:table-cell>
                      <table:table-cell><text:p>Day</text:p></table:table-cell>
                      <table:table-cell><text:p>Subject</text:p></table:table-cell>
                      <table:table-cell><text:p>Lecture Name</text:p></table:table-cell>
                      <table:table-cell><text:p>Link</text:p></table:table-cell>
                      <table:table-cell><text:p>Type</text:p></table:table-cell>
                    </table:table-row>
                    <!-- 1. Two hyperlinks separated by comma -> 2 distinct LINK items -->
                    <table:table-row>
                      <table:table-cell><text:p>Week 4</text:p></table:table-cell>
                      <table:table-cell><text:p>Wednesday</text:p></table:table-cell>
                      <table:table-cell><text:p>Anatomy</text:p></table:table-cell>
                      <table:table-cell><text:p>Lab</text:p></table:table-cell>
                      <table:table-cell>
                        <text:p><text:a xlink:href="https://drive.google.com/file/d/part1/view">Anatomy Lab part 1.mp4</text:a> , <text:a xlink:href="https://drive.google.com/file/d/part2/view">Anatomy Lab Part 2.mp4</text:a></text:p>
                      </table:table-cell>
                      <table:table-cell><text:p>Lab/PreLab</text:p></table:table-cell>
                    </table:table-row>
                    <!-- 2. Two hyperlinks separated by space -> 2 distinct LINK items -->
                    <table:table-row>
                      <table:table-cell><text:p>Week 2</text:p></table:table-cell>
                      <table:table-cell><text:p>Sunday</text:p></table:table-cell>
                      <table:table-cell><text:p>Parasitology</text:p></table:table-cell>
                      <table:table-cell><text:p>Trematodes</text:p></table:table-cell>
                      <table:table-cell>
                        <text:p><text:a xlink:href="https://drive.google.com/file/d/trem1/view">trematod 1.pdf</text:a> <text:a xlink:href="https://www.google.com/url?q=https%3A%2F%2Fyoutu.be%2FtremVid&amp;sa=D">Classification.mp4</text:a></text:p>
                      </table:table-cell>
                      <table:table-cell><text:p>Lecture</text:p></table:table-cell>
                    </table:table-row>
                    <!-- 3. One hyperlink + comma suffix ", old" -> 1 LINK item with ", old" in title -->
                    <table:table-row>
                      <table:table-cell><text:p>Week 3</text:p></table:table-cell>
                      <table:table-cell><text:p>Saturday</text:p></table:table-cell>
                      <table:table-cell><text:p>Pharmacology</text:p></table:table-cell>
                      <table:table-cell><text:p>PharmacoDynamics</text:p></table:table-cell>
                      <table:table-cell>
                        <text:p><text:a xlink:href="https://drive.google.com/file/d/pd/view">Pharmacodynamics.pdf</text:a> , old</text:p>
                      </table:table-cell>
                      <table:table-cell><text:p>Lab/PreLab</text:p></table:table-cell>
                    </table:table-row>
                    <!-- 4. Plain text + "+" + hyperlink -> 2 separate items (TEXT + LINK) -->
                    <table:table-row>
                      <table:table-cell><text:p>Week 2</text:p></table:table-cell>
                      <table:table-cell><text:p>Saturday</text:p></table:table-cell>
                      <table:table-cell><text:p>Pathology</text:p></table:table-cell>
                      <table:table-cell><text:p>Reversible Cell Injury</text:p></table:table-cell>
                      <table:table-cell>
                        <text:p>Material from Book + <text:a xlink:href="https://drive.google.com/file/d/rci/view">(1) Reversible cell injury.pdf</text:a></text:p>
                      </table:table-cell>
                      <table:table-cell><text:p>Lecture</text:p></table:table-cell>
                    </table:table-row>
                    <!-- 5. Medical "+" notation ("Gram+ Cocci.pdf") is NOT split -->
                    <table:table-row>
                      <table:table-cell><text:p>Week 2</text:p></table:table-cell>
                      <table:table-cell><text:p>Monday</text:p></table:table-cell>
                      <table:table-cell><text:p>Microbiology</text:p></table:table-cell>
                      <table:table-cell><text:p>Cocci</text:p></table:table-cell>
                      <table:table-cell>
                        <text:p>Gram+ Cocci.pdf</text:p>
                      </table:table-cell>
                      <table:table-cell><text:p>Lecture</text:p></table:table-cell>
                    </table:table-row>
                  </table:table>
                </office:spreadsheet>
              </office:body>
            </office:document-content>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("content.xml"))
            zos.write(contentXml.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val parsed = importer().parseBytes(baos.toByteArray(), "Block_2_Guide.ods")
        assertEquals(5, parsed.rows.size)

        // 1. Two hyperlinks separated by comma -> 2 separate LINKs with clean individual titles
        val lab = parsed.rows[0]
        assertEquals(2, lab.materials.size)
        assertEquals(MaterialType.LINK, lab.materials[0].type)
        assertEquals("Anatomy Lab part 1.mp4", lab.materials[0].title)
        assertEquals("https://drive.google.com/file/d/part1/view", lab.materials[0].content)
        assertEquals(MaterialType.LINK, lab.materials[1].type)
        assertEquals("Anatomy Lab Part 2.mp4", lab.materials[1].title)
        assertEquals("https://drive.google.com/file/d/part2/view", lab.materials[1].content)

        // 2. Two hyperlinks separated by space + unwrapped Google redirect URL
        val trematodes = parsed.rows[1]
        assertEquals(2, trematodes.materials.size)
        assertEquals("trematod 1.pdf", trematodes.materials[0].title)
        assertEquals("https://drive.google.com/file/d/trem1/view", trematodes.materials[0].content)
        assertEquals("Classification.mp4", trematodes.materials[1].title)
        assertEquals("https://youtu.be/tremVid", trematodes.materials[1].content)

        // 3. One hyperlink + ", old" stays 1 LINK material
        val pd = parsed.rows[2]
        assertEquals(1, pd.materials.size)
        assertEquals(MaterialType.LINK, pd.materials[0].type)
        assertEquals("Pharmacodynamics.pdf, old", pd.materials[0].title)
        assertEquals("https://drive.google.com/file/d/pd/view", pd.materials[0].content)

        // 4. Text + "+" + hyperlink -> 2 separate materials (TEXT + LINK)
        val rci = parsed.rows[3]
        assertEquals(2, rci.materials.size)
        assertEquals(MaterialType.TEXT, rci.materials[0].type)
        assertEquals("Material from Book", rci.materials[0].title)
        assertEquals(MaterialType.LINK, rci.materials[1].type)
        assertEquals("(1) Reversible cell injury.pdf", rci.materials[1].title)
        assertEquals("https://drive.google.com/file/d/rci/view", rci.materials[1].content)

        // 5. Medical "Gram+ Cocci.pdf" stays 1 material
        val cocci = parsed.rows[4]
        assertEquals(1, cocci.materials.size)
        assertEquals("Gram+ Cocci.pdf", cocci.materials[0].title)
    }

    @Test
    fun parsesXlsxWithCellHyperlinkAndInlineUrlAsTwoSeparateLinks() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("xl/worksheets/_rels/sheet1.xml.rels"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/pk_slides/view" TargetMode="External"/>
                </Relationships>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                           xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                  <sheetData>
                    <row r="1">
                      <c r="A1" t="inlineStr"><is><t>Subject</t></is></c>
                      <c r="B1" t="inlineStr"><is><t>Lecture Name</t></is></c>
                      <c r="C1" t="inlineStr"><is><t>Week</t></is></c>
                      <c r="D1" t="inlineStr"><is><t>Link</t></is></c>
                    </row>
                    <row r="2">
                      <c r="A2" t="inlineStr"><is><t>Pharmacology</t></is></c>
                      <c r="B2" t="inlineStr"><is><t>Pharmacokinetics</t></is></c>
                      <c r="C2"><v>2</v></c>
                      <c r="D2" t="inlineStr"><is><t>https://youtu.be/RoKp-3ywHo0 , Pharmacokinetics.pptx</t></is></c>
                    </row>
                  </sheetData>
                  <hyperlinks>
                    <hyperlink ref="D2" r:id="rId1"/>
                  </hyperlinks>
                </worksheet>
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
            )
            zos.closeEntry()
        }

        val parsed = importer().parseBytes(baos.toByteArray(), "pk.xlsx")
        assertEquals(1, parsed.rows.size)
        val mats = parsed.rows[0].materials
        assertEquals(2, mats.size)
        assertEquals(MaterialType.LINK, mats[0].type)
        assertEquals("YouTube Video", mats[0].title)
        assertEquals("https://youtu.be/RoKp-3ywHo0", mats[0].content)
        assertEquals(MaterialType.LINK, mats[1].type)
        assertEquals("Pharmacokinetics.pptx", mats[1].title)
        assertEquals("https://drive.google.com/file/d/pk_slides/view", mats[1].content)
    }

    @Test
    fun parsesGoogleSheetsHtmlZipWithMultipleHyperlinksRowspanAndCommaRules() {
        val sheetHtml = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta http-equiv="Content-Type" content="text/html; charset=utf-8">
              <link type="text/css" rel="stylesheet" href="resources/sheet.css">
              <style>.waffle { border-collapse: collapse; }</style>
            </head>
            <body>
              <div class="ritz grid-container" dir="ltr">
                <table class="waffle" cellspacing="0" cellpadding="0">
                  <thead>
                    <tr>
                      <th class="row-header freezebar-origin-ltr"></th>
                      <th id="0C0" class="column-headers-background">A</th>
                      <th id="0C1" class="column-headers-background">B</th>
                      <th id="0C2" class="column-headers-background">C</th>
                      <th id="0C3" class="column-headers-background">D</th>
                      <th id="0C4" class="column-headers-background">E</th>
                      <th id="0C5" class="column-headers-background">F</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr style="height: 20px">
                      <th id="0R0" class="row-headers-background"><div class="row-header-wrapper">1</div></th>
                      <td class="s0">Week</td>
                      <td class="s0">Day</td>
                      <td class="s0">Subject</td>
                      <td class="s0">Lecture Name</td>
                      <td class="s0">Link</td>
                      <td class="s0">Type</td>
                    </tr>
                    <tr style="height: 3px">
                      <th class="freezebar-cell"></th>
                      <td class="freezebar-cell"></td>
                      <td class="freezebar-cell"></td>
                      <td class="freezebar-cell"></td>
                      <td class="freezebar-cell"></td>
                      <td class="freezebar-cell"></td>
                      <td class="freezebar-cell"></td>
                    </tr>
                    <tr style="height: 20px">
                      <th id="0R1" class="row-headers-background"><div class="row-header-wrapper">2</div></th>
                      <td class="s1" rowspan="2">Week 4</td>
                      <td class="s1">Wednesday</td>
                      <td class="s1">Anatomy</td>
                      <td class="s1">Lab</td>
                      <td class="s2"><a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fdrive.google.com%2Ffile%2Fd%2Fpart1%2Fview&amp;sa=D&amp;source=editors">Anatomy Lab part 1.mp4</a> ,<a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fdrive.google.com%2Ffile%2Fd%2Fpart2%2Fview&amp;sa=D&amp;source=editors">Anatomy Lab Part 2.mp4</a></td>
                      <td class="s1">Lab/PreLab</td>
                    </tr>
                    <tr style="height: 20px">
                      <th id="0R2" class="row-headers-background"><div class="row-header-wrapper">3</div></th>
                      <td class="s1">Saturday</td>
                      <td class="s1">Pharmacology</td>
                      <td class="s1">PharmacoDynamics</td>
                      <td class="s2"><a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fdrive.google.com%2Ffile%2Fd%2Fpd1%2Fview&amp;sa=D">Pharmacodynamics.pdf</a> , old</td>
                      <td class="s1">Lecture</td>
                    </tr>
                    <tr style="height: 20px">
                      <th id="0R3" class="row-headers-background"><div class="row-header-wrapper">4</div></th>
                      <td class="s1">Week 2</td>
                      <td class="s1">Saturday</td>
                      <td class="s1">Pathology</td>
                      <td class="s1">Reversible Cell Injury</td>
                      <td class="s2">Material from Book + <a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fdrive.google.com%2Ffile%2Fd%2Frci%2Fview&amp;sa=D"><span style="text-decoration:underline">(1) Reversible cell injury.pdf</span></a></td>
                      <td class="s1">Lecture</td>
                    </tr>
                    <tr style="height: 20px">
                      <th id="0R4" class="row-headers-background"><div class="row-header-wrapper">5</div></th>
                      <td class="s1">Week 2</td>
                      <td class="s1">Sunday</td>
                      <td class="s1">Parasitology</td>
                      <td class="s1">Trematodes &amp; Helminths</td>
                      <td class="s2"><a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fdrive.google.com%2Ffile%2Fd%2Ft1%2Fview&amp;sa=D">trematod 1.pdf</a> <a target="_blank" href="https://www.google.com/url?q=https%3A%2F%2Fyoutu.be%2Fvid123&amp;sa=D">Classification.mp4</a></td>
                      <td class="s1">Lecture</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </body>
            </html>
        """.trimIndent()

        // Test 1: Zipped HTML (Google Sheets export?format=zip) with extra non-schedule tab + CSS
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("resources/sheet.css"))
            zos.write(".waffle{}".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("Overview.html"))
            zos.write("<html><body><table><tr><td>Welcome</td><td>Notes</td></tr></table></body></html>".toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("Block_2_Guide.html"))
            zos.write(sheetHtml.toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val parsedZip = importer().parseBytes(baos.toByteArray(), "Google_Sheet.zip")
        assertEquals(4, parsedZip.rows.size)

        // Row 1: Two hyperlinks separated by comma -> 2 distinct LINK items
        val lab = parsedZip.rows[0]
        assertEquals(4, lab.week)
        assertEquals("Anatomy", lab.subject)
        assertEquals(2, lab.materials.size)
        assertEquals(MaterialType.LINK, lab.materials[0].type)
        assertEquals("Anatomy Lab part 1.mp4", lab.materials[0].title)
        assertEquals("https://drive.google.com/file/d/part1/view", lab.materials[0].content)
        assertEquals(MaterialType.LINK, lab.materials[1].type)
        assertEquals("Anatomy Lab Part 2.mp4", lab.materials[1].title)
        assertEquals("https://drive.google.com/file/d/part2/view", lab.materials[1].content)

        // Row 2: Inherits Week 4 from rowspan, keeps ", old" attached to the 1 hyperlink
        val pd = parsedZip.rows[1]
        assertEquals(4, pd.week)
        assertEquals("Pharmacology", pd.subject)
        assertEquals(1, pd.materials.size)
        assertEquals(MaterialType.LINK, pd.materials[0].type)
        assertEquals("Pharmacodynamics.pdf, old", pd.materials[0].title)
        assertEquals("https://drive.google.com/file/d/pd1/view", pd.materials[0].content)

        // Row 3: Text + "+" + hyperlink -> 2 separate items (TEXT + LINK)
        val rci = parsedZip.rows[2]
        assertEquals(2, rci.materials.size)
        assertEquals(MaterialType.TEXT, rci.materials[0].type)
        assertEquals("Material from Book", rci.materials[0].title)
        assertEquals(MaterialType.LINK, rci.materials[1].type)
        assertEquals("(1) Reversible cell injury.pdf", rci.materials[1].title)
        assertEquals("https://drive.google.com/file/d/rci/view", rci.materials[1].content)

        // Row 4: Entity decoded lecture name & two space-separated hyperlinks
        val trem = parsedZip.rows[3]
        assertEquals("Trematodes & Helminths", trem.lectureName)
        assertEquals(2, trem.materials.size)
        assertEquals("trematod 1.pdf", trem.materials[0].title)
        assertEquals("https://drive.google.com/file/d/t1/view", trem.materials[0].content)
        assertEquals("Classification.mp4", trem.materials[1].title)
        assertEquals("https://youtu.be/vid123", trem.materials[1].content)

        // Test 2: Direct HTML (Google Sheets htmlview/sheet or pubhtml)
        val parsedDirectHtml = importer().parseBytes(sheetHtml.toByteArray(StandardCharsets.UTF_8), "Google_Sheet.html")
        assertEquals(4, parsedDirectHtml.rows.size)
        assertEquals(2, parsedDirectHtml.rows[0].materials.size)
        assertEquals("https://drive.google.com/file/d/part2/view", parsedDirectHtml.rows[0].materials[1].content)
    }

    @Test
    fun mergesHtmlMultiLinksWithXlsxPdfSmartChipLinks() {
        // Simulate Google Sheets HTML export where regular 2-link cells have <a> tags,
        // while Google Drive PDF Smart Chips degraded to plain text (no <a> tag).
        val html = """
            <!DOCTYPE html><html><body>
            <table class="waffle"><tbody>
              <tr><td>Week</td><td>Day</td><td>Subject</td><td>Lecture Name</td><td>Link</td><td>Type</td></tr>
              <tr>
                <td>Week 2</td><td>Saturday</td><td>Physiology</td><td>Homeostasis</td>
                <td><span>Homeostasis.pdf</span></td><td>Lecture</td>
              </tr>
              <tr>
                <td>Week 3</td><td>Saturday</td><td>Pharmacology</td><td>PharmacoDynamics</td>
                <td><span>Pharmacodynamics.pdf</span> , old</td><td>Lab/PreLab</td>
              </tr>
              <tr>
                <td>Week 2</td><td>Saturday</td><td>Pathology</td><td>Reversible Cell Injury</td>
                <td>Material from Book + <span>(1) Reversible cell injury.pdf</span></td><td>Lecture</td>
              </tr>
              <tr>
                <td>Week 4</td><td>Wednesday</td><td>Anatomy</td><td>Lab</td>
                <td><a href="https://drive.google.com/file/d/part1/view">Anatomy Lab part 1.mp4</a> , <a href="https://drive.google.com/file/d/part2/view">Anatomy Lab Part 2.mp4</a></td>
                <td>Lab/PreLab</td>
              </tr>
            </tbody></table>
            </body></html>
        """.trimIndent()

        // Simulate Google Sheets XLSX export where Smart Chips become real <hyperlink> entries,
        // while the 2-link cell only keeps the first hyperlink.
        val xlsxBytes = ByteArrayOutputStream().also { baos ->
            ZipOutputStream(baos).use { zos ->
                zos.putNextEntry(ZipEntry("xl/worksheets/_rels/sheet1.xml.rels"))
                zos.write(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/homeostasis_pdf/view" TargetMode="External"/>
                      <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/pd_pdf/view" TargetMode="External"/>
                      <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/rci_pdf/view" TargetMode="External"/>
                      <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink" Target="https://drive.google.com/file/d/part1/view" TargetMode="External"/>
                    </Relationships>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zos.write(
                    """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                               xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheetData>
                        <row r="1">
                          <c r="A1" t="inlineStr"><is><t>Week</t></is></c>
                          <c r="B1" t="inlineStr"><is><t>Day</t></is></c>
                          <c r="C1" t="inlineStr"><is><t>Subject</t></is></c>
                          <c r="D1" t="inlineStr"><is><t>Lecture Name</t></is></c>
                          <c r="E1" t="inlineStr"><is><t>Link</t></is></c>
                          <c r="F1" t="inlineStr"><is><t>Type</t></is></c>
                        </row>
                        <row r="2">
                          <c r="A2" t="inlineStr"><is><t>Week 2</t></is></c>
                          <c r="B2" t="inlineStr"><is><t>Saturday</t></is></c>
                          <c r="C2" t="inlineStr"><is><t>Physiology</t></is></c>
                          <c r="D2" t="inlineStr"><is><t>Homeostasis</t></is></c>
                          <c r="E2" t="inlineStr"><is><t>Homeostasis.pdf</t></is></c>
                          <c r="F2" t="inlineStr"><is><t>Lecture</t></is></c>
                        </row>
                        <row r="3">
                          <c r="A3" t="inlineStr"><is><t>Week 3</t></is></c>
                          <c r="B3" t="inlineStr"><is><t>Saturday</t></is></c>
                          <c r="C3" t="inlineStr"><is><t>Pharmacology</t></is></c>
                          <c r="D3" t="inlineStr"><is><t>PharmacoDynamics</t></is></c>
                          <c r="E3" t="inlineStr"><is><t>Pharmacodynamics.pdf , old</t></is></c>
                          <c r="F3" t="inlineStr"><is><t>Lab/PreLab</t></is></c>
                        </row>
                        <row r="4">
                          <c r="A4" t="inlineStr"><is><t>Week 2</t></is></c>
                          <c r="B4" t="inlineStr"><is><t>Saturday</t></is></c>
                          <c r="C4" t="inlineStr"><is><t>Pathology</t></is></c>
                          <c r="D4" t="inlineStr"><is><t>Reversible Cell Injury</t></is></c>
                          <c r="E4" t="inlineStr"><is><t>Material from Book + (1) Reversible cell injury.pdf</t></is></c>
                          <c r="F4" t="inlineStr"><is><t>Lecture</t></is></c>
                        </row>
                        <row r="5">
                          <c r="A5" t="inlineStr"><is><t>Week 4</t></is></c>
                          <c r="B5" t="inlineStr"><is><t>Wednesday</t></is></c>
                          <c r="C5" t="inlineStr"><is><t>Anatomy</t></is></c>
                          <c r="D5" t="inlineStr"><is><t>Lab</t></is></c>
                          <c r="E5" t="inlineStr"><is><t>Anatomy Lab part 1.mp4 , Anatomy Lab Part 2.mp4</t></is></c>
                          <c r="F5" t="inlineStr"><is><t>Lab/PreLab</t></is></c>
                        </row>
                      </sheetData>
                      <hyperlinks>
                        <hyperlink ref="E2" r:id="rId1"/>
                        <hyperlink ref="E3" r:id="rId2"/>
                        <hyperlink ref="E4" r:id="rId3"/>
                        <hyperlink ref="E5" r:id="rId4"/>
                      </hyperlinks>
                    </worksheet>
                    """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                )
                zos.closeEntry()
            }
        }.toByteArray()

        val imp = importer()
        val htmlParsed = imp.parseBytes(html.toByteArray(StandardCharsets.UTF_8), "Google_Sheet.html")
        val xlsxParsed = imp.parseBytes(xlsxBytes, "Google_Sheet.xlsx")
        val merged = imp.mergeParsedSpreadsheets(htmlParsed, xlsxParsed)

        // 1. PDF Smart Chip upgraded from TEXT -> LINK
        val homeostasis = merged.rows[0]
        assertEquals(1, homeostasis.materials.size)
        assertEquals(MaterialType.LINK, homeostasis.materials[0].type)
        assertEquals("Homeostasis.pdf", homeostasis.materials[0].title)
        assertEquals("https://drive.google.com/file/d/homeostasis_pdf/view", homeostasis.materials[0].content)

        // 2. PDF Smart Chip + ", old" upgraded to 1 LINK keeping ", old"
        val pd = merged.rows[1]
        assertEquals(1, pd.materials.size)
        assertEquals(MaterialType.LINK, pd.materials[0].type)
        assertEquals("Pharmacodynamics.pdf, old", pd.materials[0].title)
        assertEquals("https://drive.google.com/file/d/pd_pdf/view", pd.materials[0].content)

        // 3. "Material from Book + (1) Reversible cell injury.pdf" -> TEXT + LINK!
        val rci = merged.rows[2]
        assertEquals(2, rci.materials.size)
        assertEquals(MaterialType.TEXT, rci.materials[0].type)
        assertEquals("Material from Book", rci.materials[0].title)
        assertEquals(MaterialType.LINK, rci.materials[1].type)
        assertEquals("(1) Reversible cell injury.pdf", rci.materials[1].title)
        assertEquals("https://drive.google.com/file/d/rci_pdf/view", rci.materials[1].content)

        // 4. Multi-link cell keeps BOTH clickable links from HTML (no duplicate added from XLSX!)
        val lab = merged.rows[3]
        assertEquals(2, lab.materials.size)
        assertEquals(MaterialType.LINK, lab.materials[0].type)
        assertEquals("Anatomy Lab part 1.mp4", lab.materials[0].title)
        assertEquals("https://drive.google.com/file/d/part1/view", lab.materials[0].content)
        assertEquals(MaterialType.LINK, lab.materials[1].type)
        assertEquals("Anatomy Lab Part 2.mp4", lab.materials[1].title)
        assertEquals("https://drive.google.com/file/d/part2/view", lab.materials[1].content)
    }

    @Test
    fun rejectsBinaryGarbageInsteadOfImportingGibberish() {
        val randomBinary = byteArrayOf(
            0x01, 0x00, 0x7F, 0x1B, 0x05, 0x2C, 0x41, 0x00,
            0x0A, 0xFF.toByte(), 0xFE.toByte(), 0x03, 0x04, 0x02, 0x00
        )
        var threw = false
        try {
            importer().parseBytes(randomBinary, "weird.bin")
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected binary data to be rejected", threw)
    }

    @Test
    fun parsesLegacyBiff8XlsFileCleanly() {
        // Construct a minimal valid OLE2 container holding a BIFF8 Workbook stream
        val workbook = buildMinimalBiff8Workbook()
        val ole2 = buildMinimalOle2Container("Workbook", workbook)

        val parsed = importer().parseBytes(ole2, "legacy_schedule.xls")
        assertEquals(1, parsed.rows.size)
        assertEquals("Pathology", parsed.rows[0].subject)
        assertEquals("Acute Inflammation", parsed.rows[0].lectureName)
        assertEquals(3, parsed.rows[0].week)
        assertEquals("Thu", parsed.rows[0].day)
        assertEquals(SessionType.LECTURE, parsed.rows[0].type)
    }

    private fun buildMinimalBiff8Workbook(): ByteArray {
        val out = ByteArrayOutputStream()
        fun writeRec(id: Int, data: ByteArray) {
            val h = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            h.putShort(id.toShort())
            h.putShort(data.size.toShort())
            out.write(h.array())
            out.write(data)
        }
        fun bof(type: Int): ByteArray = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0600)
            putShort(type.toShort())
        }.array()

        val strings = listOf(
            "Subject", "Lecture name", "Week", "Day", "Type",
            "Pathology", "Acute Inflammation", "Thu", "Lecture"
        )
        val sst = ByteArrayOutputStream()
        sst.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(strings.size)
            putInt(strings.size)
        }.array())
        for (s in strings) {
            val b = s.toByteArray(StandardCharsets.ISO_8859_1)
            sst.write(ByteBuffer.allocate(3).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(b.size.toShort())
                put(0.toByte()) // compressed Latin-1
            }.array())
            sst.write(b)
        }

        fun labelSst(row: Int, col: Int, idx: Int): ByteArray =
            ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(row.toShort())
                putShort(col.toShort())
                putShort(0)
                putInt(idx)
            }.array()

        fun numberCell(row: Int, col: Int, value: Double): ByteArray =
            ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN).apply {
                putShort(row.toShort())
                putShort(col.toShort())
                putShort(0)
                putDouble(value)
            }.array()

        // Workbook globals
        writeRec(0x0809, bof(0x0005))
        writeRec(0x00FC, sst.toByteArray())
        writeRec(0x000A, ByteArray(0))

        // Worksheet 1
        writeRec(0x0809, bof(0x0010))
        for (c in 0..4) writeRec(0x00FD, labelSst(0, c, c))
        writeRec(0x00FD, labelSst(1, 0, 5))
        writeRec(0x00FD, labelSst(1, 1, 6))
        writeRec(0x0203, numberCell(1, 2, 3.0))
        writeRec(0x00FD, labelSst(1, 3, 7))
        writeRec(0x00FD, labelSst(1, 4, 8))
        writeRec(0x000A, ByteArray(0))

        return out.toByteArray()
    }

    private fun buildMinimalOle2Container(streamName: String, streamData: ByteArray): ByteArray {
        val sectorSize = 512
        val dataSectors = ((streamData.size + sectorSize - 1) / sectorSize).coerceAtLeast(1)
        // Sector 0 = FAT, Sector 1 = Directory, Sectors 2..(2+dataSectors-1) = Stream
        val totalSectors = 2 + dataSectors
        val file = ByteArray((1 + totalSectors) * sectorSize)
        val buf = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN)

        // Header magic
        val magic = byteArrayOf(
            0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
            0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()
        )
        System.arraycopy(magic, 0, file, 0, 8)
        buf.putShort(24, 0x003E)
        buf.putShort(26, 0x0003)
        buf.putShort(28, 0xFFFE.toShort())
        buf.putShort(30, 9) // 512 bytes
        buf.putShort(32, 6) // 64 bytes mini
        buf.putInt(44, 1) // 1 FAT sector
        buf.putInt(48, 1) // Dir starts at sector 1
        buf.putInt(56, 0) // use regular FAT sectors for all streams
        buf.putInt(60, -2) // no miniFAT
        buf.putInt(68, -2) // no extra DIFAT
        for (i in 0 until 109) buf.putInt(76 + i * 4, -1)
        buf.putInt(76, 0) // FAT at sector 0

        // Sector 0: FAT
        val fatBase = sectorSize
        for (i in 0 until 128) buf.putInt(fatBase + i * 4, -1)
        buf.putInt(fatBase + 0 * 4, -3) // FATSECT
        buf.putInt(fatBase + 1 * 4, -2) // ENDOFCHAIN (Dir)
        for (s in 0 until dataSectors) {
            val sid = 2 + s
            buf.putInt(fatBase + sid * 4, if (s == dataSectors - 1) -2 else sid + 1)
        }

        // Sector 1: Directory (Entry 0 = Root, Entry 1 = Workbook)
        val dirBase = 2 * sectorSize
        val rootName = "Root Entry\u0000".toByteArray(StandardCharsets.UTF_16LE)
        System.arraycopy(rootName, 0, file, dirBase, rootName.size)
        buf.putShort(dirBase + 64, rootName.size.toShort())
        file[dirBase + 66] = 5 // Root
        buf.putInt(dirBase + 116, -2)

        val e1 = dirBase + 128
        val sName = "$streamName\u0000".toByteArray(StandardCharsets.UTF_16LE)
        System.arraycopy(sName, 0, file, e1, sName.size)
        buf.putShort(e1 + 64, sName.size.toShort())
        file[e1 + 66] = 2 // Stream
        buf.putInt(e1 + 116, 2) // starts at sector 2
        buf.putInt(e1 + 120, streamData.size)

        // Stream data at sector 2
        System.arraycopy(streamData, 0, file, 3 * sectorSize, streamData.size)
        return file
    }
}

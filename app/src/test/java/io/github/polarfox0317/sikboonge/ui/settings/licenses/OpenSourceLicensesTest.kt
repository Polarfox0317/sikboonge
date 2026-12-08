package io.github.polarfox0317.sikboonge.ui.settings.licenses

import java.io.File
import java.util.zip.ZipFile
import io.github.polarfox0317.sikboonge.ui.state.SettingsPage
import io.github.polarfox0317.sikboonge.ui.state.restoreLicensePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSourceLicensesTest {
    private val root = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
        .first { File(it, "licenses/RuntimeInventory.txt").isFile }

    @Test fun tdlibAndOpenSslDisplayMatchTheirBundledNotices() {
        val tdlib = OpenSourceLicenses.entries.single { it.id == "tdlib" }
        val openssl = OpenSourceLicenses.entries.single { it.id == "openssl" }
        assertEquals("0.1.3 / TDLib 1.8.71", tdlib.version)
        assertEquals("BSL-1.0", tdlib.licenseLabel)
        assertTrue(tdlib.sources.any { "0.1.3" in it.label && "/0.1.3/" in it.url })
        assertTrue(tdlib.sources.any { "1.8.71" in it.label && it.url.endsWith("e7ac61dd69409c31b3c8c7367b33b07eecce701f") })
        assertEquals("3.5.9", openssl.version)
        assertEquals("Apache-2.0", openssl.licenseLabel)
        assertEquals("OpenSSL 3.5.9 원본 라이선스", openssl.documents.single().title)
        assertTrue(openssl.sources.all { "3.5.9" in it.label && "openssl-3.5.9" in it.url })
    }

    @Test fun catalogIdsAndDocumentsAreUnambiguous() {
        val entries = OpenSourceLicenses.entries
        val sourceArchive = "ffmpeg-kit-audio-8.1.9-corresponding-source"
        val rawNotices = ZipFile(File(root, "artifacts/third-party-source/$sourceArchive.zip")).use { zip ->
            zip.entries().asSequence()
                .filter { it.name.startsWith("$sourceArchive/aar-notices/") && it.size > 0L }
                .map { it.name.substringAfterLast('/').removeSuffix(".txt") }
                .toSet()
        }
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        entries.forEach { entry ->
            assertTrue("${entry.id} lacks original documents", entry.documents.isNotEmpty())
            assertEquals(entry.documents.size, entry.documents.map { it.key }.distinct().size)
            assertTrue("${entry.id} lacks copyright", entry.copyrightNotice.isNotBlank())
            entry.documents.forEach { document ->
                assertTrue("${entry.id}: ambiguous document", (document.assetPath != null) xor (document.rawResourceName != null))
                document.assetPath?.let { path ->
                    val asset = File(root, "licenses/$path")
                    assertTrue("Missing $path", asset.isFile && asset.length() > 0)
                }
                document.rawResourceName?.let { name ->
                    assertTrue("Missing AAR original $name", name in rawNotices)
                }
            }
            entry.sources.forEach { source -> assertTrue(source.url.startsWith("https://")) }
        }
    }

    @Test fun selectedRuntimeCoordinatesAreCovered() {
        val expected = File(root, "licenses/RuntimeInventory.txt").readLines()
            .map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
        val actual = OpenSourceLicenses.entries.flatMap { it.components }
            .filter { it.count { character -> character == ':' } == 2 }.toSet()
        assertTrue("Runtime inventory is unexpectedly empty", expected.size >= 100)
        assertEquals("Runtime inventory and license catalog must match", expected, actual)
        assertTrue(OpenSourceLicenses.entries.none { it.components.any { component ->
            component.startsWith("junit:") || component.startsWith("com.dropbox.dropshots:")
        } })
    }

    @Test fun sectionsAndEmbeddedChildrenReachEveryNoticeOnce() {
        val sections = OpenSourceLicenses.sections()
        assertEquals(listOf("included", "app", "platform"), sections.map { it.id })
        assertEquals(listOf("sikboonge"), sections[1].entries.map { it.id })
        assertEquals(listOf("android-platform"), sections[2].entries.map { it.id })
        val reachable = sections.flatMap { section ->
            section.entries.flatMap { listOf(it) + OpenSourceLicenses.childrenOf(it.id) }
        }
        assertEquals(32, reachable.size)
        assertEquals(OpenSourceLicenses.entries.map { it.id }.sorted(), reachable.map { it.id }.sorted())
        assertEquals("ffmpegkit", OpenSourceLicenses.parentOf("ffmpeg")?.id)
        assertEquals("tdlib", OpenSourceLicenses.parentOf("openssl")?.id)
    }

    @Test fun searchFindsNativeChildrenAndArtifactCoordinates() {
        assertTrue(OpenSourceLicenses.search(" OPENssl ").any { it.id == "openssl" })
        assertTrue(OpenSourceLicenses.search("ffmpeg").any { it.id == "ffmpeg" })
        assertEquals(listOf("media3"), OpenSourceLicenses.search("Media3 exoplayer").map { it.id })
        assertTrue(OpenSourceLicenses.search("missing fixture library").isEmpty())
    }

    @Test fun documentRestoreChecksMembershipAndFallsBackToAvailablePages() {
        val entry = requireNotNull(OpenSourceLicenses.find("openssl"))
        val document = entry.documents.single()
        val detail = SettingsPage.LicenseDetail("openssl", "tdlib")
        assertEquals(SettingsPage.LicenseDocument(detail, document.key),
            restoreLicensePage("openssl", "tdlib", document.key))
        assertEquals(detail, restoreLicensePage("openssl", "tdlib", "raw:missing"))
        assertEquals(SettingsPage.LicenseDetail("openssl"), restoreLicensePage("openssl", "ffmpegkit", null))
        assertEquals(SettingsPage.Licenses, restoreLicensePage("missing", "tdlib", document.key))
    }

    @Test fun readerAlignsPaddedHeadingsAndCreditsWithoutChangingTheTextOrLineBreaks() {
        val cases = mapOf(
            "Apache-2.0.txt" to listOf("Apache License", "Version 2.0, January 2004", "http://www.apache.org/licenses/"),
            "native/openssl/LICENSE.txt" to listOf("Apache License", "https://www.apache.org/licenses/"),
            "GPL-3.0.txt" to listOf("GNU GENERAL PUBLIC LICENSE", "Preamble", "END OF TERMS AND CONDITIONS"),
            "LGPL-3.0.txt" to listOf("GNU LESSER GENERAL PUBLIC LICENSE", "Version 3, 29 June 2007"),
            "native/opus/NOTICES.txt" to listOf("Jean-Marc Valin, Timothy B. Terriberry,"),
            "native/speex/NOTICES.txt" to listOf("Organisation (CSIRO)"),
        )
        cases.forEach { (path, headings) ->
            val source = File(root, "licenses/$path").readText()
            val display = licenseReaderText(source)
            val sourceLines = source.lines()
            val displayLines = display.lines()
            assertEquals(path, sourceLines.map { it.trimStart(' ', '\t') }, displayLines.map { it.trimStart(' ', '\t') })
            assertEquals(source.count { it == '\n' }, display.count { it == '\n' })
            headings.forEach { heading -> assertTrue("$path: $heading", displayLines.any { it.trimEnd() == heading }) }
            if (path == "Apache-2.0.txt") {
                val listIndent = sourceLines.single { it.trimStart().startsWith("Derivative Works a copy of this License;") }
                assertTrue(listIndent.startsWith("          "))
                assertTrue(listIndent in displayLines)
            }
        }
    }
}

package io.github.polarfox0317.sikboonge.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseLogicTest {
    @Test
    fun version120aSortsBetweenItsBaseAndTheNextStableVersions() {
        val versions = listOf("1.2.0", "1.2.0a", "1.2.0b", "1.2.1")
        versions.zipWithNext().forEach { (older, newer) ->
            assertTrue(compareVersions(older, newer)!! < 0)
        }
        assertEquals("1.2.0a", normalizedVersion("v1.2.0a"))
    }

    @Test
    fun compareVersionsUsesNumericSegmentsAndIgnoresBuildSuffixes() {
        assertEquals(0, compareVersions("v0.3.0", "0.3.0-debug"))
        assertTrue(compareVersions("0.3.10", "0.3.9")!! > 0)
        assertTrue(compareVersions("0.4", "0.3.99")!! > 0)
        assertEquals(0, compareVersions("1.2", "1.2.0"))
        assertTrue(compareVersions("999999999999999999999999999999.9", "1000000000000000000000000000000.0")!! < 0)
        assertNull(compareVersions("latest", "0.3.0"))
    }

    @Test
    fun stableLetterSuffixSortsAfterItsNumericBaseBeforeTheNextNumericVersion() {
        assertTrue(compareVersions("1.1.3", "1.1.3a")!! < 0)
        assertTrue(compareVersions("1.1.3a", "1.1.3b")!! < 0)
        assertTrue(compareVersions("1.1.3b", "1.1.4")!! < 0)
        assertTrue(compareVersions("1.1.3z", "1.1.4")!! < 0)
        assertTrue(compareVersions("1.2", "1.2a")!! < 0)
    }

    @Test
    fun letterSuffixNormalizationCanonicalizesNumbersAndIgnoresBuildMetadata() {
        assertEquals("1.1.3a", normalizedVersion(" v0001.01.003A-debug+build "))
        assertEquals(0, compareVersions("v0001.01.003A-debug+build", "1.1.3a"))
        assertEquals("1.2.3", normalizedVersion("v01.002.0003"))
        assertEquals("1.1.3a", normalizedVersion("v01.001.003A+build"))
        assertNull(normalizedVersion("1.1.3ab"))
        assertNull(compareVersions("1.1.3ab", "1.1.4"))
    }

    @Test
    fun parseReleaseRecordIgnoresDraftsAndPrereleases() {
        assertNull(release(draft = true).let(::parseReleaseRecord))
        assertNull(release(prerelease = true).let(::parseReleaseRecord))
        assertNull(release(tag = "not-a-version").let(::parseReleaseRecord))
    }

    @Test
    fun parseReleaseRecordNormalizesTagAndSelectsApk() {
        val record = release(
            tag = "v0.3.1",
            assets = listOf(
                GithubReleaseAsset("notes.txt", "https://github.com/release/notes.txt", 10),
                GithubReleaseAsset("sikboonge-0.3.1.APK", "https://github.com/release/app.apk", 120),
            ),
        )

        val parsed = requireNotNull(parseReleaseRecord(record))
        assertEquals("0.3.1", parsed.version)
        assertEquals("v0.3.1", parsed.tagName)
        assertEquals("sikboonge 0.3.1", parsed.title)
        assertEquals("sikboonge-0.3.1.APK", parsed.apk?.name)
    }

    @Test
    fun selectLatestReleaseChoosesHighestStableNumericVersion() {
        val latest = selectLatestRelease(
            listOf(
                release(tag = "v0.3.9"),
                release(tag = "v0.4.0-rc1", prerelease = true),
                release(tag = "v0.3.10"),
                release(tag = "v0.5.0", draft = true),
            ),
        )

        assertEquals("0.3.10", latest?.version)
    }

    @Test
    fun selectLatestReleaseOrdersStableLetterTagsAndNumericSuccessor() {
        val latestLetter = selectLatestRelease(
            listOf(
                release(tag = "v1.1.3a"),
                release(tag = "v1.1.3b"),
            ),
        )
        assertEquals("1.1.3b", latestLetter?.version)

        val latestNumeric = selectLatestRelease(
            listOf(
                release(tag = "v1.1.3a"),
                release(tag = "v1.1.3b"),
                release(tag = "v1.1.4"),
            ),
        )
        assertEquals("1.1.4", latestNumeric?.version)
    }

    @Test
    fun parseReleaseRecordKeepsNormalizedStableLetterSuffix() {
        val parsed = requireNotNull(parseReleaseRecord(release(tag = "V1.1.3A-debug+build")))
        assertEquals("1.1.3a", parsed.version)
        assertEquals("V1.1.3A-debug+build", parsed.tagName)
    }

    @Test
    fun selectApkAssetRequiresApkExtensionAndHttps() {
        val selected = selectApkAsset(
            listOf(
                GithubReleaseAsset("app.apk.zip", "https://github.com/release/app.apk.zip", 10),
                GithubReleaseAsset("unsafe.apk", "http://github.com/release/unsafe.apk", 10),
                GithubReleaseAsset("release.apk", "https://github.com/release/release.apk", 10),
            ),
        )

        assertEquals("release.apk", selected?.name)
        assertNull(selectApkAsset(emptyList()))
    }

    @Test
    fun shortenReleaseNotesRemovesCommonMarkdownAndLimitsLength() {
        assertEquals("Fix audio playback Add a retry button", shortenReleaseNotes("## Fix audio playback\n- Add a retry button"))
        assertEquals("abcd…", shortenReleaseNotes("abcdefgh", maxLength = 5))
    }

    private fun release(
        tag: String = "v0.3.1",
        title: String = "sikboonge 0.3.1",
        body: String = "## Fix audio playback\n- Add a retry button",
        draft: Boolean = false,
        prerelease: Boolean = false,
        assets: List<GithubReleaseAsset> = listOf(
            GithubReleaseAsset("sikboonge-0.3.1.apk", "https://github.com/release/app.apk", 120),
        ),
    ) = GithubReleaseRecord(tag, title, body, draft, prerelease, assets)
}

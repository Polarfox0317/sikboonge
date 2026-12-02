package io.github.polarfox0317.sikboonge.update

import java.math.BigInteger

internal data class GithubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

internal data class GithubReleaseRecord(
    val tagName: String,
    val title: String,
    val body: String,
    val draft: Boolean,
    val prerelease: Boolean,
    val assets: List<GithubReleaseAsset>,
)

internal data class AppRelease(
    val tagName: String,
    val version: String,
    val title: String,
    val notes: String,
    val apk: GithubReleaseAsset?,
) {
    val releaseUrl: String get() = releasePageUrl(tagName)
}

/** Numeric comparison with an optional stable letter suffix, ignoring -/+ build metadata. */
internal fun compareVersions(first: String, second: String): Int? {
    val firstParts = versionParts(first) ?: return null
    val secondParts = versionParts(second) ?: return null
    val count = maxOf(firstParts.numeric.size, secondParts.numeric.size)
    for (index in 0 until count) {
        val left = firstParts.numeric.getOrElse(index) { BigInteger.ZERO }
        val right = secondParts.numeric.getOrElse(index) { BigInteger.ZERO }
        val compared = left.compareTo(right)
        if (compared != 0) return compared
    }
    return compareSuffixes(firstParts.suffix, secondParts.suffix)
}

internal fun normalizedVersion(version: String): String? {
    val parts = versionParts(version) ?: return null
    return parts.numeric.joinToString(".") + (parts.suffix?.toString().orEmpty())
}

private data class ParsedVersion(
    val numeric: List<BigInteger>,
    val suffix: Char?,
)

private fun versionParts(value: String): ParsedVersion? {
    val match = VERSION_PATTERN.matchEntire(value.trim()) ?: return null
    val numeric = match.groupValues[1].split('.').map { segment ->
        segment.toBigIntegerOrNull() ?: return null
    }
    val suffix = match.groupValues[2].singleOrNull()?.lowercaseChar()
    return ParsedVersion(numeric, suffix)
}

private fun compareSuffixes(first: Char?, second: Char?): Int = when {
    first == null && second == null -> 0
    first == null -> -1
    second == null -> 1
    else -> first.compareTo(second)
}

private val VERSION_PATTERN = Regex("^[vV]?(\\d+(?:\\.\\d+)*)([A-Za-z]?)(?:[-+].*)?$")

/** Converts the GitHub API's decoded release record into the small app-facing model. */
internal fun parseReleaseRecord(record: GithubReleaseRecord): AppRelease? {
    if (record.draft || record.prerelease) return null
    val version = normalizedVersion(record.tagName) ?: return null
    return AppRelease(
        tagName = record.tagName,
        version = version,
        title = record.title.trim().ifBlank { record.tagName },
        // Keep the original locale sections and Markdown for the presentation parser.
        notes = record.body,
        apk = selectApkAsset(record.assets),
    )
}

internal fun selectLatestRelease(records: List<GithubReleaseRecord>): AppRelease? =
    records.mapNotNull(::parseReleaseRecord).maxWithOrNull(
        Comparator { left, right -> compareVersions(left.version, right.version) ?: 0 },
    )

internal fun selectApkAsset(assets: List<GithubReleaseAsset>): GithubReleaseAsset? =
    assets.firstOrNull { asset ->
        asset.name.endsWith(".apk", ignoreCase = true) &&
            asset.downloadUrl.startsWith("https://", ignoreCase = true)
    }

internal fun shortenReleaseNotes(body: String, maxLength: Int = 420): String {
    val plainText = body.lineSequence()
        .map { line -> line.trim().replace(Regex("^#{1,6}\\s*|^[-*+]\\s*|^>\\s*"), "") }
        .filter(String::isNotBlank)
        .joinToString(" ")
        .replace(Regex("[`*_~]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (plainText.length <= maxLength) return plainText
    return plainText.take((maxLength - 1).coerceAtLeast(0)).trimEnd() + "…"
}

package com.example.frogreader.data.update

import com.example.frogreader.data.model.GitHubReleaseCache
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Locale

class GitHubUpdateClientTest {
    @get:Rule val temp = TemporaryFolder()
    private val legacyJsonFormat = Json { ignoreUnknownKeys = true }

    @Test fun picksHighestCompatibleCodeAcrossBetasAndStableReleases() {
        val releases = """[
            ${release(9, "Beta 9", prerelease = true)},
            ${release(11, "Draft", draft = true)},
            ${release(7, "Old stable")},
            ${release(12, "New Android", sdk = 36)},
            ${release(10, "Stable")},
            ${release(8, "Later publication", prerelease = true)}
        ]"""
        assertEquals("Stable", selectGitHubUpdate(releases, installedCode = 7, sdk = 28)?.title)
        assertEquals("New Android", selectGitHubUpdate(releases, installedCode = 9, sdk = 36)?.title)
        assertEquals("Beta 9", selectGitHubUpdate("[${release(9, "Beta 9", prerelease = true)}]", 7, 28)?.title)
    }

    @Test fun populatesMultiReleaseTimelineNewestFirstWithInstalledMarker() {
        val releases = """[
            ${release(12, "Android 16 Only", sdk = 36, publishedAt = "2026-04-12T10:00:00Z")},
            ${release(11, "Draft Build", draft = true, publishedAt = "2026-04-11T10:00:00Z")},
            ${release(10, "Stable 10", notes = "### Added\\n- Feature 10", publishedAt = "2026-04-10T10:00:00Z")},
            ${release(9, "Beta 9", prerelease = true, notes = "### Fixed\\n- Bug 9", publishedAt = "2026-04-09T10:00:00Z")},
            ${release(8, "Beta 8", prerelease = true, notes = "### Performance\\n- Fast 8", publishedAt = "2026-04-08T10:00:00Z")},
            ${release(7, "Installed 7", notes = "Current version", publishedAt = "2026-04-07T10:00:00Z")},
            ${release(6, "Older 6", notes = "Too old", publishedAt = "2026-04-06T10:00:00Z")}
        ]"""
        val selected = selectGitHubUpdate(releases, installedCode = 7, sdk = 28)
        assertNotNull(selected)
        selected!!
        assertEquals(10L, selected.versionCode)
        assertEquals("Stable 10", selected.versionName)
        assertEquals("2026-04-10T10:00:00Z", selected.publishedAt)
        assertFalse(selected.prerelease)

        assertEquals(listOf(10L, 9L, 8L, 7L), selected.releases.map { it.versionCode })
        assertEquals(listOf("tag-10", "tag-9", "tag-8", "tag-7"), selected.releases.map { it.tagName })
        assertEquals(listOf("Stable 10", "Beta 9", "Beta 8", "Installed 7"), selected.releases.map { it.title })
        assertEquals(listOf(false, true, true, false), selected.releases.map { it.prerelease })
        assertEquals(listOf(false, false, false, true), selected.releases.map { it.isInstalled })
        assertEquals("2026-04-09T10:00:00Z", selected.releases[1].publishedAt)
        assertEquals("### Fixed\n- Bug 9", selected.releases[1].notes)
    }

    @Test fun omitsInstalledEntryWhenNotPresentInApiResponse() {
        val releases = """[
            ${release(10, "Release 10", publishedAt = "2026-04-10T10:00:00Z")},
            ${release(9, "Release 9", prerelease = true, publishedAt = "2026-04-09T10:00:00Z")}
        ]"""
        val selected = selectGitHubUpdate(releases, installedCode = 7, sdk = 28)
        assertNotNull(selected)
        assertEquals(listOf(10L, 9L), selected!!.releases.map { it.versionCode })
        assertTrue(selected.releases.none { it.isInstalled })
    }

    @Test fun legacyCachedJsonDeserializesCleanlyWithDefaultNewFields() {
        val legacyJson = """{
            "etag":"\"v1\"",
            "checkedAt":123456,
            "update":{
                "assetId":1,
                "versionCode":8,
                "minSdk":28,
                "title":"Beta 4",
                "notes":"Old notes",
                "size":1024,
                "sha256":"${"a".repeat(64)}",
                "url":"https://github.com/KNITIPKA/frog-reader/releases/download/beta-4/FrogReader-GitHub-8-sdk28.apk"
            }
        }"""
        val decoded = legacyJsonFormat.decodeFromString<GitHubReleaseCache>(legacyJson)
        val update = decoded.update
        assertNotNull(update)
        assertEquals("", update!!.versionName)
        assertNull(update.publishedAt)
        assertFalse(update.prerelease)
        assertTrue(update.releases.isEmpty())
    }

    @Test fun ignoresCurrentVersionAndAssetsWithoutTheReleaseContract() {
        val releases = """[
            ${release(7, "Installed")},
            ${release(8, "Incomplete", digest = "null")},
            ${release(9, "Other project", project = "someone/frog-reader")},
            ${release(10, "Historical", file = "FrogReader-BETA-3.apk")},
            ${release(11, "Not uploaded", state = "new")},
            ${release(12, "Lookalike", host = "github.com.example.org")}
        ]"""
        assertNull(selectGitHubUpdate(releases, installedCode = 7, sdk = 28))
    }

    @Test fun conditionalCheckUsesEtagAndHandlesNotModified() {
        val response = FakeResponse(304)
        val result = GitHubUpdateClient { uri ->
            assertEquals("api.github.com", uri.host)
            response
        }.check("\"previous\"", 7, 28, 10_000)
        assertEquals(GitHubReleaseResponse.NotModified, result)
        assertEquals("\"previous\"", response.headersSent["If-None-Match"])
        assertTrue(response.disconnected)
    }

    @Test fun rateLimitHonorsRetryAfterThenReset() {
        val limited = FakeResponse(429, headers = mapOf("Retry-After" to "55", "X-RateLimit-Reset" to "200"))
        assertEquals(GitHubReleaseResponse.RateLimited(65_000), GitHubUpdateClient { limited }.check(null, 7, 28, 10_000))
        val exhausted = FakeResponse(403, headers = mapOf("X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "200"))
        assertEquals(GitHubReleaseResponse.RateLimited(200_000), GitHubUpdateClient { exhausted }.check(null, 7, 28, 10_000))
        val secondary = FakeResponse(403, body = """{"message":"You exceeded a secondary rate limit"}""".encodeToByteArray())
        assertEquals(GitHubReleaseResponse.RateLimited(70_000), GitHubUpdateClient { secondary }.check(null, 7, 28, 10_000))
    }

    @Test fun downloadedUpdateIsOfferedOnLaunchEvenWithoutAFreshRelease() {
        val update = offer("APK".encodeToByteArray())
        val state = UpdateState(transfer = UpdateTransfer.Ready(update))
        assertEquals(update, state.noticeFor(update, true, null, 0L, 1_000L))
        assertEquals(update, state.noticeFor(null, true, null, 0L, 1_000L))
        assertNull(state.noticeFor(update, false, null, 0L, 1_000L))
        assertNull(state.copy(autoCheck = false).noticeFor(update, true, null, 0L, 1_000L))
    }

    @Test fun readyNoticeHonorsLaterButStillOffersANewerRelease() {
        val update = offer("APK".encodeToByteArray())
        val newer = update.copy(assetId = update.assetId + 1, versionCode = update.versionCode + 1)
        val state = UpdateState(transfer = UpdateTransfer.Ready(update))
        assertNull(state.noticeFor(update, true, update.versionCode, 2_000L, 1_000L))
        assertEquals(update, state.noticeFor(update, true, update.versionCode, 2_000L, 2_000L))
        assertEquals(newer, state.noticeFor(newer, true, update.versionCode, 2_000L, 1_000L))
        assertNull(
            state.copy(transfer = UpdateTransfer.Installing(update)).noticeFor(newer, true, null, 0L, 1_000L),
        )
    }

    @Test fun updateStateComputedHelpersTrackBadgeAndLibraryBanner() {
        val v8 = offer("APK8".encodeToByteArray())
        val v9 = v8.copy(assetId = 2, versionCode = 9, title = "Beta 5")

        val empty = UpdateState()
        assertNull(empty.primaryUpdate)
        assertFalse(empty.hasBadge)
        assertFalse(empty.showLibraryBanner)

        val available = UpdateState(offer = v8)
        assertEquals(v8, available.primaryUpdate)
        assertTrue(available.hasBadge)
        assertTrue(available.showLibraryBanner)

        val dismissed = available.copy(bannerDismissedCode = v8.versionCode)
        assertTrue(dismissed.hasBadge)
        assertFalse(dismissed.showLibraryBanner)

        val newerOffer = dismissed.copy(offer = v9)
        assertTrue(newerOffer.showLibraryBanner)

        val downloadingEvenIfDismissed = dismissed.copy(transfer = UpdateTransfer.Downloading(v8, 1L))
        assertTrue(downloadingEvenIfDismissed.showLibraryBanner)

        val readyOverridesStaleOffer = UpdateState(offer = v8, transfer = UpdateTransfer.Ready(v9))
        assertEquals(v9, readyOverridesStaleOffer.primaryUpdate)
    }

    @Test fun activeBannerDismissedCodeRespects24HourSnoozeAndVersionBumps() {
        val v8 = offer("APK8".encodeToByteArray())
        val v9 = v8.copy(assetId = 2, versionCode = 9)
        val now = 10_000L
        val remindAt = now + UPDATE_REMINDER_DELAY

        assertEquals(8L, activeBannerDismissedCode(v8, snoozedCode = 8L, remindAt = remindAt, now = now))
        assertNull(activeBannerDismissedCode(v8, snoozedCode = 8L, remindAt = remindAt, now = remindAt))
        assertNull(activeBannerDismissedCode(v9, snoozedCode = 8L, remindAt = remindAt, now = now))
        assertNull(activeBannerDismissedCode(null, snoozedCode = 8L, remindAt = remindAt, now = now))
    }

    @Test fun offlineCheckSurfacesAnIoFailure() {
        assertThrows(IOException::class.java) {
            GitHubUpdateClient { throw IOException("offline") }.check(null, 7, 28, 10_000)
        }
    }

    @Test fun streamsAndChecksTheExactApkBytes() = runTest {
        val target = temp.newFile()
        val bytes = "APK test bytes".encodeToByteArray()
        val offer = offer(bytes)
        val redirect = FakeResponse(302, headers = mapOf("Location" to "https://release-assets.githubusercontent.com/binary"))
        val binary = FakeResponse(200, body = bytes)
        val client = GitHubUpdateClient { if (it.host == "github.com") redirect else binary }
        var loaded = 0L
        client.download(offer, target) { loaded = it }
        assertEquals(bytes.size.toLong(), loaded)
        assertTrue(matchesApkContents(target, offer))
        target.writeBytes(bytes.map { (it + 1).toByte() }.toByteArray())
        assertFalse(matchesApkContents(target, offer))
    }

    @Test fun rejectsTruncatedCorruptedAndOversizedDownloads() = runTest {
        val bytes = "correct".encodeToByteArray()
        val target = temp.newFile()
        for (payload in listOf("wrong!!", "tiny", "more bytes")) {
            val result = runCatching {
                GitHubUpdateClient { FakeResponse(200, body = payload.encodeToByteArray()) }
                    .download(offer(bytes), target) {}
            }
            assertTrue(result.exceptionOrNull() is InvalidUpdate)
        }
    }

    @Test fun declinesRedirectsOutsideApprovedHttpsOrigins() = runTest {
        val bytes = "correct".encodeToByteArray()
        for (url in listOf("http://release-assets.githubusercontent.com/file", "https://github.com.example.org/file")) {
            val result = runCatching {
                GitHubUpdateClient {
                    assertEquals("github.com", it.host)
                    FakeResponse(302, headers = mapOf("Location" to url))
                }.download(offer(bytes), temp.newFile()) {}
            }
            assertTrue(result.exceptionOrNull() is InvalidUpdate)
        }
    }

    @Test fun laterSnoozesOnlyTheSameVersionUntilTheNextDay() {
        val now = 40_000L
        assertFalse(reminderDue(9, 9, now + UPDATE_REMINDER_DELAY, now))
        assertFalse(reminderDue(9, 9, now + UPDATE_REMINDER_DELAY, now + UPDATE_REMINDER_DELAY - 1))
        assertTrue(reminderDue(9, 9, now + UPDATE_REMINDER_DELAY, now + UPDATE_REMINDER_DELAY))
        assertTrue(reminderDue(10, 9, now + UPDATE_REMINDER_DELAY, now))
    }

    @Test fun notificationByteFormatterStaysEnglishUnderNonEnglishSystemLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("uk"))
            assertEquals("0 B", formatUpdateNotificationBytes(0L))
            assertEquals("512 B", formatUpdateNotificationBytes(512L))
            assertEquals("512 KB", formatUpdateNotificationBytes(512_000L))
            assertEquals("97.2 MB", formatUpdateNotificationBytes(97_200_000L))
            assertEquals("152 MB", formatUpdateNotificationBytes(151_788_775L))
            assertEquals("1.5 GB", formatUpdateNotificationBytes(1_500_000_000L))
        } finally {
            Locale.setDefault(previous)
        }
    }

    private class FakeResponse(
        private val status: Int,
        private val body: ByteArray = byteArrayOf(),
        private val headers: Map<String, String> = emptyMap(),
    ) : HttpURLConnection(URI("https://github.com").toURL()) {
        val headersSent = mutableMapOf<String, String>()
        var disconnected = false
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun disconnect() { disconnected = true }
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = headers[name]
        override fun setRequestProperty(key: String, value: String) { headersSent[key] = value }
        override fun getInputStream() = ByteArrayInputStream(body)
        override fun getErrorStream() = ByteArrayInputStream(body)
    }

    private fun offer(bytes: ByteArray): GitHubUpdate =
        GitHubUpdate(
            assetId = 1, versionCode = 8, minSdk = 28, title = "Beta 4", notes = "",
            size = bytes.size.toLong(), sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(),
            url = "https://github.com/KNITIPKA/frog-reader/releases/download/beta-4/FrogReader-GitHub-8-sdk28.apk",
        )

    private fun release(
        code: Long,
        title: String,
        prerelease: Boolean = false,
        draft: Boolean = false,
        sdk: Int = 28,
        file: String = "FrogReader-GitHub-$code-sdk$sdk.apk",
        host: String = "github.com",
        project: String = "KNITIPKA/frog-reader",
        state: String = "uploaded",
        digest: String = "\"sha256:${"a".repeat(64)}\"",
        notes: String = "Changes",
        publishedAt: String? = null,
    ): String {
        val publishedField = if (publishedAt != null) "\"published_at\":\"$publishedAt\"," else ""
        return """{
            "name":"$title","tag_name":"tag-$code","draft":$draft,"prerelease":$prerelease,${publishedField}"body":"$notes",
            "assets":[{"id":$code,"name":"$file","digest":$digest,"size":1234,"state":"$state",
            "browser_download_url":"https://$host/$project/releases/download/tag-$code/$file"}]}"""
    }
}

package com.example.frogreader.data.update

import com.example.frogreader.data.model.GitHubReleaseEntry
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal const val UPDATE_PACKAGE = "knitipka.frogreader"
internal const val UPDATE_CERTIFICATE_SHA256 =
    "27fa5c18991fe953ac25bebd7a6461994a9042aaba93e8956aac99da6bb9a770"
internal val UPDATE_REMINDER_DELAY = TimeUnit.DAYS.toMillis(1)
private const val APK_SIZE_LIMIT = 512L * 1024 * 1024
private const val RELEASES_SIZE_LIMIT = 2 * 1024 * 1024
private const val DOWNLOAD_PATH = "/KNITIPKA/frog-reader/releases/download/"
private val RELEASES_URL = URI("https://api.github.com/repos/KNITIPKA/frog-reader/releases?per_page=30")
private val APK_NAME = Regex("""FrogReader-GitHub-([1-9][0-9]*)-sdk([1-9][0-9]*)\.apk""")
private val SHA256 = Regex("""sha256:([0-9a-fA-F]{64})""")
private val RELEASE_HOSTS = setOf("api.github.com")
private val DOWNLOAD_HOSTS = setOf(
    "github.com",
    "release-assets.githubusercontent.com",
    "objects.githubusercontent.com",
    "github-releases.githubusercontent.com",
)

internal sealed interface GitHubReleaseResponse {
    data class Changed(val etag: String?, val update: GitHubUpdate?) : GitHubReleaseResponse
    data object NotModified : GitHubReleaseResponse
    data class RateLimited(val retryAt: Long) : GitHubReleaseResponse
}

internal class InvalidUpdate(message: String) : IOException(message)
internal class GitHubResponseFailed : IOException()

internal class GitHubUpdateClient(
    private val openConnection: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
) {
    fun check(etag: String?, installedCode: Long, sdk: Int, now: Long): GitHubReleaseResponse {
        val connection = connect(RELEASES_URL, RELEASE_HOSTS) {
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2026-03-10")
            if (etag != null) setRequestProperty("If-None-Match", etag)
        }
        return try {
            when (connection.responseCode) {
                200 -> {
                    val body = connection.inputStream.use { it.readBounded(RELEASES_SIZE_LIMIT) }
                    GitHubReleaseResponse.Changed(
                        connection.getHeaderField("ETag"),
                        selectGitHubUpdate(body, installedCode, sdk),
                    )
                }
                304 -> GitHubReleaseResponse.NotModified
                429 -> GitHubReleaseResponse.RateLimited(retryAt(connection, now))
                403 -> if (connection.getHeaderField("Retry-After") != null ||
                    connection.getHeaderField("X-RateLimit-Remaining") == "0" ||
                    connection.errorStream?.use { it.readBounded(8192) }
                        ?.contains("rate limit", ignoreCase = true) == true
                ) {
                    GitHubReleaseResponse.RateLimited(retryAt(connection, now))
                } else {
                    throw GitHubResponseFailed()
                }
                else -> throw GitHubResponseFailed()
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun download(update: GitHubUpdate, file: File, onProgress: (Long) -> Unit) = coroutineScope {
        val url = downloadUrl(update.url, apkName(update.versionCode, update.minSdk))
            ?: throw InvalidUpdate("Invalid release asset URL")
        if (update.size !in 1..APK_SIZE_LIMIT) throw InvalidUpdate("Invalid APK size")
        val connection = connect(url, DOWNLOAD_HOSTS) {
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("Accept-Encoding", "identity")
        }
        // A read that waits for a dead connection does not notice a cancellation: closing the connection ends it.
        val closing = launch {
            try { awaitCancellation() } finally { connection.disconnect() }
        }
        try {
            if (connection.responseCode != 200) throw GitHubResponseFailed()
            connection.getHeaderField("Content-Length")?.toLongOrNull()?.let {
                if (it != update.size) throw InvalidUpdate("Unexpected APK length")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var bytes = 0L
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count == -1) break
                        bytes += count
                        if (bytes > update.size) throw InvalidUpdate("APK exceeded its published size")
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        onProgress(bytes)
                    }
                    if (bytes != update.size || digest.digest().toHexString() != update.sha256) {
                        throw InvalidUpdate("APK differs from the release asset")
                    }
                    output.fd.sync()
                }
            }
        } finally {
            closing.cancel()
            connection.disconnect()
        }
    }

    private fun connect(
        url: URI,
        hosts: Set<String>,
        configure: HttpURLConnection.() -> Unit,
    ): HttpURLConnection {
        var destination = url
        repeat(6) {
            if (!destination.isGitHubHttps(hosts)) throw InvalidUpdate("Invalid GitHub redirect")
            val connection = openConnection(destination)
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("User-Agent", "FrogReader-Updater")
                connection.configure()
                if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return connection
                val location = connection.getHeaderField("Location") ?: throw GitHubResponseFailed()
                destination = try {
                    destination.resolve(location)
                } catch (_: IllegalArgumentException) {
                    throw InvalidUpdate("Malformed GitHub redirect")
                }
            } catch (error: Exception) {
                connection.disconnect()
                throw error
            }
            connection.disconnect()
        }
        throw GitHubResponseFailed()
    }

    private fun retryAt(connection: HttpURLConnection, now: Long): Long = gitHubRetryAt(
        now = now,
        retryAfterSeconds = connection.getHeaderField("Retry-After")?.toLongOrNull(),
        resetEpochSeconds = connection.getHeaderField("X-RateLimit-Reset")?.toLongOrNull(),
    )
}

internal fun selectGitHubUpdate(body: String, installedCode: Long, sdk: Int): GitHubUpdate? {
    val releases = Json.parseToJsonElement(body) as? JsonArray ?: throw GitHubResponseFailed()
    val nonDrafts = releases.asSequence()
        .filterIsInstance<JsonObject>()
        .filter { (it["draft"] as? JsonPrimitive)?.booleanOrNull == false }
        .toList()

    val parsed = nonDrafts.map { release ->
        val tagName = release.text("tag_name").orEmpty().trim().take(140)
        val rawName = release.text("name")?.trim()?.takeIf(String::isNotEmpty)
        val title = (rawName ?: tagName).take(140)
        val notes = release.text("body").orEmpty().take(12_000)
        val publishedAt = release.text("published_at")?.trim()?.takeIf(String::isNotEmpty)
        val prerelease = (release["prerelease"] as? JsonPrimitive)?.booleanOrNull == true
        val assets = (release["assets"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

        val compatible = assets.mapNotNull { asset ->
            readAsset(
                asset = asset,
                title = title,
                versionName = title.ifBlank { tagName },
                notes = notes,
                publishedAt = publishedAt,
                prerelease = prerelease,
                installedCode = installedCode,
                sdk = sdk,
            )
        }
        val releaseCode = compatible.maxOfOrNull { it.versionCode }
            ?: assets.mapNotNull { asset ->
                asset.text("name")?.let(APK_NAME::matchEntire)?.groupValues?.get(1)?.toLongOrNull()
            }.maxOrNull()

        val entry = GitHubReleaseEntry(
            tagName = tagName,
            title = title.ifBlank { releaseCode?.toString().orEmpty() },
            notes = notes,
            publishedAt = publishedAt,
            prerelease = prerelease,
            versionCode = releaseCode,
            isInstalled = releaseCode != null && releaseCode == installedCode,
        )
        entry to compatible
    }

    val best = parsed.asSequence()
        .flatMap { (_, compatible) -> compatible.asSequence() }
        .maxWithOrNull(compareBy<GitHubUpdate> { it.versionCode }.thenBy { it.assetId })
        ?: return null

    val timeline = parsed.mapNotNull { (entry, _) ->
        val code = entry.versionCode ?: return@mapNotNull null
        when {
            code in (installedCode + 1)..best.versionCode -> entry
            code == installedCode -> entry.copy(isInstalled = true)
            else -> null
        }
    }.sortedWith(
        compareByDescending<GitHubReleaseEntry> { it.versionCode ?: Long.MIN_VALUE }
            .thenByDescending { it.publishedAt.orEmpty() },
    )

    return best.copy(releases = timeline)
}

private fun readAsset(
    asset: JsonObject,
    title: String,
    versionName: String,
    notes: String,
    publishedAt: String?,
    prerelease: Boolean,
    installedCode: Long,
    sdk: Int,
): GitHubUpdate? {
    if (asset.text("state") != "uploaded") return null
    val name = asset.text("name") ?: return null
    val match = APK_NAME.matchEntire(name) ?: return null
    val code = match.groupValues[1].toLongOrNull()?.takeIf { it > installedCode } ?: return null
    val minSdk = match.groupValues[2].toIntOrNull()?.takeIf { it <= sdk } ?: return null
    val id = asset.number("id")?.takeIf { it > 0 } ?: return null
    val size = asset.number("size")?.takeIf { it in 1..APK_SIZE_LIMIT } ?: return null
    val digest = asset.text("digest")?.let(SHA256::matchEntire)?.groupValues?.get(1) ?: return null
    val url = asset.text("browser_download_url")?.let { downloadUrl(it, name) } ?: return null
    val displayTitle = title.ifBlank { code.toString() }
    return GitHubUpdate(
        assetId = id,
        versionCode = code,
        minSdk = minSdk,
        title = displayTitle,
        notes = notes,
        size = size,
        sha256 = digest.lowercase(),
        url = url.toString(),
        versionName = versionName.ifBlank { displayTitle },
        publishedAt = publishedAt,
        prerelease = prerelease,
    )
}

internal fun reminderDue(versionCode: Long, snoozedCode: Long?, remindAt: Long, now: Long): Boolean =
    versionCode != snoozedCode || now >= remindAt

internal fun gitHubRetryAt(now: Long, retryAfterSeconds: Long?, resetEpochSeconds: Long?): Long {
    val base = now / 1_000
    // GitHub's unauthenticated hourly limit and secondary Retry-After normally fall well within a day.
    return when {
        retryAfterSeconds != null -> now + retryAfterSeconds.coerceIn(1, 86_400) * 1_000
        resetEpochSeconds != null && resetEpochSeconds > base ->
            now + (resetEpochSeconds - base).coerceAtMost(86_400) * 1_000
        else -> now + 60_000
    }
}

internal fun matchesApkContents(file: File, update: GitHubUpdate): Boolean {
    if (!file.isFile || file.length() != update.size) return false
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHexString() == update.sha256
}

private fun apkName(code: Long, minSdk: Int) = "FrogReader-GitHub-$code-sdk$minSdk.apk"

private fun downloadUrl(value: String, name: String): URI? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val path = uri.path ?: return null
    if (!uri.isGitHubHttps(setOf("github.com")) || uri.rawQuery != null || !path.startsWith(DOWNLOAD_PATH)) return null
    val segments = path.removePrefix(DOWNLOAD_PATH).split('/')
    return uri.takeIf { segments.size >= 2 && segments.last() == name && segments.none { it in setOf("", ".", "..") } }
}

private fun URI.isGitHubHttps(hosts: Set<String>): Boolean =
    scheme == "https" && host in hosts && userInfo == null && fragment == null && port in setOf(-1, 443)

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
private fun JsonObject.number(key: String): Long? = (get(key) as? JsonPrimitive)?.longOrNull

private fun InputStream.readBounded(limit: Int): String {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count == -1) return output.toString(Charsets.UTF_8.name())
        if (output.size() + count > limit) throw GitHubResponseFailed()
        output.write(buffer, 0, count)
    }
}

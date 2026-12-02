package com.example.frogreader.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.pm.PackageInfoCompat
import com.example.frogreader.data.model.GitHubReleaseEntry
import com.example.frogreader.data.model.GitHubUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

internal class DebugLocalUpdateSource(
    private val context: Context,
    private val packages: PackageManager = context.packageManager,
    private val packageName: String = context.packageName,
) : UpdateBackend {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val importedDir by lazy { File(context.noBackupFilesDir, "debug-updates-imported") }
    private val importedApk by lazy { File(importedDir, "imported.apk") }
    private val importedNameFile by lazy { File(importedDir, "imported.name") }

    @Volatile private var simulatedSpeedMbps: Float = 6f
    @Volatile private var localApkName: String? = null
    @Volatile private var cleared: Boolean = false
    private val trackedFilesBySha = ConcurrentHashMap<String, File>()

    override val isDebugMode: Boolean = true
    override val expectedPackageName: String get() = packageName
    override val currentDebugLocalApkName: String? get() = localApkName
    override val currentDebugSimulatedSpeedMbps: Float get() = simulatedSpeedMbps

    @Suppress("DEPRECATION")
    override fun installed(): PackageInfo =
        packages.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    override fun hasValidInstalledSigner(installed: PackageInfo): Boolean =
        installed.signingCertificateSha256() != null

    @Suppress("DEPRECATION")
    override fun verify(file: File, update: GitHubUpdate) {
        val installedInfo = installed()
        val archive = packages.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES,
        )
        if (!canReplaceDebug(installedInfo, archive, update, Build.VERSION.SDK_INT)) {
            throw InvalidUpdate("Debug APK package, version, Android requirement or signer did not match")
        }
    }

    override fun check(etag: String?, installedCode: Long, sdk: Int, now: Long): GitHubReleaseResponse {
        ensureDebugUpdatesDir()
        if (cleared) {
            localApkName = null
            return GitHubReleaseResponse.Changed(etag = null, update = null)
        }
        val installedInfo = runCatching { installed() }.getOrNull()
        val installedVersionName = installedInfo?.versionName.orEmpty()

        val candidate = readImportedCandidate(installedInfo, installedCode, sdk)
            ?: scanDirectoryCandidate(installedInfo, installedCode, sdk)

        if (candidate == null) {
            localApkName = null
            return GitHubReleaseResponse.Changed(etag = null, update = null)
        }

        localApkName = candidate.displayName
        trackedFilesBySha[candidate.update.sha256] = candidate.file
        val enriched = candidate.update.copy(
            releases = buildDebugTimeline(
                target = candidate.update,
                installedCode = installedCode,
                installedVersionName = installedVersionName,
                displayName = candidate.displayName,
            ),
        )
        return GitHubReleaseResponse.Changed(etag = "debug-${enriched.sha256.take(12)}", update = enriched)
    }

    override suspend fun download(update: GitHubUpdate, targetFile: File, onProgress: (Long) -> Unit) {
        val source = trackedFilesBySha[update.sha256]
            ?: update.url.takeIf { it.startsWith("file://") }?.removePrefix("file://")?.let(::File)
            ?: throw InvalidUpdate("Local debug APK source not found")
        if (!source.isFile) throw InvalidUpdate("Local debug APK is no longer available")
        if (source.length() != update.size) throw InvalidUpdate("Local debug APK size changed")

        val speed = simulatedSpeedMbps.coerceAtLeast(0f)
        val bytesPerSecond = if (speed > 0f) {
            (speed * 1024f * 1024f).toLong().coerceAtLeast(64 * 1024L)
        } else {
            0L
        }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        var bytes = 0L
        val startMs = System.nanoTime() / 1_000_000L

        source.inputStream().use { input ->
            targetFile.outputStream().use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    bytes += count
                    if (bytes > update.size) throw InvalidUpdate("Debug APK exceeded expected size")
                    output.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    onProgress(bytes)
                    if (bytesPerSecond > 0L) {
                        val expectedElapsedMs = bytes * 1_000L / bytesPerSecond
                        val actualElapsedMs = (System.nanoTime() / 1_000_000L) - startMs
                        val sleepMs = expectedElapsedMs - actualElapsedMs
                        if (sleepMs > 0L) delay(sleepMs)
                    }
                }
                if (bytes != update.size || digest.digest().toHexString() != update.sha256) {
                    throw InvalidUpdate("Debug APK digest mismatch")
                }
                output.fd.sync()
            }
        }
    }

    override fun createDebugControls(host: DebugUpdateHost): DebugUpdateControls =
        object : DebugUpdateControls {
            override fun scanLocalDirectory() {
                scope.launch {
                    cleared = false
                    importedApk.delete()
                    importedNameFile.delete()
                    ensureDebugUpdatesDir()
                    host.onDebugMetadataChanged(localApkName, simulatedSpeedMbps)
                    host.triggerDebugRefresh()
                }
            }

            override fun importLocalApk(uri: Uri) {
                scope.launch {
                    val imported = importFromUri(uri)
                    if (imported != null) {
                        cleared = false
                        localApkName = imported
                        host.onDebugMetadataChanged(localApkName, simulatedSpeedMbps)
                        host.triggerDebugRefresh()
                    } else {
                        val fallback = buildSampleDebugUpdate(currentInstalledCode(), currentInstalledVersion())
                        host.applySimulatedFailure(UpdateFailure.INVALID, fallback)
                    }
                }
            }

            override fun clearLocalApk() {
                scope.launch {
                    cleared = true
                    localApkName = null
                    importedApk.delete()
                    importedNameFile.delete()
                    trackedFilesBySha.clear()
                    host.onDebugMetadataChanged(null, simulatedSpeedMbps)
                    host.triggerDebugRefresh()
                }
            }

            override fun setSimulatedSpeedMbps(mbps: Float) {
                simulatedSpeedMbps = mbps.coerceAtLeast(0f)
                host.onDebugMetadataChanged(localApkName, simulatedSpeedMbps)
            }

            override fun simulateFailure(failure: UpdateFailure) {
                scope.launch {
                    val fallback = buildSampleDebugUpdate(currentInstalledCode(), currentInstalledVersion())
                    host.applySimulatedFailure(failure, fallback)
                }
            }

            override fun simulateCheckStatus(status: UpdateCheckStatus) {
                scope.launch {
                    val sample = if (status == UpdateCheckStatus.AVAILABLE) {
                        buildSampleDebugUpdate(currentInstalledCode(), currentInstalledVersion())
                    } else {
                        null
                    }
                    host.applySimulatedCheckStatus(status, sample)
                }
            }

            override fun resetAllState() {
                scope.launch {
                    cleared = false
                    simulatedSpeedMbps = 6f
                    importedApk.delete()
                    importedNameFile.delete()
                    trackedFilesBySha.clear()
                    localApkName = null
                    host.onDebugMetadataChanged(null, simulatedSpeedMbps)
                    host.resetAllDebugState()
                }
            }
        }

    private fun currentInstalledCode(): Long =
        runCatching { PackageInfoCompat.getLongVersionCode(installed()) }.getOrDefault(1L)

    private fun currentInstalledVersion(): String =
        runCatching { installed().versionName.orEmpty() }.getOrDefault("")

    private fun ensureDebugUpdatesDir(): File? {
        val dir = context.getExternalFilesDir(DEBUG_UPDATES_DIR)
            ?: File(context.noBackupFilesDir, DEBUG_UPDATES_DIR)
        if (!dir.exists()) runCatching { dir.mkdirs() }
        return dir.takeIf { it.isDirectory }
    }

    private fun importFromUri(uri: Uri): String? = runCatching {
        if (!importedDir.isDirectory && !importedDir.mkdirs()) return null
        val tempFile = File(importedDir, "imported.partial.apk")
        val displayName = resolveDisplayName(uri) ?: "imported-debug.apk"
        context.contentResolver.openInputStream(uri)?.use { input ->
            tempFile.outputStream().use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        } ?: return null
        val archive = parseArchive(tempFile)
        if (archive == null) {
            tempFile.delete()
            return null
        }
        if (importedApk.exists()) importedApk.delete()
        if (!tempFile.renameTo(importedApk)) {
            tempFile.delete()
            return null
        }
        importedNameFile.writeText(displayName)
        displayName
    }.getOrNull()

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf(String::isNotBlank) else null
            } else {
                null
            }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)

    private fun readImportedCandidate(
        installedInfo: PackageInfo?,
        installedCode: Long,
        sdk: Int,
    ): LocalApkCandidate? {
        if (!importedApk.isFile) return null
        val displayName = runCatching { importedNameFile.readText().trim() }.getOrNull()
            ?.takeIf(String::isNotBlank) ?: importedApk.name
        return inspectApk(importedApk, displayName, installedInfo, installedCode, sdk)
    }

    private fun scanDirectoryCandidate(
        installedInfo: PackageInfo?,
        installedCode: Long,
        sdk: Int,
    ): LocalApkCandidate? {
        val dir = ensureDebugUpdatesDir() ?: return null
        val apks = dir.listFiles { file ->
            file.isFile && file.name.endsWith(".apk", ignoreCase = true)
        }.orEmpty()
        return apks
            .mapNotNull { file -> inspectApk(file, file.name, installedInfo, installedCode, sdk) }
            .maxWithOrNull(compareBy<LocalApkCandidate> { it.update.versionCode }.thenBy { it.file.lastModified() })
    }

    @Suppress("DEPRECATION")
    private fun parseArchive(file: File): PackageInfo? =
        packages.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNATURES or PackageManager.GET_SIGNING_CERTIFICATES,
        )

    private fun inspectApk(
        file: File,
        displayName: String,
        installedInfo: PackageInfo?,
        installedCode: Long,
        sdk: Int,
    ): LocalApkCandidate? {
        if (!file.isFile || file.length() <= 0L) return null
        val archive = parseArchive(file) ?: return null
        val app = archive.applicationInfo ?: return null
        val archiveCode = PackageInfoCompat.getLongVersionCode(archive)
        if (archiveCode <= installedCode || app.minSdkVersion > sdk) return null
        if (installedInfo != null) {
            if (archive.packageName != installedInfo.packageName) return null
            val installedCert = installedInfo.signingCertificateSha256()
            val archiveCert = archive.signingCertificateSha256()
            if (installedCert != null && archiveCert != null && installedCert != archiveCert) return null
        }

        val sha256 = sha256Hex(file)
        val versionName = archive.versionName?.trim()?.takeIf(String::isNotEmpty) ?: "Debug $archiveCode"
        val publishedAt = Instant.ofEpochMilli(file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()).toString()
        val prerelease = versionName.contains("beta", ignoreCase = true) ||
            versionName.contains("alpha", ignoreCase = true) ||
            versionName.contains("rc", ignoreCase = true) ||
            versionName.contains("debug", ignoreCase = true)
        val assetId = sha256.take(15).toLong(16).coerceAtLeast(1L)
        val notes = debugTargetReleaseNotes(versionName, archiveCode, displayName)
        val update = GitHubUpdate(
            assetId = assetId,
            versionCode = archiveCode,
            minSdk = app.minSdkVersion,
            title = versionName,
            notes = notes,
            size = file.length(),
            sha256 = sha256,
            url = "file://${file.absolutePath}",
            versionName = versionName,
            publishedAt = publishedAt,
            prerelease = prerelease,
        )
        return LocalApkCandidate(file = file, displayName = displayName, update = update)
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().toHexString()
    }

    private data class LocalApkCandidate(
        val file: File,
        val displayName: String,
        val update: GitHubUpdate,
    )

    companion object {
        const val DEBUG_UPDATES_DIR = "debug-updates"
    }
}

internal fun canReplaceDebug(
    installed: PackageInfo,
    archive: PackageInfo?,
    update: GitHubUpdate,
    sdk: Int,
): Boolean {
    val app = archive?.applicationInfo ?: return false
    val installedSigner = installed.signingCertificateSha256() ?: return false
    val archiveSigner = archive.signingCertificateSha256() ?: return false
    val installedCode = PackageInfoCompat.getLongVersionCode(installed)
    val archiveCode = PackageInfoCompat.getLongVersionCode(archive)
    return installed.packageName.isNotEmpty() &&
        installed.packageName == archive.packageName &&
        installedCode < update.versionCode &&
        archiveCode == update.versionCode &&
        archiveCode > installedCode &&
        app.minSdkVersion <= sdk &&
        installedSigner == archiveSigner
}

internal fun buildDebugTimeline(
    target: GitHubUpdate,
    installedCode: Long,
    installedVersionName: String,
    displayName: String,
): List<GitHubReleaseEntry> {
    val entries = mutableListOf<GitHubReleaseEntry>()
    entries += GitHubReleaseEntry(
        tagName = "debug-${target.versionCode}",
        title = target.versionName.ifBlank { target.title },
        notes = target.notes,
        publishedAt = target.publishedAt,
        prerelease = target.prerelease,
        versionCode = target.versionCode,
        isInstalled = false,
    )
    val gap = (target.versionCode - installedCode - 1L).coerceIn(0L, 2L).toInt()
    for (offset in 1..gap) {
        val intermediateCode = target.versionCode - offset
        entries += GitHubReleaseEntry(
            tagName = "debug-$intermediateCode",
            title = "Debug build $intermediateCode",
            notes = """
                ### Improvements
                - Refined reader chrome and background update handoff (#${110 + offset})
                - Updated changelog timeline spacing for compact displays

                ### Fixed
                - Prevented stale progress indicators after resuming from Android installer
            """.trimIndent(),
            publishedAt = Instant.ofEpochMilli(System.currentTimeMillis() - offset * 86_400_000L).toString(),
            prerelease = true,
            versionCode = intermediateCode,
            isInstalled = false,
        )
    }
    if (installedCode > 0L) {
        entries += GitHubReleaseEntry(
            tagName = "debug-$installedCode",
            title = installedVersionName.ifBlank { "Build $installedCode" },
            notes = """
                ### Highlights
                - Currently installed debug build (code $installedCode)
                - Ready to verify local in-app upgrade from `$displayName`
            """.trimIndent(),
            publishedAt = Instant.ofEpochMilli(System.currentTimeMillis() - (gap + 2) * 86_400_000L).toString(),
            prerelease = true,
            versionCode = installedCode,
            isInstalled = true,
        )
    }
    return entries
}

private fun debugTargetReleaseNotes(versionName: String, versionCode: Long, displayName: String): String = """
    ### Added
    - Expressive in-app updater experience with live wavy transfer progress (#201)
    - Multi-release changelog timeline showing every change since your installed version (#204)
    - Local 2-APK debug update harness loaded from `$displayName` (code $versionCode)

    ### Performance
    - Reduced reader startup overhead when returning from background update downloads (#207)
    - Streamed SHA-256 verification without loading the full APK into memory

    ### Fixed
    - Eliminated reader viewport shifts when update reminders appear (#210)
    - Preserved Android installer confirmation across activity recreations for $versionName
""".trimIndent()

private fun buildSampleDebugUpdate(installedCode: Long, installedVersionName: String): GitHubUpdate {
    val nextCode = installedCode + 1L
    val title = "Debug Preview $nextCode"
    val base = GitHubUpdate(
        assetId = nextCode,
        versionCode = nextCode,
        minSdk = 28,
        title = title,
        notes = debugTargetReleaseNotes(title, nextCode, "sample-preview.apk"),
        size = 24L * 1024 * 1024,
        sha256 = "0".repeat(64),
        url = "file:///sample-preview.apk",
        versionName = title,
        publishedAt = Instant.now().toString(),
        prerelease = true,
    )
    return base.copy(
        releases = buildDebugTimeline(
            target = base,
            installedCode = installedCode,
            installedVersionName = installedVersionName,
            displayName = "sample-preview.apk",
        ),
    )
}

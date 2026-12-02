package com.example.frogreader.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.net.Uri
import com.example.frogreader.data.model.GitHubUpdate
import java.io.File

internal interface DebugUpdateControls {
    fun scanLocalDirectory()
    fun importLocalApk(uri: Uri)
    fun clearLocalApk()
    fun setSimulatedSpeedMbps(mbps: Float)
    fun simulateFailure(failure: UpdateFailure)
    fun simulateCheckStatus(status: UpdateCheckStatus)
    fun resetAllState()
}

internal interface DebugUpdateHost {
    fun onDebugMetadataChanged(localApkName: String?, simulatedSpeedMbps: Float)
    fun triggerDebugRefresh()
    fun applySimulatedCheckStatus(status: UpdateCheckStatus, sampleOffer: GitHubUpdate?)
    fun applySimulatedFailure(failure: UpdateFailure, fallbackOffer: GitHubUpdate)
    fun resetAllDebugState()
}

internal interface UpdateBackend {
    val isDebugMode: Boolean get() = false
    val expectedPackageName: String
    val currentDebugLocalApkName: String? get() = null
    val currentDebugSimulatedSpeedMbps: Float get() = 6f

    fun installed(): PackageInfo
    fun hasValidInstalledSigner(installed: PackageInfo): Boolean
    fun verify(file: File, update: GitHubUpdate)

    fun check(etag: String?, installedCode: Long, sdk: Int, now: Long): GitHubReleaseResponse
    suspend fun download(update: GitHubUpdate, targetFile: File, onProgress: (Long) -> Unit)

    fun createDebugControls(host: DebugUpdateHost): DebugUpdateControls? = null
}

internal class GitHubReleaseUpdateBackend(
    context: Context,
    private val client: GitHubUpdateClient = GitHubUpdateClient(),
    private val verifier: UpdateApkVerifier = UpdateApkVerifier(context.packageManager, context.packageName),
) : UpdateBackend {
    override val isDebugMode: Boolean = false
    override val expectedPackageName: String = UPDATE_PACKAGE

    override fun installed(): PackageInfo = verifier.installed()

    override fun hasValidInstalledSigner(installed: PackageInfo): Boolean = installed.hasProductionSigner()

    override fun verify(file: File, update: GitHubUpdate) = verifier.verify(file, update)

    override fun check(etag: String?, installedCode: Long, sdk: Int, now: Long): GitHubReleaseResponse =
        client.check(etag, installedCode, sdk, now)

    override suspend fun download(update: GitHubUpdate, targetFile: File, onProgress: (Long) -> Unit) =
        client.download(update, targetFile, onProgress)
}

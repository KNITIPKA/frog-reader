package com.example.frogreader.data.importing

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.example.frogreader.data.BookRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The folder scanned last, so that new books in it are one touch away.
 *
 * One folder and no more: every folder kept readable is a permission the user cannot see, and Android limits
 * their number. It belongs to this phone and is not part of a backup.
 */
internal class ScanFolderMemory(
    private val context: Context,
    private val repository: BookRepository,
    private val scope: CoroutineScope,
    /** Waits until nothing is being added: the files of the folder before may still be on their way in. */
    private val idle: suspend () -> Unit,
) {
    private val _folder = MutableStateFlow<Uri?>(null)

    /** Null when nothing was scanned yet, or the folder can no longer be read. */
    val folder: StateFlow<Uri?> = _folder.asStateFlow()

    /** The user may have taken the permission back in the meantime. */
    fun refresh() = scope.launch(Dispatchers.IO) { _folder.value = readable() }

    fun remember(treeUri: Uri) = scope.launch(Dispatchers.IO) {
        val before = stored(context)
        repository.keepFolderReadable(treeUri)
        prefs(context).edit { putString(FOLDER, treeUri.toString()) }
        _folder.value = readable()
        if (before != treeUri.toString()) {
            idle()
            repository.releaseFolderReadGrantIfUnused(before)
        }
    }

    /** The folder was deleted, or its card was taken out. */
    fun forget(treeUri: Uri) = scope.launch(Dispatchers.IO) {
        if (stored(context) != treeUri.toString()) return@launch
        prefs(context).edit { remove(FOLDER) }
        _folder.value = null
        repository.releaseFolderReadGrantIfUnused(treeUri.toString())
    }

    private fun readable(): Uri? = stored(context)?.let { folder ->
        runCatching {
            context.contentResolver.persistedUriPermissions.firstOrNull { it.isReadPermission && it.uri.toString() == folder }?.uri
        }.getOrNull()
    }

    companion object {
        private const val FOLDER = "last_scanned"

        private fun prefs(context: Context) = context.getSharedPreferences("frogreader_scan", Context.MODE_PRIVATE)

        private fun stored(context: Context): String? = prefs(context).getString(FOLDER, null)

        fun isKept(context: Context, treeUri: String): Boolean = runCatching { stored(context) == treeUri }.getOrDefault(false)
    }
}

package com.example.frogreader.data.importing

import android.net.Uri
import android.util.Log
import com.example.frogreader.data.BookRepository
import com.example.frogreader.data.DuplicateMatch
import com.example.frogreader.data.ImportMode
import com.example.frogreader.data.ImportShelfDestination
import com.example.frogreader.data.StagedImport
import com.example.frogreader.data.model.MarkdownBundleOrigin
import com.example.frogreader.data.normalizeForMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One thing to add: a file, or a folder of notes that becomes one book. */
internal class ImportItem(
    val source: ImportSource,
    /** What to call it while it is read. Null when only the provider knows. */
    val name: String? = null,
    /** Chosen by "Select all" before it was read: if the library turns out to have it, it is left alone. */
    val onlyIfNew: Boolean = false,
)

internal sealed interface ImportSource {
    data class File(val uri: Uri, /** Which book of an archive with several. */ val inside: String? = null) : ImportSource

    data class Folder(
        val treeUri: Uri,
        val documentId: String,
        val title: String,
        val origin: MarkdownBundleOrigin,
        val includePdfs: Boolean,
        /** The book made from this same folder before. It is brought up to date without a question. */
        val updates: String? = null,
        /** Whether it goes to the chosen folder of the library with the rest. */
        val shelved: Boolean = true,
    ) : ImportSource
}

/** How far the adding has got. */
data class ImportState(
    val done: Int,
    val total: Int,
    val name: String?,
    /** A folder of notes is being packed into one book, which can take a while. */
    val packing: Boolean = false,
) {
    /** One book has no steps to count. */
    val fraction: Float? get() = if (total > 1) done.toFloat() / total else null
}

/** What the library is told when a run is over. */
sealed interface ImportReport {
    data class Added(val title: String) : ImportReport
    data class Replaced(val title: String) : ImportReport
    data class Returned(val title: String) : ImportReport
    data class Failed(val failure: ImportFailure) : ImportReport
    data class Many(
        val added: Int,
        val failures: List<ImportFailure> = emptyList(),
        /** Left alone, because the library already has them. */
        val known: Int = 0,
    ) : ImportReport
}

/** Books that have just been added, for the library to bring in. */
data class Arrival(val ids: Set<String>, /** Looked at and accepted by itself: the library goes to it. */ val single: Boolean)

/**
 * Every book enters the library through here: a picked file, several of them, a scanned folder, another app.
 *
 * It lives as long as the app does. Leaving a page, turning the phone or opening a book does not stop it;
 * only [stop] does, and what was added before that stays.
 *
 * There are two lanes. A file picked by itself is shown and asked about at once, and must not wait behind
 * a folder of two hundred. Everything runs on the dispatcher of [scope], which has to be a single thread.
 */
internal class ImportQueue(
    private val repository: BookRepository,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Request(val items: List<ImportItem>, val destination: ImportShelfDestination?)

    private val offers = ImportOffer()
    private val single = Lane { showAndAdd(it) }
    private val batch = Lane { addAll(it) }

    /** Null while nothing is being added. */
    val state: StateFlow<ImportState?> = combine(single.state, batch.state) { one, many -> many ?: one }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The book waiting to be looked at before it is kept. */
    val offered: StateFlow<StagedImport?> = offers.current

    /** The book waiting for an answer, because the library seems to have it. */
    val conflict: StateFlow<ImportConflict?> =
        combine(single.conflicts.current, batch.conflicts.current) { one, many -> one ?: many }
            .stateIn(scope, SharingStarted.Eagerly, null)

    private val _reports = Channel<ImportReport>(Channel.UNLIMITED)
    val reports: Flow<ImportReport> = _reports.receiveAsFlow()

    private val _problems = Channel<ImportFailure>(Channel.UNLIMITED)

    /** A file the user has just opened, and is waiting for, that did not become a book. */
    val problems: Flow<ImportFailure> = _problems.receiveAsFlow()

    private val _arrival = MutableStateFlow<Arrival?>(null)
    val arrival: StateFlow<Arrival?> = _arrival.asStateFlow()

    /** Questions about a folder wait for the library to be on screen: they must not lie over a book being read. */
    val mayAsk = MutableStateFlow(false)

    /** A single file. It is offered first, and added only when the user says so. */
    fun offer(uri: Uri) = single.add(Request(listOf(ImportItem(ImportSource.File(uri))), destination = null))

    /** Adds everything in [items] without showing each one. */
    fun add(items: List<ImportItem>, destination: ImportShelfDestination? = null) {
        if (items.isNotEmpty()) batch.add(Request(items, destination))
    }

    fun addFiles(uris: List<Uri>) = when (uris.size) {
        0 -> Unit
        1 -> offer(uris.single())
        else -> add(uris.map { ImportItem(ImportSource.File(it)) })
    }

    fun answerOffer(add: Boolean) = offers.answer(add)

    fun answerConflict(choice: ConflictChoice, applyToRest: Boolean = false) {
        val asking = if (single.conflicts.current.value != null) single else batch
        asking.conflicts.answer(choice, applyToRest)
    }

    /** Gives up on what is still ahead. Books already added stay. */
    fun stop() {
        if (batch.state.value != null) batch.stop() else single.stop()
    }

    fun consumeArrival(ids: Set<String>) = _arrival.update { waiting ->
        waiting?.copy(ids = waiting.ids - ids)?.takeIf { it.ids.isNotEmpty() }
    }

    private inner class Lane(private val run: suspend Lane.(Request) -> Unit) {
        val conflicts = ConflictPrompt()
        val state = MutableStateFlow<ImportState?>(null)
        private val waiting = ArrayDeque<Request>()
        private var job: Job? = null

        fun add(request: Request) {
            waiting += request
            state.update {
                if (it == null) ImportState(0, request.items.size, null) else it.copy(total = it.total + request.items.size)
            }
            if (job?.isActive != true) job = scope.launch { runWaiting() }
        }

        /** What is added right after this waits for the stopped run to put its things away. */
        fun stop() {
            waiting.clear()
            val stopped = job ?: return
            stopped.cancel()
            job = scope.launch {
                stopped.join()
                state.value = waiting.sumOf { it.items.size }.takeIf { it > 0 }?.let { ImportState(0, it, null) }
                runWaiting()
            }
        }

        private suspend fun runWaiting() {
            try {
                while (true) {
                    val request = waiting.removeFirstOrNull() ?: break
                    try {
                        run(request)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Throwable) {
                        // Whatever was not foreseen costs this request, not the app and not the next one.
                        Log.e("ImportQueue", "Adding books failed", error)
                    }
                }
            } finally {
                state.value = null
            }
        }

        private var current: ImportItem? = null

        fun reading(item: ImportItem) {
            current = item
            state.update { it?.copy(name = item.name, packing = item.source is ImportSource.Folder) }
        }

        /** The provider has told the name, if that file is still the one being read. */
        fun named(item: ImportItem, name: String) {
            if (current === item) state.update { it?.copy(name = name) }
        }

        /** An archive turned out to hold more than one book. */
        fun grew(count: Int) = state.update { it?.copy(total = it.total + count) }

        fun settled(count: Int = 1) = state.update { it?.copy(done = (it.done + count).coerceAtMost(it.total)) }
    }

    // ------------------------------------------------------------- one book

    private suspend fun Lane.showAndAdd(request: Request) {
        var staged: StagedImport? = null
        try {
            val item = request.items.single()
            reading(item)
            nameOf(item)?.let { named(item, it) }
            val inside = unpacked(item)
            // Several books cannot be looked at one by one: they are added like several picked files.
            if (inside.size > 1) return this@ImportQueue.add(inside)
            val book = stage(item).also { staged = it }
            val duplicate = book.duplicateOf
            // While the user looks at the book, the slowest part of adding it gets done. A cover that cannot
            // be shrunk ahead is dealt with when the book is added.
            val mode = coroutineScope {
                val cover = launch { runCatching { repository.prepareCover(book) } }
                val answer = when {
                    duplicate == null -> ImportMode.New.takeIf { offers.ask(book) }
                    else -> ask(book, remaining = 0)
                }
                if (answer == null) cover.cancel()
                answer
            } ?: return
            val report = commit(book, mode, destination = null).first
            staged = null
            _reports.trySend(report)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            _problems.trySend(failureOf(request.items.single(), error))
        } finally {
            staged?.let { withContext(NonCancellable) { repository.discardImport(it) } }
            conflicts.reset()
            settled()
        }
    }

    // ----------------------------------------------------------- many books

    private suspend fun Lane.addAll(request: Request) {
        val items = request.items.flatMap { unpacked(it) }
        grew(items.size - request.items.size)
        val run = Run(this, Request(items, request.destination))
        try {
            run.addNewOnes()
            run.askAboutTheRest()
        } finally {
            withContext(NonCancellable) { run.held.toList().forEach { repository.discardImport(it) } }
            conflicts.reset()
            run.report(alone = items.size == 1)?.let(_reports::trySend)
        }
    }

    private class Later(val item: ImportItem, val staged: StagedImport?)

    private inner class Run(private val lane: Lane, private val request: Request) {
        /** Files of ours lying in staging. Whatever is left here at the end is thrown away. */
        val held = LinkedHashSet<StagedImport>()
        private var destination = request.destination
        private val group = ArrayList<Pair<ImportItem, StagedImport>>()
        private var groupSince = 0L
        private val later = ArrayList<Later>()
        /** Files are read two at a time, so they fail in any order. They are told in the order they were picked. */
        private val failed = LinkedHashMap<ImportItem, ImportFailure>()
        private val failures get() = request.items.mapNotNull(failed::get)
        private var added = 0
        private var known = 0
        /** Each group lies below the one before: nothing that is already on the shelf has to make way again. */
        private var nextAt = now()
        private var last: ImportReport? = null

        fun report(alone: Boolean): ImportReport? = when {
            alone && failures.isNotEmpty() -> ImportReport.Failed(failures.single())
            alone && last != null -> last
            added == 0 && known == 0 && failures.isEmpty() -> null
            else -> ImportReport.Many(added, failures, known)
        }

        /** Files are read a couple at a time, and written in the order they were picked. */
        suspend fun addNewOnes() = coroutineScope {
            val reading = ArrayDeque<Pair<ImportItem, Deferred<StagedImport?>>>()
            val ahead = request.items.iterator()
            while (true) {
                while (reading.size < READ_AT_ONCE && ahead.hasNext()) {
                    val item = ahead.next()
                    reading += item to async { read(item) }
                }
                val (item, job) = reading.firstOrNull() ?: break
                lane.reading(item)
                if (item.name == null) launch { nameOf(item)?.let { lane.named(item, it) } }
                if (group.isNotEmpty() && !job.isCompleted) {
                    // Books that are ready do not wait long for a slow one behind them.
                    val left = groupSince + GROUP_MILLIS - now()
                    if (left <= 0 || withTimeoutOrNull(left) { job.join() } == null) flush()
                }
                val staged = job.await()
                reading.removeFirst()
                if (staged == null) lane.settled() else try {
                    settle(item, staged)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    discard(staged)
                    fail(item, error)
                }
            }
            flush()
        }

        private suspend fun read(item: ImportItem): StagedImport? = try {
            stage(item).also {
                held += it
                repository.prepareCover(it)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failed[item] = failureOf(item, error)
            null
        }

        private suspend fun settle(item: ImportItem, staged: StagedImport) {
            // The same book twice in one folder: the second has to meet the first in the library.
            if (group.any { (_, other) -> staged.looksLike(other) }) flush()
            repository.recheckDuplicate(staged)
            val duplicate = staged.duplicateOf
            if (duplicate == null) {
                if (item.shelved) {
                    if (group.isEmpty()) groupSince = now()
                    group += item to staged
                    if (group.size >= GROUP_BOOKS) flush()
                } else {
                    flush()
                    write(item, staged, ImportMode.New)
                }
                return
            }
            flush()
            val sameFile = duplicate.match == DuplicateMatch.SAME_FILE
            when {
                // The very same file simply comes back: nothing can go wrong, so there is nothing to ask.
                duplicate.book.archived && sameFile -> write(item, staged, ImportMode.Replace(duplicate.book.id))
                (item.source as? ImportSource.Folder)?.updates == duplicate.book.id ->
                    write(item, staged, ImportMode.Replace(duplicate.book.id))
                item.onlyIfNew && !duplicate.book.archived -> {
                    discard(staged)
                    known++
                    lane.settled()
                }
                sameFile && item.shelved && moveToFolder(item, staged) -> Unit
                else -> {
                    // A question holds a copy of the book. A few may wait like that, a hundred may not.
                    val keep = later.count { it.staged != null } < KEPT_FOR_LATER
                    if (!keep) discard(staged)
                    later += Later(item, staged.takeIf { keep })
                }
            }
        }

        /** The library has this very file: with a folder chosen, the book goes there, and nothing is copied. */
        private suspend fun moveToFolder(item: ImportItem, staged: StagedImport): Boolean {
            val target = target() ?: return false
            return try {
                val shelf = withContext(NonCancellable) { repository.putIdenticalImportOnShelf(staged, target) } ?: return false
                destination = shelf
                discard(staged)
                added++
                last = ImportReport.Added(staged.title)
                lane.settled()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                discard(staged)
                fail(item, error)
                true
            }
        }

        suspend fun askAboutTheRest() {
            later.forEachIndexed { index, waiting ->
                lane.reading(waiting.item)
                mayAsk.first { it }
                val staged = waiting.staged?.takeIf { it.file.exists() } ?: read(waiting.item)
                if (staged == null) {
                    lane.settled()
                    return@forEachIndexed
                }
                repository.recheckDuplicate(staged)
                val mode = if (staged.duplicateOf == null) ImportMode.New else try {
                    lane.ask(staged, remaining = later.size - index - 1)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    failed[waiting.item] = failureOf(waiting.item, error)
                    null
                }
                if (mode == null) {
                    discard(staged)
                    lane.settled()
                } else {
                    write(waiting.item, staged, mode)
                }
            }
        }

        private suspend fun write(item: ImportItem, staged: StagedImport, mode: ImportMode) {
            try {
                val (report, shelf) = commit(staged, mode, if (item.shelved) target() else null, alone = request.items.size == 1)
                if (shelf != null) destination = shelf
                rememberFolder(item)
                added++
                last = report
                held -= staged
                lane.settled()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                discard(staged)
                fail(item, error)
            }
        }

        private suspend fun flush() {
            if (group.isEmpty()) return
            val books = group.toList()
            group.clear()
            // Once started it is written to the end, and known to be: Stop must not lose count of a book.
            withContext(NonCancellable) {
                val result = repository.commitNewBooks(books.map { it.second }, target(), nextAt)
                nextAt -= books.size
                result.shelf?.let { destination = it }
                val ids = LinkedHashSet<String>()
                result.books.forEachIndexed { index, outcome ->
                    val (item, staged) = books[index]
                    outcome.onSuccess { book ->
                        ids += book.id
                        added++
                        last = ImportReport.Added(book.title)
                        rememberFolder(item)
                        held -= staged
                    }.onFailure { error ->
                        failed[item] = failureOf(item, error)
                        discard(staged)
                    }
                }
                arrived(ids, alone = request.items.size == 1)
                lane.settled(books.size)
            }
        }

        /** The chosen folder, or the library itself when that folder was deleted in the meantime. */
        private fun target(): ImportShelfDestination? = destination.takeUnless { chosen ->
            chosen is ImportShelfDestination.Existing && repository.shelves.value.none { it.id == chosen.shelfId }
        }

        private fun rememberFolder(item: ImportItem) {
            (item.source as? ImportSource.Folder)?.let { repository.keepFolderReadable(it.treeUri) }
        }

        private suspend fun discard(staged: StagedImport) = withContext(NonCancellable) {
            held -= staged
            repository.discardImport(staged)
        }

        private suspend fun fail(item: ImportItem, error: Throwable) {
            failed[item] = failureOf(item, error)
            lane.settled()
        }
    }

    // --------------------------------------------------------------- shared

    private suspend fun nameOf(item: ImportItem): String? = item.name
        ?: (item.source as? ImportSource.File)?.let { withContext(Dispatchers.IO) { repository.displayNameFor(it.uri) } }

    /** The books of an archive with several of them, or just [item]. */
    private suspend fun unpacked(item: ImportItem): List<ImportItem> {
        val source = item.source as? ImportSource.File ?: return listOf(item)
        val name = runCatching { nameOf(item) }.getOrNull().orEmpty()
        if (!name.endsWith(".zip", ignoreCase = true)) return listOf(item)
        return repository.booksInside(source.uri).map {
            ImportItem(source.copy(inside = it), it.substringAfterLast('/'), item.onlyIfNew)
        }.ifEmpty { listOf(item) }
    }

    private suspend fun stage(item: ImportItem): StagedImport = when (val source = item.source) {
        is ImportSource.File ->
            if (source.inside != null) repository.stageImport(source.uri, source.inside) else repository.stageImport(source.uri)
        is ImportSource.Folder -> repository.stageMarkdownFolder(
            treeUri = source.treeUri,
            folderDocId = source.documentId,
            folderName = source.title,
            origin = source.origin,
            includePdfs = source.includePdfs,
        ).staged
    }

    /** Null when the user wants nothing done with it. */
    private suspend fun Lane.ask(staged: StagedImport, remaining: Int): ImportMode? {
        val duplicate = checkNotNull(staged.duplicateOf)
        return when (conflicts.ask(repository.conflictFor(staged, duplicate, remaining))) {
            ConflictChoice.CANCEL -> null
            ConflictChoice.CLONE -> ImportMode.Clone
            ConflictChoice.REPLACE -> ImportMode.Replace(duplicate.book.id)
        }
    }

    private suspend fun commit(
        staged: StagedImport,
        mode: ImportMode,
        destination: ImportShelfDestination?,
        alone: Boolean = true,
    ): Pair<ImportReport, ImportShelfDestination?> = withContext(NonCancellable) {
        val wasRemoved = staged.duplicateOf?.book?.archived == true
        val (book, shelf) = repository.commitImport(staged, mode, destination)
        arrived(setOf(book.id), alone)
        when {
            mode !is ImportMode.Replace -> ImportReport.Added(book.title)
            wasRemoved -> ImportReport.Returned(book.title)
            else -> ImportReport.Replaced(book.title)
        } to shelf
    }

    private fun arrived(ids: Set<String>, alone: Boolean) {
        if (ids.isEmpty()) return
        _arrival.update { waiting ->
            if (waiting == null) Arrival(ids, alone) else Arrival(waiting.ids + ids, single = false)
        }
    }

    private suspend fun failureOf(item: ImportItem, error: Throwable): ImportFailure =
        ImportFailure(runCatching { nameOf(item) }.getOrNull().orEmpty(), ImportFailure.reasonOf(error))

    private val ImportItem.shelved: Boolean get() = (source as? ImportSource.Folder)?.shelved != false

    private fun StagedImport.looksLike(other: StagedImport): Boolean =
        contentHash == other.contentHash || normalizeForMatch(title) == normalizeForMatch(other.title)

    private companion object {
        const val READ_AT_ONCE = 2
        const val GROUP_BOOKS = 8
        const val GROUP_MILLIS = 400L
        const val KEPT_FOR_LATER = 3
    }
}

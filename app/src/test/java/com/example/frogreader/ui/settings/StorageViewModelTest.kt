package com.example.frogreader.ui.settings

import com.example.frogreader.data.StorageBreakdown
import com.example.frogreader.data.StorageClearResult
import com.example.frogreader.data.StorageOptimizationOpportunity
import com.example.frogreader.data.StorageOptimizationResult
import com.example.frogreader.data.StorageSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val initialSnapshot = StorageSnapshot(
        breakdown = StorageBreakdown(
            booksBytes = 120_000_000L,
            booksCount = 12,
            coversBytes = 12_000_000L,
            coversCount = 12,
            fontsBytes = 3_000_000L,
            fontsCount = 2,
            readerCacheBytes = 42_000_000L,
            databaseBytes = 1_500_000L,
        ),
        optimization = StorageOptimizationOpportunity(
            plainFb2Count = 3,
            plainFb2Bytes = 18_000_000L,
            oversizedCoverCount = 5,
            oversizedCoverBytes = 6_000_000L,
        ),
    )

    private class FakeStorageOperations(
        var measureBlock: suspend () -> StorageSnapshot = { StorageSnapshot() },
        var clearCacheBlock: suspend () -> StorageClearResult = {
            StorageClearResult(freedBytes = 0L, snapshot = StorageSnapshot())
        },
        var optimizeBlock: suspend (onProgress: (Int, Int) -> Unit) -> StorageOptimizationResult = {
            StorageOptimizationResult(
                fb2Compressed = 0,
                coversOptimized = 0,
                freedBytes = 0L,
                snapshot = StorageSnapshot(),
            )
        },
    ) : StorageOperations {
        var measureCalls = 0
        var clearCalls = 0
        var optimizeCalls = 0

        override suspend fun measure(): StorageSnapshot {
            measureCalls++
            return measureBlock()
        }

        override suspend fun clearReaderCache(): StorageClearResult {
            clearCalls++
            return clearCacheBlock()
        }

        override suspend fun optimizeExistingLibrary(
            onProgress: (done: Int, total: Int) -> Unit,
        ): StorageOptimizationResult {
            optimizeCalls++
            return optimizeBlock(onProgress)
        }
    }

    @Test
    fun `initial refresh loads storage snapshot and clears measuring flag`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<StorageSnapshot>()
        val ops = FakeStorageOperations(measureBlock = { gate.await() })
        val vm = StorageViewModel(ops)

        vm.refresh()
        testDispatcher.scheduler.runCurrent()

        assertTrue(vm.uiState.value.isMeasuring)
        assertNull(vm.uiState.value.snapshot)

        // Duplicate refresh while already measuring is ignored.
        vm.refresh()
        assertEquals(1, ops.measureCalls)

        gate.complete(initialSnapshot)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isMeasuring)
        assertNull(vm.uiState.value.loadError)
        assertEquals(initialSnapshot, vm.uiState.value.snapshot)
    }

    @Test
    fun `clear reader cache updates snapshot and emits freed bytes event`() = runTest(testDispatcher) {
        val clearedSnapshot = initialSnapshot.copy(
            breakdown = initialSnapshot.breakdown.copy(readerCacheBytes = 0L),
        )
        val clearGate = CompletableDeferred<StorageClearResult>()
        val ops = FakeStorageOperations(
            measureBlock = { initialSnapshot },
            clearCacheBlock = { clearGate.await() },
        )
        val vm = StorageViewModel(ops)
        vm.refresh()
        advanceUntilIdle()

        vm.clearReaderCache()
        testDispatcher.scheduler.runCurrent()

        assertEquals(StorageOperation.ClearingCache, vm.uiState.value.activeOperation)
        assertTrue(vm.uiState.value.isBusy)

        clearGate.complete(StorageClearResult(freedBytes = 42_000_000L, snapshot = clearedSnapshot))
        advanceUntilIdle()

        assertEquals(StorageOperation.Idle, vm.uiState.value.activeOperation)
        assertFalse(vm.uiState.value.isBusy)
        assertEquals(0L, vm.uiState.value.snapshot?.breakdown?.readerCacheBytes)

        val event = vm.events.first()
        assertEquals(StorageEvent.CacheCleared(freedBytes = 42_000_000L), event)
    }

    @Test
    fun `optimize library reports live progress and emits completion event`() = runTest(testDispatcher) {
        val optimizedSnapshot = initialSnapshot.copy(
            breakdown = initialSnapshot.breakdown.copy(
                booksBytes = 106_000_000L,
                coversBytes = 7_000_000L,
            ),
            optimization = StorageOptimizationOpportunity(),
        )
        val step1Gate = CompletableDeferred<Unit>()
        val finishGate = CompletableDeferred<Unit>()
        val ops = FakeStorageOperations(
            measureBlock = { initialSnapshot },
            optimizeBlock = { onProgress ->
                onProgress(1, 8)
                step1Gate.await()
                onProgress(5, 8)
                finishGate.await()
                onProgress(8, 8)
                StorageOptimizationResult(
                    fb2Compressed = 3,
                    coversOptimized = 5,
                    freedBytes = 19_000_000L,
                    snapshot = optimizedSnapshot,
                )
            },
        )
        val vm = StorageViewModel(ops)
        vm.refresh()
        advanceUntilIdle()

        vm.optimizeExistingLibrary()
        testDispatcher.scheduler.runCurrent()

        assertEquals(StorageOperation.Optimizing(done = 1, total = 8), vm.uiState.value.activeOperation)
        assertTrue(vm.uiState.value.isBusy)

        step1Gate.complete(Unit)
        testDispatcher.scheduler.runCurrent()
        assertEquals(StorageOperation.Optimizing(done = 5, total = 8), vm.uiState.value.activeOperation)

        finishGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(StorageOperation.Idle, vm.uiState.value.activeOperation)
        assertFalse(vm.uiState.value.isBusy)
        assertEquals(optimizedSnapshot, vm.uiState.value.snapshot)
        assertFalse(vm.uiState.value.snapshot?.optimization?.hasWork ?: true)

        val event = vm.events.first()
        assertEquals(
            StorageEvent.LibraryOptimized(
                fb2Compressed = 3,
                coversOptimized = 5,
                freedBytes = 19_000_000L,
            ),
            event,
        )
    }

    @Test
    fun `guards against concurrent clear, optimize, and refresh operations`() = runTest(testDispatcher) {
        val optimizeGate = CompletableDeferred<StorageOptimizationResult>()
        val ops = FakeStorageOperations(
            measureBlock = { initialSnapshot },
            optimizeBlock = { optimizeGate.await() },
        )
        val vm = StorageViewModel(ops)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, ops.measureCalls)

        vm.optimizeExistingLibrary()
        testDispatcher.scheduler.runCurrent()

        // Concurrent calls while optimizing must be ignored.
        vm.optimizeExistingLibrary()
        vm.clearReaderCache()
        vm.refresh()
        testDispatcher.scheduler.runCurrent()

        assertEquals(1, ops.optimizeCalls)
        assertEquals(0, ops.clearCalls)
        assertEquals(1, ops.measureCalls)

        optimizeGate.complete(
            StorageOptimizationResult(
                fb2Compressed = 1,
                coversOptimized = 0,
                freedBytes = 2_000_000L,
                snapshot = initialSnapshot,
            ),
        )
        advanceUntilIdle()

        assertEquals(StorageOperation.Idle, vm.uiState.value.activeOperation)
        // Operations are allowed again after completion.
        vm.clearReaderCache()
        advanceUntilIdle()
        assertEquals(1, ops.clearCalls)
    }

    @Test
    fun `refresh and operation failures surface readable errors without sticking busy`() = runTest(testDispatcher) {
        val ops = FakeStorageOperations(
            measureBlock = { throw IllegalStateException("disk unavailable") },
            clearCacheBlock = { throw RuntimeException("cache locked") },
        )
        val vm = StorageViewModel(ops)

        vm.refresh()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isMeasuring)
        assertEquals("disk unavailable", vm.uiState.value.loadError)

        val events = mutableListOf<StorageEvent>()
        val collector = launch { vm.events.collect { events.add(it) } }

        vm.clearReaderCache()
        advanceUntilIdle()

        assertEquals(StorageOperation.Idle, vm.uiState.value.activeOperation)
        assertFalse(vm.uiState.value.isBusy)
        assertEquals(
            listOf(StorageEvent.OperationFailed(StorageFailureAction.CLEAR_CACHE, "cache locked")),
            events,
        )
        collector.cancel()
    }

    @Test
    fun `segment fraction math handles empty, single, and tiny categories cleanly`() {
        val empty = computeStorageSegmentFractions(StorageBreakdown())
        assertTrue(empty.all { it.fraction == 0f })

        val single = computeStorageSegmentFractions(StorageBreakdown(booksBytes = 50_000_000L))
        val booksOnly = single.first { it.category == StorageCategory.BOOKS }
        assertEquals(1f, booksOnly.fraction, 0.0001f)
        assertTrue(single.filter { it.category != StorageCategory.BOOKS }.all { it.fraction == 0f })

        val skewed = computeStorageSegmentFractions(
            StorageBreakdown(
                booksBytes = 500_000_000L,
                databaseBytes = 10_000L,
                readerCacheBytes = 1_000_000L,
            ),
        )
        val dbFraction = skewed.first { it.category == StorageCategory.DATA }.fraction
        assertTrue("Tiny non-zero DB slice should remain visible", dbFraction >= 0.03f)
        val totalFraction = skewed.sumOf { it.fraction.toDouble() }.toFloat()
        assertEquals(1f, totalFraction, 0.001f)
        assertNotNull(skewed.firstOrNull { it.category == StorageCategory.FONTS && it.fraction == 0f })
    }

    @Test
    fun `category usage and segment fractions sort from largest to smallest`() {
        val breakdown = StorageBreakdown(
            booksBytes = 14_000_000L,
            coversBytes = 223_000L,
            fontsBytes = 0L,
            readerCacheBytes = 12_000_000L,
            databaseBytes = 4_300_000L,
        )
        val expectedOrder = listOf(
            StorageCategory.BOOKS,
            StorageCategory.CACHE,
            StorageCategory.DATA,
            StorageCategory.COVERS,
            StorageCategory.FONTS,
        )

        assertEquals(expectedOrder, orderedStorageCategoryUsage(breakdown).map { it.category })
        assertEquals(expectedOrder, computeStorageSegmentFractions(breakdown).map { it.category })
    }
}

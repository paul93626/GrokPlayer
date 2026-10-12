package com.grokplayer.ui.library

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun emptyResultsAreCachedAcrossRepeatedToggles() = runTest(dispatcher) {
        var indexed = 0; var hidden = 0
        val model = LibraryViewModel({ indexed++; emptyList() }, { hidden++; emptyList() })
        model.load(true, true, true); advanceUntilIdle()
        repeat(20) { model.load(true, false, true); model.load(true, true, true) }
        advanceUntilIdle()
        assertEquals(1, indexed); assertEquals(1, hidden)
        assertFalse(model.state.value.loading)
    }

    @Test fun offDoesNotWaitForBlockedHiddenScan() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var indexed = 0; var hidden = 0
        val model = LibraryViewModel({ indexed++; emptyList() }, { hidden++; gate.await(); emptyList() })
        model.load(true, true, true); runCurrent()
        assertTrue(model.state.value.loading)
        model.load(true, false, true)
        assertFalse(model.state.value.loading)
        gate.complete(Unit); advanceUntilIdle()
        assertEquals(1, indexed); assertEquals(1, hidden)
        model.load(true, true, true); advanceUntilIdle()
        assertEquals(2, hidden)
    }

    @Test fun explicitRefreshReloadsBothSources() = runTest(dispatcher) {
        var indexed = 0; var hidden = 0
        val model = LibraryViewModel({ indexed++; emptyList() }, { hidden++; emptyList() })
        model.load(true, true, true); advanceUntilIdle()
        model.invalidate(); model.load(true, true, true); advanceUntilIdle()
        assertEquals(2, indexed); assertEquals(2, hidden)
    }

    @Test fun revokedHiddenAccessDropsCacheAndRegrantRescans() = runTest(dispatcher) {
        var hidden = 0
        val model = LibraryViewModel({ emptyList() }, { hidden++; emptyList() })
        model.load(true, true, true); advanceUntilIdle()
        model.load(true, true, false); advanceUntilIdle()
        assertEquals(1, hidden); assertFalse(model.state.value.loading)
        model.load(true, true, true); advanceUntilIdle()
        assertEquals(2, hidden)
    }

    @Test fun lateCancelledResultCannotRefillHiddenCache() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var hidden = 0
        val model = LibraryViewModel({ emptyList() }, {
            hidden++
            if (hidden == 1) withContext(NonCancellable) { gate.await() }
            emptyList()
        })
        model.load(true, true, true); runCurrent()
        model.load(true, false, true); gate.complete(Unit); advanceUntilIdle()
        assertFalse(model.state.value.loading)
        model.load(true, true, true); advanceUntilIdle()
        assertEquals(2, hidden)
    }

    @Test fun deniedMediaAccessClearsCacheAndRequiresReload() = runTest(dispatcher) {
        var indexed = 0
        val model = LibraryViewModel({ indexed++; emptyList() }, { emptyList() })
        model.load(true, false, true); advanceUntilIdle()
        model.load(false, false, true)
        assertTrue(model.state.value.blocked)
        model.load(true, false, true); advanceUntilIdle()
        assertEquals(2, indexed); assertFalse(model.state.value.blocked)
    }

    @Test fun leavingLibraryCancelsScanAndAllowsRetry() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var hidden = 0
        val model = LibraryViewModel({ emptyList() }, { hidden++; gate.await(); emptyList() })
        model.load(true, true, true); runCurrent()
        model.stopLoading(); assertFalse(model.state.value.loading)
        gate.complete(Unit); advanceUntilIdle()
        model.load(true, true, true); advanceUntilIdle()
        assertEquals(2, hidden)
    }
}

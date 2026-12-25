package com.naofunyan.bookcover.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * In-process reactive signal emitted by Quick Settings tiles and [SyncTrampolineActivity]
 * so an already-open [com.naofunyan.bookcover.BookCoverApp] reflects external Privacy Mode
 * toggles and headless sync completions immediately without waiting for Activity onResume().
 */
object ExternalSyncStateSignal {
    data class Snapshot(
        val seq: Long = 0L,
        val isPrivacySyncing: Boolean = false
    )

    private val _events = MutableStateFlow(Snapshot())
    val events: StateFlow<Snapshot> = _events.asStateFlow()

    fun notifyChanged(isPrivacySyncing: Boolean = false) {
        _events.update { current ->
            Snapshot(
                seq = current.seq + 1L,
                isPrivacySyncing = isPrivacySyncing
            )
        }
    }
}

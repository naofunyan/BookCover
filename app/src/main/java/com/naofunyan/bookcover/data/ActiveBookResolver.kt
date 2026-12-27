package com.naofunyan.bookcover.data

import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.service.ForegroundReaderDetector
import com.naofunyan.bookcover.storage.StorageAccessor
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class ActiveBookResolution(
    val result: BookQueryResult,
    val queriedBySourceId: Map<String, BookQueryResult>
)

class ActiveBookResolver(
    private val sources: List<ReaderSource>,
    private val syncPreferences: SyncPreferences,
    private val foregroundDetector: ForegroundReaderDetector,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val foregroundRecencyWindowMillis: Long = DEFAULT_FOREGROUND_RECENCY_WINDOW_MS,
    private val observedForegroundRecencyWindowMillis: Long = DEFAULT_OBSERVED_FOREGROUND_RECENCY_WINDOW_MS,
    private val noEnabledSourcesNoteProvider: () -> String = { "No reading apps are enabled." },
    private val queryErrorFallbackProvider: () -> String = { "Reader source query failed." }
) {

    companion object {
        const val DEFAULT_FOREGROUND_RECENCY_WINDOW_MS = 30L * 60L * 1000L
        const val DEFAULT_OBSERVED_FOREGROUND_RECENCY_WINDOW_MS = 6L * 60L * 60L * 1000L
        const val OBSERVED_FOREGROUND_FLUSH_GRACE_MS = 5_000L
    }

    private data class QueriedSource(
        val source: ReaderSource,
        val result: BookQueryResult
    )

    suspend fun resolveActiveBook(storageAccessor: StorageAccessor): BookQueryResult =
        resolveActiveBookDetailed(storageAccessor).result

    suspend fun resolveActiveBookDetailed(storageAccessor: StorageAccessor): ActiveBookResolution = coroutineScope {
        val enabledSources = sources.filter { syncPreferences.isReaderSourceEnabled(it.id) }
        if (enabledSources.isEmpty()) {
            return@coroutineScope ActiveBookResolution(
                result = BookQueryResult.EmptyLibrary(
                    providerResolved = false,
                    neoReaderInstalled = false,
                    diagnosticNote = noEnabledSourcesNoteProvider()
                ),
                queriedBySourceId = emptyMap()
            )
        }

        val queried = enabledSources.map { source ->
            async {
                val customFolder = syncPreferences.getReaderCustomFolderPath(source.id)
                val result = try {
                    source.queryCurrentBook(storageAccessor, customFolder)
                } catch (e: Exception) {
                    BookQueryResult.Error(
                        reason = e.message ?: queryErrorFallbackProvider(),
                        exceptionType = e.javaClass.simpleName
                    )
                }
                QueriedSource(source, result)
            }
        }.awaitAll()
        val queriedBySourceId = queried.associate { it.source.id to it.result }

        val successes = queried.filter { it.result is BookQueryResult.Success }
        if (successes.isNotEmpty()) {
            if (syncPreferences.isUsageAccessTieBreakerEnabled &&
                foregroundDetector.isSupportedOnFlavor &&
                foregroundDetector.hasUsageAccessPermission()
            ) {
                val candidatePackages = enabledSources.flatMap { it.candidatePackages }.toSet()
                val fgEvent = foregroundDetector.getLastForegroundReader(candidatePackages)
                if (fgEvent != null) {
                    val ageMs = clockMillis() - fgEvent.timestampMillis
                    if (ageMs in 0L..foregroundRecencyWindowMillis) {
                        val fgMatch = successes.firstOrNull { fgEvent.packageName in it.source.candidatePackages }
                        if (fgMatch != null) {
                            return@coroutineScope ActiveBookResolution(fgMatch.result, queriedBySourceId)
                        }
                    }
                }
            }

            val observedEvent = syncPreferences.loadObservedForegroundReader()
            if (observedEvent != null) {
                val ageMs = clockMillis() - observedEvent.timestampMillis
                if (ageMs in 0L..observedForegroundRecencyWindowMillis) {
                    val observedMatch = successes.firstOrNull {
                        observedEvent.packageName in it.source.candidatePackages
                    }
                    if (observedMatch != null) {
                        val hasNewerOtherBook = successes.any { other ->
                            other.source.id != observedMatch.source.id &&
                                (other.result as BookQueryResult.Success).book.lastAccessMillis >
                                observedEvent.timestampMillis + OBSERVED_FOREGROUND_FLUSH_GRACE_MS
                        }
                        if (!hasNewerOtherBook) {
                            return@coroutineScope ActiveBookResolution(observedMatch.result, queriedBySourceId)
                        }
                    }
                }
            }

            val best = successes.maxWithOrNull { a, b ->
                val bookA = (a.result as BookQueryResult.Success).book
                val bookB = (b.result as BookQueryResult.Success).book
                bookA.lastAccessMillis.compareTo(bookB.lastAccessMillis)
            }
            if (best != null) {
                return@coroutineScope ActiveBookResolution(best.result, queriedBySourceId)
            }
        }

        // No enabled source returned a book: prefer NeoReader diagnostic when enabled, else Error, else EmptyLibrary
        val fallback = queried.firstOrNull { it.source.id == ReaderSourceIds.NEOREADER }?.result
            ?: queried.firstOrNull { it.result is BookQueryResult.Error }?.result
            ?: queried.first().result
        ActiveBookResolution(fallback, queriedBySourceId)
    }

    suspend fun inspectAllSources(
        storageAccessor: StorageAccessor,
        preQueriedBooks: Map<String, BookQueryResult> = emptyMap()
    ): List<ReaderSourceStatus> = coroutineScope {
        sources.map { source ->
            async {
                val customFolder = syncPreferences.getReaderCustomFolderPath(source.id)
                val isEnabled = syncPreferences.isReaderSourceEnabled(source.id)
                val availability = try {
                    source.inspectAvailability(storageAccessor, customFolder)
                } catch (_: Exception) {
                    ReaderSourceAvailability.ERROR
                }
                val lastBook = if (availability == ReaderSourceAvailability.READY) {
                    if (preQueriedBooks.containsKey(source.id)) {
                        (preQueriedBooks[source.id] as? BookQueryResult.Success)?.book
                    } else {
                        runCatching {
                            (source.queryCurrentBook(storageAccessor, customFolder) as? BookQueryResult.Success)?.book
                        }.getOrNull()
                    }
                } else {
                    null
                }
                val detectedFolder = if (availability == ReaderSourceAvailability.READY) {
                    runCatching {
                        source.resolveDetectedFolderPath(storageAccessor, customFolder, lastBook)
                    }.getOrNull()
                } else {
                    null
                }
                ReaderSourceStatus(
                    sourceId = source.id,
                    displayName = source.displayName,
                    availability = availability,
                    isEnabled = isEnabled,
                    supportsAutoTriggerOnPlay = source.supportsAutoTriggerOnPlay,
                    defaultDataFolders = source.defaultDataFolders,
                    customFolderPath = customFolder,
                    detectedFolderPath = detectedFolder,
                    lastDetectedBook = lastBook
                )
            }
        }.awaitAll()
    }
}

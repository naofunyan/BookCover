package com.naofunyan.bookcover.data

import android.content.Context
import com.naofunyan.bookcover.R
import com.naofunyan.bookcover.localization.AppLocalization
import com.naofunyan.bookcover.preferences.SyncPreferences
import com.naofunyan.bookcover.service.ForegroundReaderDetector
import com.naofunyan.bookcover.service.ForegroundReaderDetectorFactory

object ReaderSourceRegistry {

    val KNOWN_READER_PACKAGES: Set<String> =
        setOf(NeoReaderRepository.NEO_READER_PACKAGE) +
            KoReaderSource.PACKAGE_NAMES +
            LibreraSource.PACKAGE_NAMES +
            ReadestSource.PACKAGE_NAMES

    fun createDefaultSources(
        context: Context,
        neoReaderRepository: NeoReaderRepository = NeoReaderRepository(context)
    ): List<ReaderSource> {
        val appContext = context.applicationContext
        return listOf(
            NeoReaderSource(appContext, neoReaderRepository),
            KoReaderSource(appContext),
            LibreraSource(appContext),
            ReadestSource(appContext)
        )
    }

    fun createResolver(
        context: Context,
        syncPreferences: SyncPreferences = SyncPreferences(context),
        neoReaderRepository: NeoReaderRepository = NeoReaderRepository(context),
        foregroundDetector: ForegroundReaderDetector = ForegroundReaderDetectorFactory.create(context)
    ): ActiveBookResolver {
        val appContext = context.applicationContext
        return ActiveBookResolver(
            sources = createDefaultSources(appContext, neoReaderRepository),
            syncPreferences = syncPreferences,
            foregroundDetector = foregroundDetector,
            noEnabledSourcesNoteProvider = {
                AppLocalization.localizedContext(appContext).getString(R.string.reading_apps_none_enabled)
            },
            queryErrorFallbackProvider = {
                AppLocalization.localizedContext(appContext).getString(R.string.reader_source_query_failed)
            }
        )
    }
}

package com.naofunyan.bookcover.data

import android.content.Context
import com.naofunyan.bookcover.storage.StorageAccessor

class NeoReaderSource(
    private val context: Context,
    private val neoReaderRepository: NeoReaderRepository = NeoReaderRepository(context)
) : ReaderSource {

    override val id: String = ReaderSourceIds.NEOREADER
    override val displayName: String = "NeoReader"
    override val candidatePackages: List<String> = listOf(NeoReaderRepository.NEO_READER_PACKAGE)
    override val defaultDataFolders: List<String> = emptyList()
    override val supportsAutoTriggerOnPlay: Boolean = true

    override suspend fun inspectAvailability(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): ReaderSourceAvailability {
        val installed = isPackageInstalled(context)
        val providerResolved = try {
            context.packageManager.resolveContentProvider(NeoReaderRepository.ONYX_AUTHORITY, 0) != null
        } catch (_: Exception) {
            false
        }
        return if (installed || providerResolved) {
            ReaderSourceAvailability.READY
        } else {
            ReaderSourceAvailability.NOT_INSTALLED
        }
    }

    override suspend fun queryCurrentBook(
        storageAccessor: StorageAccessor,
        customFolderPath: String?
    ): BookQueryResult = neoReaderRepository.queryActiveBook()
}

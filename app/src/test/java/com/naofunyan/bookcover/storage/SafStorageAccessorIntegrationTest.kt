package com.naofunyan.bookcover.storage

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SafStorageAccessorIntegrationTest {

    private lateinit var context: Context
    private lateinit var accessor: SafStorageAccessor

    private val booksTreeUri: Uri =
        DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:Books")
    private val mangaTreeUri: Uri =
        DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "4A21-0000:Manga")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { clear() }
        accessor = SafStorageAccessor(context)
    }

    @Test
    fun legacySingleTreeUri_migratesIntoMultiUriListWithoutDuplicates() {
        val rawPrefs = context.getSharedPreferences(SafStorageAccessor.PREFS_NAME, Context.MODE_PRIVATE)
        rawPrefs.edit(commit = true) {
            putString(SafStorageAccessor.KEY_SAF_TREE_URI, booksTreeUri.toString())
        }

        assertEquals(listOf(booksTreeUri), accessor.getSavedTreeUris())

        // Adding the same URI persists into JSON array without duplicating
        accessor.addTreeUri(booksTreeUri)
        assertEquals(listOf(booksTreeUri), accessor.getSavedTreeUris())

        // Adding a second folder preserves order and keeps both
        accessor.addTreeUri(mangaTreeUri)
        assertEquals(listOf(booksTreeUri, mangaTreeUri), accessor.getSavedTreeUris())
    }

    @Test
    fun getGrantedFolders_filtersOutUrisWhosePersistedPermissionWasRevoked() {
        accessor.addTreeUri(booksTreeUri)
        accessor.addTreeUri(mangaTreeUri)

        // Initially neither has an OS-persisted read permission
        assertTrue(accessor.getGrantedFolders().isEmpty())
        assertFalse(accessor.hasStoragePermission())

        // Grant only booksTreeUri
        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )

        val granted = accessor.getGrantedFolders()
        assertEquals(1, granted.size)
        assertEquals(booksTreeUri, granted.first().uri)
        assertEquals("primary:Books", granted.first().treeDocId)
        assertEquals("Internal / Books", granted.first().displayLabel)
        assertTrue(accessor.hasStoragePermission())
    }

    @Test
    fun removeTreeUri_releasesPersistedPermissionClearsCacheAndUpdatesPrefs() {
        val sampleFile = File(context.cacheDir, "saf_sample.epub").apply {
            writeBytes("epub-payload".toByteArray())
        }
        val expectedDocUri = DocumentsContract.buildDocumentUriUsingTree(
            booksTreeUri,
            "primary:Books/SciFi/Dune.epub"
        )

        val providerInfo = ProviderInfo().apply { authority = "com.android.externalstorage.documents" }
        Robolectric.buildContentProvider(FakeDocumentsProvider::class.java)
            .create(providerInfo)
            .get()
            .filesByUri[expectedDocUri] = sampleFile

        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        accessor.addTreeUri(booksTreeUri)

        // Open once to populate resolvedUriCache via fast O(1) direct child URI path
        val bookPath = "/storage/emulated/0/Books/SciFi/Dune.epub"
        val bytes = accessor.openInputStream(bookPath)?.use { it.readBytes() }
        assertNotNull(bytes)
        assertEquals("epub-payload", String(bytes!!))

        // Removing the tree URI releases OS permission, drops it from prefs, and clears resolvedUriCache
        accessor.removeTreeUri(booksTreeUri)
        assertTrue(accessor.getSavedTreeUris().isEmpty())
        assertFalse(accessor.hasStoragePermission())
        assertTrue(
            "Expected persisted URI permissions to be released",
            context.contentResolver.persistedUriPermissions.isEmpty()
        )
        // Because cache was cleared and permission was removed, re-opening returns null
        assertNull(accessor.openInputStream(bookPath))
    }

    @Test
    fun probeFileAccess_reportsMissingFolderAndOutsideGrantedTree() {
        val noFolderProbe = accessor.probeFileAccess("/storage/emulated/0/Books/Test.epub")
        assertFalse(noFolderProbe.isReadable)
        assertFalse(noFolderProbe.canOpenDescriptor)

        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        accessor.addTreeUri(booksTreeUri)

        val outsideProbe = accessor.probeFileAccess("/storage/emulated/0/Download/Outside.epub")
        assertFalse(outsideProbe.isReadable)
        assertTrue(outsideProbe.statusMessage.contains("Internal / Books"))
    }

    @Test
    fun isPathCoveredByGrant_listChildren_andSuggestedInitialUri() {
        assertFalse(accessor.isPathCoveredByGrant("/storage/emulated/0/Books/Dune.epub"))

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            booksTreeUri,
            "primary:Books/SciFi"
        )
        val matrix = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
        ).apply {
            addRow(arrayOf<Any>("primary:Books/SciFi/Dune.epub", "Dune.epub", "application/epub+zip", 2048L, 1_700_000_000_000L))
            addRow(arrayOf<Any>("primary:Books/SciFi/Covers", "Covers", DocumentsContract.Document.MIME_TYPE_DIR, 0L, 1_700_000_001_000L))
        }

        val providerInfo = ProviderInfo().apply { authority = "com.android.externalstorage.documents" }
        Robolectric.buildContentProvider(FakeDocumentsProvider::class.java)
            .create(providerInfo)
            .get()
            .cursorsByUri[childrenUri] = matrix

        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        accessor.addTreeUri(booksTreeUri)

        assertTrue(accessor.isPathCoveredByGrant("/storage/emulated/0/Books/SciFi/Dune.epub"))
        assertTrue(accessor.isPathCoveredByGrant("/sdcard/Books/SciFi/Dune.epub"))
        assertFalse(accessor.isPathCoveredByGrant("/storage/emulated/0/koreader/history.lua"))

        val children = accessor.listChildren("/sdcard/Books/SciFi")
        assertEquals(2, children.size)
        assertEquals("Dune.epub", children[0].name)
        assertEquals("/sdcard/Books/SciFi/Dune.epub", children[0].absolutePath)
        assertFalse(children[0].isDirectory)
        assertEquals(2048L, children[0].sizeBytes)
        assertEquals("Covers", children[1].name)
        assertTrue(children[1].isDirectory)

        val suggestedPrimary = SafStorageAccessor.buildSuggestedInitialUri("/sdcard/koreader")
        assertNotNull(suggestedPrimary)
        assertEquals("primary:koreader", DocumentsContract.getDocumentId(suggestedPrimary!!))

        val suggestedSd = SafStorageAccessor.buildSuggestedInitialUri("/storage/4A21-0000/Manga")
        assertNotNull(suggestedSd)
        assertEquals("4A21-0000:Manga", DocumentsContract.getDocumentId(suggestedSd!!))
    }

    @Test
    fun getFileStamp_returnsLastModifiedAndSizeInSingleQuery() {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            booksTreeUri,
            "primary:Books/SciFi/Dune.epub"
        )
        val matrix = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )
        ).apply {
            addRow(arrayOf<Any>(1_700_000_123_000L, 4096L))
        }

        val providerInfo = ProviderInfo().apply { authority = "com.android.externalstorage.documents" }
        Robolectric.buildContentProvider(FakeDocumentsProvider::class.java)
            .create(providerInfo)
            .get()
            .cursorsByUri[docUri] = matrix

        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        accessor.addTreeUri(booksTreeUri)

        val stamp = accessor.getFileStamp("/storage/emulated/0/Books/SciFi/Dune.epub")
        assertEquals(1_700_000_123_000L, stamp.lastModifiedMillis)
        assertEquals(4096L, stamp.sizeBytes)
        assertEquals(1_700_000_123_000L, accessor.getLastModifiedMillis("/storage/emulated/0/Books/SciFi/Dune.epub"))
    }

    @Test
    fun getDirectFileStamp_returnsNullOnMissingFileWithoutDocumentFileFallback() {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(
            booksTreeUri,
            "primary:Books/SciFi/Sidecar.jpg"
        )
        val matrix = MatrixCursor(
            arrayOf(
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE
            )
        ).apply {
            addRow(arrayOf<Any>(1_700_000_555_000L, 2048L))
        }
        val provider = Robolectric.buildContentProvider(FakeDocumentsProvider::class.java)
            .create(ProviderInfo().apply { authority = "com.android.externalstorage.documents" })
            .get()
        provider.cursorsByUri[docUri] = matrix

        context.contentResolver.takePersistableUriPermission(
            booksTreeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        accessor.addTreeUri(booksTreeUri)

        // Present direct URI returns FileStamp
        val hit = accessor.getDirectFileStamp("/storage/emulated/0/Books/SciFi/Sidecar.jpg")
        assertNotNull(hit)
        assertEquals(1_700_000_555_000L, hit!!.lastModifiedMillis)
        assertEquals(2048L, hit.sizeBytes)

        // Missing file returns null WITHOUT issuing a child-directory traversal query
        provider.queriedUris.clear()
        val miss = accessor.getDirectFileStamp("/storage/emulated/0/Books/SciFi/Deleted.jpg")
        assertNull(miss)
        assertTrue(
            "getDirectFileStamp must never trigger child/directory DocumentFile.findFile() queries: ${provider.queriedUris}",
            provider.queriedUris.none { it.toString().contains("/children") }
        )
    }

    class FakeDocumentsProvider : ContentProvider() {
        val filesByUri = mutableMapOf<Uri, File>()
        val cursorsByUri = mutableMapOf<Uri, Cursor>()
        val queriedUris = mutableListOf<Uri>()

        override fun onCreate(): Boolean = true

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            val file = filesByUri[uri] ?: return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? {
            queriedUris.add(uri)
            return cursorsByUri[uri]
        }

        override fun getType(uri: Uri): String = "application/epub+zip"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}

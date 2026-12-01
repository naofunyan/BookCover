package com.naofunyan.bookcover.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SafStorageAccessorTest {

    @Test
    fun testPrimaryVolumeSubdirectoryResolution() {
        val path = "/storage/emulated/0/Books/Fantasy/Epic.epub"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "primary:Books")
        assertEquals(listOf("Fantasy", "Epic.epub"), segments)
    }

    @Test
    fun testSdcardAliasNormalizedToPrimary() {
        val path = "/sdcard/Books/Novel.epub"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "primary:Books")
        assertEquals(listOf("Novel.epub"), segments)
    }

    @Test
    fun testPrimaryVolumeRootResolution() {
        val path = "/storage/emulated/0/Download/Comics/Chapter1.cbz"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "primary:")
        assertEquals(listOf("Download", "Comics", "Chapter1.cbz"), segments)
    }

    @Test
    fun testRemovableSdCardResolution() {
        val path = "/storage/4A21-0000/Download/Rascal.epub"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "4A21-0000:Download")
        assertEquals(listOf("Rascal.epub"), segments)
    }

    @Test
    fun testRemovableSdCardRootResolution() {
        val path = "/storage/4A21-0000/Manga/Volume01.cbz"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "4A21-0000:")
        assertEquals(listOf("Manga", "Volume01.cbz"), segments)
    }

    @Test
    fun testPathOutsideTreeReturnsNull() {
        // Tree is scoped to Books, but file is in Download
        val path = "/storage/emulated/0/Download/Doc.pdf"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "primary:Books")
        assertNull(segments)
    }

    @Test
    fun testDifferentVolumeReturnsNull() {
        // Tree is on internal primary, file is on SD card
        val path = "/storage/4A21-0000/Books/Doc.pdf"
        val segments = SafStorageAccessor.resolveRelativeSegments(path, "primary:Books")
        assertNull(segments)
    }

    @Test
    fun testFormatTreeDocIdLabel() {
        assertEquals("Internal / Books", SafStorageAccessor.formatTreeDocIdLabel("primary:Books"))
        assertEquals("Internal Storage", SafStorageAccessor.formatTreeDocIdLabel("primary:"))
        assertEquals("SD (4A21-0000) / Manga", SafStorageAccessor.formatTreeDocIdLabel("4A21-0000:Manga"))
        assertEquals("SD (4A21-0000)", SafStorageAccessor.formatTreeDocIdLabel("4A21-0000:"))
    }

    @Test
    fun testStorageSelfPrimaryAliasAndDirectChildDocId() {
        val segments = SafStorageAccessor.resolveRelativeSegments(
            "/storage/self/primary/Books/SciFi/Dune.epub",
            "primary:Books"
        )
        assertEquals(listOf("SciFi", "Dune.epub"), segments)

        assertEquals(
            "primary:Books/SciFi/Dune.epub",
            SafStorageAccessor.buildDirectChildDocumentId("primary:Books", listOf("SciFi", "Dune.epub"))
        )
        assertEquals(
            "primary:Download/Comic.cbz",
            SafStorageAccessor.buildDirectChildDocumentId("primary:", listOf("Download", "Comic.cbz"))
        )
    }
}

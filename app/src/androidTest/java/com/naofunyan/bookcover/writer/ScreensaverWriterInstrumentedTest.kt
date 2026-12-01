package com.naofunyan.bookcover.writer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Environment
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.naofunyan.bookcover.BuildConfig
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ScreensaverWriterInstrumentedTest {

    private lateinit var context: Context
    private lateinit var scratchDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        scratchDir = File(context.cacheDir, "writer_instrumented_tests").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        scratchDir.deleteRecursively()
    }

    private fun createQuadrantBitmap(width: Int, height: Int): Bitmap {
        val bmp = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint().apply { style = Paint.Style.FILL }
        p.color = Color.rgb(255, 0, 0)
        canvas.drawRect(0f, 0f, width / 2f, height / 2f, p)
        p.color = Color.rgb(0, 255, 0)
        canvas.drawRect(width / 2f, 0f, width.toFloat(), height / 2f, p)
        p.color = Color.rgb(0, 0, 255)
        canvas.drawRect(0f, height / 2f, width / 2f, height.toFloat(), p)
        p.color = Color.rgb(255, 255, 255)
        canvas.drawRect(width / 2f, height / 2f, width.toFloat(), height.toFloat(), p)
        return bmp
    }

    @Test
    fun fastPngAndAtomicWrite_roundTripsExactDimensionsAndPixelsViaNativeBitmapFactory() {
        val source = createQuadrantBitmap(width = 256, height = 320)
        val outFile = try {
            ScreensaverWriter.writeAtomicStreamToDirectory(scratchDir, "test_cover.png") { out ->
                ScreensaverWriter.writeFastPng(source, out)
            }
        } finally {
            source.recycle()
        }

        assertTrue(outFile.exists())
        assertTrue(outFile.length() > 100L)

        val decoded = BitmapFactory.decodeFile(outFile.absolutePath)
        assertNotNull("Native BitmapFactory must decode writeFastPng output", decoded)
        try {
            assertEquals(256, decoded!!.width)
            assertEquals(320, decoded.height)
            // Lossless RGB round-trip check across all 4 quadrants
            assertEquals(Color.rgb(255, 0, 0), decoded.getPixel(32, 32))
            assertEquals(Color.rgb(0, 255, 0), decoded.getPixel(200, 32))
            assertEquals(Color.rgb(0, 0, 255), decoded.getPixel(32, 260))
            assertEquals(Color.rgb(255, 255, 255), decoded.getPixel(200, 260))
        } finally {
            decoded!!.recycle()
        }
    }

    @Test
    fun screensaverWriter_realRuntimeWriteRoundTripAndCleanup() = runTest {
        val isPlayFlavor = BuildConfig.FLAVOR_DISTRIBUTION.equals("play", ignoreCase = true)
        val writer = ScreensaverWriter(context)
        val primaryFile = ScreensaverWriter.getPrimaryOnyxScreensaverFile()
        val backupBytes = if (!isPlayFlavor && primaryFile.exists() && primaryFile.canRead()) {
            runCatching { primaryFile.readBytes() }.getOrNull()
        } else {
            null
        }

        val testBmp1 = createQuadrantBitmap(160, 200)
        val testBmp2 = createQuadrantBitmap(120, 160)
        try {
            if (isPlayFlavor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val res1 = writer.write(testBmp1)
                when (res1) {
                    is ScreensaverWriteResult.Error -> {
                        // On a device where a different UID owns /sdcard/Pictures/cover.png,
                        // MediaStore write must cleanly detect and report the ownership conflict.
                        assertTrue("Expected isNotOwnerError=true on conflict, got $res1", res1.isNotOwnerError)
                    }
                    is ScreensaverWriteResult.Success -> {
                        assertNotNull(res1.mediaStoreUri)

                        // Decode back through MediaStore ContentResolver
                        val uri = res1.mediaStoreUri!!.toUri()
                        val decoded1 = context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        }
                        assertNotNull("Expected MediaStore stream to decode cleanly", decoded1)
                        try {
                            assertEquals(160, decoded1!!.width)
                            assertEquals(200, decoded1.height)
                        } finally {
                            decoded1!!.recycle()
                        }

                        // Second write must overwrite in-place without creating duplicates
                        val res2 = writer.write(testBmp2)
                        assertTrue("Expected in-place overwrite Success, got $res2", res2 is ScreensaverWriteResult.Success)
                        val success2 = res2 as ScreensaverWriteResult.Success
                        assertTrue(
                            "Expected in-place writeMethod, got: ${success2.writeMethod}",
                            success2.writeMethod.contains("in-place", ignoreCase = true)
                        )
                        assertEquals(res1.mediaStoreUri, success2.mediaStoreUri)
                    }
                }
            } else {
                // Direct storage flavors (github / fdroid): on Android 11+, FUSE reports File.canWrite()==true
                // even without All Files Access, so check Environment.isExternalStorageManager() directly.
                val hasDirectWriteAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Environment.isExternalStorageManager()
                } else {
                    val targetDir = ScreensaverWriter.getPrimaryOnyxScreensaverDirectory()
                    targetDir.canWrite() || (primaryFile.exists() && primaryFile.canWrite())
                }
                assumeTrue("Direct storage permission not granted on this test device", hasDirectWriteAccess)

                val res = writer.write(testBmp1)
                assertTrue("Expected direct atomic write Success, got $res", res is ScreensaverWriteResult.Success)
                val success = res as ScreensaverWriteResult.Success
                val decoded = BitmapFactory.decodeFile(success.filePath)
                assertNotNull(decoded)
                try {
                    assertEquals(160, decoded!!.width)
                    assertEquals(200, decoded.height)
                } finally {
                    decoded!!.recycle()
                }
            }
        } finally {
            testBmp1.recycle()
            testBmp2.recycle()
            // Restore original cover.png on real user devices if we backed it up
            if (backupBytes != null) {
                runCatching {
                    ScreensaverWriter.writeAtomicStreamToDirectory(
                        primaryFile.parentFile!!,
                        primaryFile.name
                    ) { out ->
                        out.write(backupBytes)
                        true
                    }
                }
            }
        }
    }
}
